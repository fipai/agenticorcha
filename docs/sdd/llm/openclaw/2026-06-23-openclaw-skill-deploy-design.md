# OpenClaw 用户技能下发方案（agenticorcha-console-service → K8s 网关 /skills/batch）

**日期**：2026-06-23  
**范围**：爱思 Claw **OpenClaw 通道**；将 AI 大脑**标准技能**（`function_detail.version_type=2`）增量下发到用户专属 pod。  
**不在范围**：ClawAgent 通道、AI Ability 第三方同步（`function_skill_sync_mapping`）、工具技能 `skill_detail` 独立下发、反向同步（Claw → chatbot 建技能）、前端通道交互（魏泽华另排）。  
**状态**：可实施（方案已定，见 §9.3 执行计划）  
**增量 SQL**：[`docs/sql/sqlupdate/2026/2026-06-23-user-openclaw-skill-deploy.sql`](../../sql/sqlupdate/2026/2026-06-23-user-openclaw-skill-deploy.sql)

---

## 1. 背景与目标

### 1.1 产品背景

用户在爱思 Claw（OpenClaw 通道）对话时，其专属 pod 内须具备与 AI 大脑一致的标准技能包（`process_desc` 生成的 tar），才能按技能定义执行。技能在门户「深度思考」创建并发布后存于 `function_detail` / `function_property`；权限中心开通的系统技能亦须按用户维度下发。

### 1.2 技术目标

| 目标 | 说明 |
|------|------|
| 增量下发 | 对方提供 `POST /skills/batch`（`add` / `update` / `delete`），**无全量查询**；本服务维护下发历史，本地 diff 后批量调用 |
| 权限一致 | 下发范围与门户 `general_skills_info` 相近，但须**显式排除** Apollo `default.permission.skill.id.list`（见 §3.2，与 `false`「不追加」不同） |
| 仅标准版 | 只下发 `version_type = 2` |
| 仅已发布 | `state = 1`；未发布自建技能**不下发** |
| 不阻塞对话 | pot 就绪后 **@Async** 触发同步，`streamChat` 不等待 batch 完成 |
| 与 AI Ability 解耦 | 新表 `user_openclaw_skill_deploy`，不复用 `function_skill_sync_mapping` |

### 1.3 与对方接口约定

**请求**：`POST {batchUrl}`，`Content-Type: application/json`，body 为**数组**。

```bash
curl -sS -X POST http://127.0.0.1:8080/skills/batch \
  -H 'Content-Type: application/json' \
  -d '[
    {
      "userId": "10001",
      "name": "demo-skill",
      "path": "/home/node/.openclaw/workspace/skills",
      "operation": "add",
      "content": "<process_desc base64 tar>"
    },
    {
      "userId": "10001",
      "name": "demo-skill",
      "path": "/home/node/.openclaw/workspace/skills",
      "operation": "update",
      "content": "<process_desc base64 tar 新版本>"
    },
    {
      "userId": "10001",
      "name": "old-skill",
      "path": "/home/node/.openclaw/workspace/skills",
      "operation": "delete"
    }
  ]'
```

**响应**（节选）：

```json
{
  "results": [
    {
      "index": 0,
      "userId": "10001",
      "name": "demo-skill",
      "operation": "add",
      "podName": "u-10001-0",
      "namespace": "claw",
      "path": "/home/node/.openclaw/workspace/skills/demo-skill",
      "deliveryId": "skill_a1b2c3d4...",
      "sha256": "...",
      "sizeBytes": 4096,
      "status": "ready",
      "createdAt": "2026-05-22T10:00:00Z"
    },
    {
      "index": 1,
      "userId": "10001",
      "name": "demo-skill",
      "operation": "update",
      "podName": "u-10001-0",
      "namespace": "claw",
      "path": "/home/node/.openclaw/workspace/skills/demo-skill",
      "deliveryId": "skill_e5f6g7h8...",
      "sha256": "...",
      "sizeBytes": 5120,
      "status": "ready",
      "createdAt": "2026-05-22T11:00:00Z"
    }
  ]
}
```

**已定字段映射**：

| 对方字段 | 本系统来源 | 说明                                                            |
|----------|------------|---------------------------------------------------------------|
| `userId` | `String.valueOf(boId)` | **固定 boId**，不用 `systemId#boId`（与 pot 网关 `gatewayUserId` 规则独立） |
| `name` | `function_detail.english_name` | 技能目录名                                                         |
| `path` | Apollo 配置，默认 `/home/node/.openclaw/workspace/skills` | 工作区根路径                                                        |
| `operation` | `add` / `update` / `delete` | 由本地 diff 决定，见 §1.4 |
| `content` | `function_property.process_desc` | 标准版 tar 的 base64 原文；**`add` 与 `update` 均必填**；`delete` 不传 |

### 1.4 `operation` 语义（add / update / delete）

| operation | 使用场景 | `content` |
|-----------|----------|-----------|
| `add` | 期望有、下发历史无（该用户 pod 内首次下发该技能） | 必填 |
| `update` | 期望有、下发历史有且 `deploy_status=ready`，但 `process_desc` 的 sha256 已变化 | 必填 |
| `delete` | 期望无、下发历史有且曾为 `ready`（权限收回、下线、删除等） | 不传 |

> **禁止**在「历史已有 ready 记录且内容变更」时仍传 `add`，须显式传 `update`，与对方网关语义一致。

---

## 2. 与现有系统关系

```mermaid
flowchart TB
    subgraph Entry["对话入口"]
        WH["ConversationChatChannelController<br/>/webhooks/rest/webhook"]
        CCS["ConversationChatChannelServiceImpl<br/>含 conversationId"]
    end

    subgraph OpenClaw["OpenClaw 通道"]
        OC["OpenClawChannel.webhookChatChannel"]
        GW["OpenClawGatewayServiceImpl.queryStatus"]
        CB["OpenClawCallbackServiceImpl<br/>/gateway/callback"]
        DEP["OpenClawSkillDeployService"]
        ST["OpenClawServiceImpl.streamChat"]
    end

    subgraph Data["数据与权限"]
        FAB["FunctionAIBrainService<br/>getPortalGeneralSkillsFunctionIds"]
        DB[("function_detail<br/>function_property")]
        MAP[("user_openclaw_skill_deploy")]
    end

    subgraph Remote["K8s 网关"]
        RT["/gateway/runtime 启停 pot"]
        BAT["/skills/batch 技能增量"]
    end

    WH --> CCS --> OC
    OC --> GW --> RT
    OC -->|"高频：每条发问 pod 已就绪 CHAT_MESSAGE"| DEP
    CB -->|"低频：pod 异步创建完成 POT_FIRST_READY"| DEP
    DEP --> FAB --> DB
    DEP --> MAP
    DEP --> BAT
    OC --> ST
    CB --> ST
```

**两条触发线频率说明**：

| 边 | 含义 | 频率 |
|----|------|------|
| `OpenClawChannel` → Deploy | `queryStatus` 已就绪，pod **已在跑** | **高**（每条发问） |
| `OpenClawCallback` → Deploy | 网关回调，pod **刚建好/恢复** | **低** |
| `!isReady()` | 仅 pending，**不连 Deploy** | 首次/回收时 |

| 已有能力 | 本方案用法 |
|----------|------------|
| `getPortalGeneralSkillsFunctionIds(userId, groupId, isFarm, false)` | 取权限 ∪ 自建；`false` 仅**不追加**默认列表，不等于排除 |
| `listDefaultPermissionSkillIds()` | 从期望集合 **removeAll**，实现真正排除默认技能 |
| `listMyCreatedPublishedForOptionsTree` | 自建段仅 `state=1`（`AI_BRAIN_PUBLISH_STATE_LIST`） |
| `getPermissionFunctionIds` | 权限中心已开通技能 |
| `GeneralSkillsMetaMergeRules` | 同名 `english_name` 冲突时个人优先于系统 |
| `user_openclaw_binding` | pot 连接信息；与技能下发记录**分表** |
| `SkillSyncService` → AI Ability | **并行链路**，互不替代 |

---

## 3. 下发范围（期望集合）

### 3.1 纳入下发

须**同时**满足：

| # | 条件 | 来源 |
|---|------|------|
| 1 | 在期望 functionId 集合内 | 见 §3.2 |
| 2 | `version_type = 2` | `FunctionVersionTypeEnum.STANDARD` |
| 3 | `state = 1`（已发布） | `FunctionDetailStateEnum.PUBLISHED` |
| 4 | `english_name` 非空 | 映射 batch `name` |
| 5 | `process_desc` 非空 | 映射 batch `content` |
| 6 | 非创建中 | `state != 3`（与 3 合并即仅 1） |

### 3.2 期望 functionId 集合计算

```java
// 1）权限 ∪ 自建（与 general_skills_info 同源的前两步）
Set<Long> functionIds = functionAIBrainService.getPortalGeneralSkillsFunctionIds(
    userId, groupId, isFarm, false);

// 2）显式排除 default.permission.skill.id.list（与传 false 不是一回事，见下表）
functionIds.removeAll(functionAIBrainService.listDefaultPermissionSkillIds());
```

**`useDefaultPermissionSkill=false` 与「排除默认技能」的区别**（实现须分清）：

| 语义 | 代码行为 | 本方案 |
|------|----------|--------|
| **不追加**（`false`） | 不把 Apollo 默认列表 **并入** 结果；若某 id 已通过权限或自建出现在集合里，**仍会保留** | 第一步传 `false` |
| **排除** | 无论 id 从哪条路径进入集合，只要在 `default.permission.skill.id.list` 中，**一律剔除** | 第二步 `removeAll(listDefaultPermissionSkillIds())` |

`getPortalGeneralSkillsFunctionIds` 内部逻辑（节选）：

1. `getPermissionFunctionIds` → 权限中心已开通  
2. `listMyCreatedPublishedForOptionsTree` → 用户自建已发布  
3. **仅当** `useDefaultPermissionSkill == true` 时 → `addAll(loadDefaultPermissionSkillIds())`

因此：**传 `false` ≠ 排除**；OpenClaw 下发必须再做 `removeAll`。

其余语义：

- **权限技能**：经 `getPermissionFunctionIds` 进入集合（除非该 id 在默认列表中被第二步剔除）
- **用户自建已发布**：`listMyCreatedPublishedForOptionsTree`（`state=1`）

对 `functionIds` 批量联查 `function_detail` + `function_property`，过滤 §3.1。

对结果按 `english_name` 做 `GeneralSkillsMetaMergeRules.resolveByEnglishName`（与 `UserGeneralSkillsResolver` 一致），避免同用户 pod 内重名。

### 3.3 明确不下发

| 场景 | 处理 |
|------|------|
| `version_type = 1`（兼容版） | 不进入期望集合 |
| `state != 1`（含未发布自建、开发中、创建中、已下线、已删除） | 不进入期望集合 |
| `default.permission.skill.id.list` 中的 id | 经 §3.2 第二步 `removeAll` **一律剔除**（即使用户权限或自建路径已入选） |
| `process_desc` 为空 | 不 `add`/`update`；若历史有记录则 `delete` |
| `skill_detail`（工具） | 本期不单独下发；随标准技能 `function_skills` 绑定体现在 tar 内（若 process_desc 已含） |

### 3.4 删除下发（期望无、历史有）

| 触发原因 | diff 动作 |
|----------|-----------|
| 权限收回 | `delete` |
| 技能下线 / 删除 | `delete` |
| 用户失去自建可见性 | `delete` |
| `process_desc` 被清空 | `delete` |
| `version_type` 改回 1 | `delete` |

---

## 4. 增量 diff 算法

对方**仅支持 batch 增量**，不提供「列出 pod 内全部技能」作为主流程。本服务以 **`user_openclaw_skill_deploy`** 为权威下发历史。

### 4.1 变更检测：时间戳快筛 + SHA-256 终审（两层，均须实现）

对每条期望下发的技能，用**两层**判断是否需要 `add` / `update` / 跳过；**不得**省略任一层。

#### 4.1.1 来源时间快照 `sourceUpdatedAt` 与 `last_source_updated_at`

**本次 diff 现算 `sourceUpdatedAt`**（查期望技能时，§9.2 SQL 联表取两列）：

```sql
fd.update_time AS detailUpdateTime,
fp.update_time AS propertyUpdateTime
```

```java
// OpenClawSkillDeploySupport#resolveSourceUpdatedAt（实现名可调整）
Date sourceUpdatedAt = laterOf(detailUpdateTime, propertyUpdateTime);
```

| 输入 | 处理 |
|------|------|
| `detail`、`property` 均有 `update_time` | `max(detail, property)` |
| `property.update_time` 为 **null**（行存在但时间为空） | 仅用 `detail.update_time` |
| `property` 行**不存在** | §9.2 为 `INNER JOIN`，正常不进期望集合；若实现改为 `LEFT JOIN` 兜底，则仅用 `detail.update_time` |
| 两侧均为 null | 使用 epoch `1970-01-01 00:00:00.000`（与表默认值一致，避免 NPE） |

语义：

- `function_detail` 变更（名称、状态、`english_name` 等）→ `detail.update_time` 前进  
- `function_property` 变更（`process_desc` 等）→ `property.update_time` 前进  
- 取较大值表示：**该技能在库侧最近一次相关变更时间**

> 与 `SkillSyncService` 仅记 `function_detail.update_time` 不同：OpenClaw 下发 payload 以 `process_desc` 为主，**必须**纳入 `function_property.update_time`，否则「只改 tar、detail 未动」会漏过第 1 层快筛。

**映射表字段 `last_source_updated_at`**（读 / 写分离）：

| 操作 | 来源 |
|------|------|
| **读**（快筛比对） | `user_openclaw_skill_deploy` 中该 `(user_id, function_id)` 且 `deploy_status=ready` 行的 `last_source_updated_at`；无 ready 行则走 `add`，不参与快筛 |
| **写** | 仅 `add` / `update` 且对方 `status=ready` 时，写入**本轮已算好的** `sourceUpdatedAt`（非 `now()`、非 batch 响应时间） |
| **不写** | `skip`、batch 失败（保留旧快照）、`delete` 成功（按 §7.2 标 deleted，一般不刷新该字段） |
| **初值** | DDL 默认 `1970-01-01 00:00:00.000`，保证首次下发不被误 skip |

快筛比较（`DATETIME(3)`，毫秒精度）：

```text
sourceUpdatedAt <= last_source_updated_at  →  skip（不算 sha256）
sourceUpdatedAt >  last_source_updated_at  →  进入第 2 层 sha256 比对
```

`<=` 有意为之：仅改 `english_name` 等 detail 字段、`process_desc` 未变时，时间会前进，但第 2 层 sha256 相同仍 **skip**。

#### 4.1.2 内容指纹 `contentSha256`

对 `function_property.process_desc` **原文**计算 **SHA-256**（十六进制小写），记为 `contentSha256`。

- 与 batch 响应 `results[].sha256` 对齐校验（可选告警，不一致打 warn）  
- 成功 add/update 后写入映射表 `content_sha256`

#### 4.1.3 两层判定流程（单条技能）

```mermaid
flowchart TD
    A[期望技能 + 查下发记录 deployed] --> B{deployed 存在且 deploy_status=ready?}
    B -->|否| C{期望仍满足 §3.1?}
    C -->|是| D[add]
    C -->|否| Z[不涉及]
    B -->|是| E{sourceUpdatedAt <= last_source_updated_at?}
    E -->|是| F[跳过：库侧时间未前进]
    E -->|否| G[计算 contentSha256]
    G --> H{contentSha256 == deployed.content_sha256?}
    H -->|是| F
    H -->|否| I[update]
```

| 层级 | 判断 | 作用 |
|------|------|------|
| **第 1 层（快筛）** | `sourceUpdatedAt <= last_source_updated_at` | 库侧自上次成功下发后**未发生任何相关表更新** → 直接 **skip**，**不算 sha256** |
| **第 2 层（终审）** | 第 1 层未跳过 → 计算 `contentSha256` 与记录表比对 | **是否真正需要 update 以 sha256 为准** |

**为何两层都要：**

- 仅时间戳：可能 `update_time` 变了但 `process_desc` 未变（如只改描述字段）→ 第 2 层 sha256 相同仍 **skip**  
- 仅 sha256：每条都对大 tar 算摘要，成本高 → 第 1 层过滤「时间完全未动」的绝大多数行  
- **业务结论**：第 1 层决定「要不要算 sha256」；第 2 层决定「要不要发 update」

#### 4.1.4 成功写回

`add` / `update` 且对方 `status=ready` 时，**同时**更新：

- `content_sha256` ← 本次 `contentSha256`  
- `last_source_updated_at` ← 本次 `sourceUpdatedAt`  
- `last_delivery_id`、`last_synced_at`、`deploy_status=ready`

`skip` 时不写库（或仅 debug 日志 `last_action=skip`）。

### 4.2 diff 规则（汇总）

设：

- `desired` = §3 过滤后的期望技能列表（key：`function_id`，含 `english_name`、`process_desc`、`sourceUpdatedAt`、`contentSha256`——后者仅在穿过 §4.1.3 第 1 层后计算）
- `deployed` = `user_openclaw_skill_deploy` 中 `user_id=boId` 且 `deploy_status='ready'` 的记录

| 场景 | batch `operation` |
|------|-------------------|
| `desired` 有，`deployed` 无（或仅 `deleted`/`failed` 且无 ready 快照） | `add` |
| 双方都有且 `deploy_status=ready`，§4.1.3 判定需更新（时间前进且 sha256 不同） | **`update`** |
| 双方都有，§4.1.3 判定 **skip**（时间未前进，或时间前进但 sha256 相同） | **跳过** |
| `deployed` 有（ready），`desired` 无 | `delete` |
| 上次 `failed` 且 `last_action=add`，期望仍有、历史仍无 ready | 重试 `add` |
| 上次 `failed` 且 `last_action=update`，期望仍有、历史有 ready | 重试 `update` |
| 上次 `failed` 且 `last_action=delete` | 重试 `delete` |

### 4.3 批大小

单批建议 **≤ 20**（可 Apollo 配置 `openclaw.skill-deploy.batch-size`），超出拆分多次 `POST /skills/batch`。

### 4.4 并发、幂等与双重检查

#### 4.4.1 用户锁（必做）

- 同一 `userId`（boId）全量 sync **串行**：Redis 锁 `openclaw:skill-deploy:lock:{boId}`（TTL 建议 60s，持锁期间可续期）。
- **禁止**仅 JVM `synchronized`（多实例无效）。
- `syncForUserAsync` / `executeFullSync` **入口即抢锁**（`tryLock` 失败则 debug 跳过，sync 进行中丢弃后续触发）。

#### 4.4.2 双重检查：哪里要、哪里不要

| 环节 | 要不要双重检查 | 原因 |
|------|----------------|------|
| **用户锁（忙时丢弃）** | **不要** | 抢锁失败即 return，不会重复 batch |
| **会话间隔 `conv-sync`** | **要（锁内必查）** | `EXISTS` → 跑 diff → `SET` 若不在锁内，多实例会双写 |
| **用户 cooldown** | **要（锁内必查）** | 同上 |
| **§4.1 单技能 sha256** | 锁内一次即可 | 已在用户锁保护下读映射表 + diff |

**推荐执行顺序（一致性优先）**：

```text
syncForUserAsync / executeFullSync
  → tryLock(userId) 失败则 return（sync in progress skip）
  → §4.5.5 旁路（锁内）
  → §4.5.3 会话间隔 EXISTS（锁内）
  → §4.5.4 用户 cooldown（锁内）
  → 全量 diff + batch
  → SET conv-sync / cooldown 快照（仍在锁内）
  → unlock
```

**可选优化（锁外快筛 + 锁内双重检查）**：

- 抢锁**前**可先 `EXISTS(conv-sync)` / 读 cooldown 做**无锁快筛**，命中则直接 return（省一次抢锁）。
- 一旦快筛**未命中**、准备去 sync，**抢到锁后必须再查一遍**同样条件，否则两线程同时通过快筛仍会重复 sync。

> **结论**：用户锁层不必 double-check；**闸门层**若做锁外快筛，则**锁内必须再查**；若**只在锁内查一次**（不做锁外快筛），一致性已够，实现更简单——**初版推荐后者**。

#### 4.4.3 会话占位（可选加强）

若担心「锁内检查通过 → diff 很慢 → 另一实例也排队」的边界情况，可在通过会话闸门后**立即** `SET NX` 占位 `openclaw:skill-deploy:conv-sync:{conversationId}`；占位失败则 skip。**初版锁内 EXISTS + 结束时 SET 即可**。

#### 4.4.4 映射表幂等

- 同一 `(user_id, function_id)` 映射表唯一键；`add` / `update` 成功均更新 `deploy_status=ready` 与 `content_sha256`；`delete` 成功置 `deploy_status=deleted` 或删行（实现时二选一，建议保留 deleted 行便于审计）。

### 4.5 高频触发性能策略（必做）

当前挂点为 **每条 OpenClaw 发问**（pot 就绪后）均 `@Async` 触发，属于高频路径。§4.1 两层 diff 解决**单技能**开销；本节在**整次同步**入口增加「用户级闸门 + 合并触发」，避免重复跑权限解析、批量查库与空 batch。

#### 4.5.0 全量 sync 端到端流程图

以下两图与现码 `OpenClawSkillDeployServiceImpl` 一致（方案 B：立即 sync + 用户锁忙时丢弃）。单条技能 add/update/skip 判定见 §4.1.3。

##### 4.5.0.1 触发入口（与对话并行）

```mermaid
flowchart TB
    subgraph Triggers["触发源"]
        OC["OpenClawChannel<br/>queryStatus.isReady 后、streamChat 前"]
        CB["OpenClawCallbackServiceImpl<br/>callback 就绪、消费 pending 前"]
    end

    subgraph PreCheck["前置校验 syncForUserAsync"]
        EN{"enabled && batchUrl?"}
        GD{"userId && groupId?"}
    end

    subgraph Async["@Async 线程"]
        PL["组装 SyncPayload"]
        EX["executeFullSync（立即，无 debounce）"]
    end

    subgraph Chat["对话（不等待 batch）"]
        ST["streamChat → SSE"]
    end

    OC -->|"CHAT_MESSAGE"| EN
    CB -->|"POT_FIRST_READY"| EN
    EN -->|否| X1[return]
    EN -->|是| GD
    GD -->|否| X2[warn skip]
    GD -->|是| PL --> EX

    OC --> ST
    CB --> PQ[consume pending] --> ST
```

##### 4.5.0.2 executeFullSync 主流程

```mermaid
flowchart TD
    START([executeFullSync]) --> LOCK{tryLock<br/>lock:userId}
    LOCK -->|失败| S0["sync in progress skip"]
    LOCK -->|成功| R0["rev₀ = catalog-rev"]

    R0 --> G1{"§4.5.5 旁路?<br/>POT / failed / catalog-rev / perm-hash"}
    G1 -->|否| G2{"conv-sync 存在?<br/>仅 CHAT_MESSAGE"}
    G2 -->|是| S1[conversation sync skip]
    G2 -->|否| G3{用户 cooldown?}
    G3 -->|是| S2[user cooldown skip]
    G1 -->|是| D1
    G3 -->|否| D1

    D1["① 期望集合<br/>权限 functionIds + 查 version_type=2 明细"]
    D1 --> D2["② 已下发 deployed<br/>user_openclaw_skill_deploy"]
    D2 --> D3["③ planDiff<br/>逐条 §4.1 快筛 + sha256"]
    D3 --> D4{有 add/update/delete?}
    D4 -->|是| D5["④ POST /skills/batch 分片"]
    D5 --> D6["⑤ 写映射表 ready/deleted/failed"]
    D4 -->|否| D7
    D6 --> D7["⑥ Redis 快照<br/>user-catalog-rev / perm-hash / cooldown"]
    D7 --> D8["⑦ 写 conv-sync<br/>有 conversationId 时"]

    D8 --> R1{"catalog-rev > rev₀<br/>且非 catalogRetry?"}
    R1 -->|是| R2["同锁内补跑一轮<br/>runFullSyncInternal(catalogRetry=true)"]
    R1 -->|否| UL[unlock]
    R2 --> UL
    S0 --> END([结束])
    S1 --> UL
    S2 --> UL
    UL --> END
```

| 节点 | 说明 |
|------|------|
| `sync in progress skip` | 该用户 sync 进行中，后续触发直接丢弃（方案 B） |
| 旁路 | 命中则跳过会话间隔与用户 cooldown，仍走 ①–⑦ |
| `catalog-rev` 补跑 | sync 期间标准技能变更时，同锁内最多再跑一轮，避免忙时丢弃漏更 |
| batch 失败 | 写 `deploy_status=failed`，**不阻断** `streamChat`；见 §6 |

> 闸门链简图见 §4.5.1；挂点路径见 §5.1–5.2；与网关交互时序见 §6。

#### 4.5.1 策略总览

| 策略 | 作用 | 默认 |
|------|------|------|
| **A. 会话级间隔（conversationId）** | 同一 `conversationId` 在 N 秒内**最多执行 1 次**全量 sync | **600s（10min）**，Apollo 可配 |
| **B. 用户级冷却（cooldown）** | 跨会话：上次全 skip 后 N 秒内可整次跳过 | 120s |
| **C. 并发合并（用户锁）** | 第一次发问立即 sync；sync 进行中后续触发抢锁失败则丢弃 | 用户锁 TTL 60s |
| **D. 强制同步旁路** | pot 首次就绪、failed、catalog-rev、perm-hash 变化 → 绕过 A+B | 必做 |
| **E. 全局目录版本号** | 标准技能变更递增 `catalogRev` | Redis |
| **F. 权限快照 hash** | 仅权限变化时旁路 | Redis |
| **G. 单技能两层 diff** | §4.1 时间快筛 + sha256 | 已有 |

```mermaid
flowchart TD
    T[CHAT_MESSAGE 触发] --> L[用户锁 tryLock]
    L -->|失败| SKIP0[sync in progress skip]
    L -->|成功| BY{§4.5.5 旁路?}
    BY -->|是| FULL[全量 diff + batch]
    BY -->|否| CV{同 conversationId<br/>间隔内已 sync?}
    CV -->|是| SKIP1[会话间隔 skip]
    CV -->|否| CD{用户 cooldown?}
    CD -->|是| SKIP2[用户 cooldown skip]
    CD -->|否| FULL
    FULL --> P[逐条 §4.1]
    P --> W[写会话标记 + 用户快照]
```

#### 4.5.2 触发来源与并发合并（方案 B：立即 sync + 忙时丢弃）

入口：`syncForUserAsync(systemId, userId, groupId, isFarm, conversationId, trigger)`。  
`conversationId` 来自 `WebhookVo.getConversationId()`（OpenClaw 发问链路必填，与 `streamChat` 会话一致）。

| 值 | 来源 | 立即 sync | 会话间隔 | 用户 cooldown |
|----|------|-----------|----------|---------------|
| `CHAT_MESSAGE` | `OpenClawChannel`，`queryStatus` 已就绪后每条发问 | **是** | **是**（默认 10min） | **是**（120s） |
| `POT_FIRST_READY` | `OpenClawCallbackServiceImpl`，pod 异步创建完成 | **是** | **否** | **旁路**（必跑） |

`CHAT_MESSAGE` / `POT_FIRST_READY` 均：`syncForUserAsync`（`@Async`）→ **`executeFullSync` 立即执行**，不在调用线程做 diff / HTTP。

##### 4.5.2.1 合并语义（立即 + 用户锁忙时丢弃）

**目标**：第一次发问**立刻**尝试全量 sync；若该用户 sync **已在进行中**（持锁），后续触发**直接丢弃**，不排队、不等待。

**不是**：trailing debounce（等 3s 再跑最后一次）；**是**：「来就 sync，忙则 skip」。

示例时间线（sync 耗时约 2s）：

```text
T+0s   消息1 → executeFullSync → 抢到用户锁 → 开始 diff + batch
T+0.5s 消息2 → executeFullSync → 抢锁失败 → sync in progress skip
T+1s   消息3 → 同上 skip
T+2s   消息1 sync 结束 → 释放锁
       （若 sync 期间 catalog-rev 递增 → 同锁内补跑一轮，见下）
```

连发 N 条且 sync 覆盖整段窗口：**通常只跑 1 次**（第一次），比 debounce 更早完成技能对齐。

##### 4.5.2.2 Redis 键（多实例安全）

| 键 | 类型 | 说明 |
|----|------|------|
| `openclaw:skill-deploy:lock:{userId}` | STRING（RedisLock） | 用户级全量 sync 串行；抢锁失败 = 忙时丢弃 |

> 已移除 `debounce-ver` / `debounce-payload`（原 trailing debounce 专用）。

##### 4.5.2.3 算法（伪代码）

```java
void syncForUserAsync(..., trigger) {
    if (!enabled || batchUrl blank) return;
    payload = buildPayload(...);
    executeFullSync(payload); // @Async 线程内立即调用
}

void executeFullSync(SyncPayload payload) {
    if (!tryLock("openclaw:skill-deploy:lock:" + payload.userId())) {
        log.debug("sync in progress skip userId={}", payload.userId());
        return;
    }
    try {
        long catalogRevAtStart = redis.getLong(CATALOG_REV);
        runFullSyncInternal(payload); // §4.5.5 旁路 → §4.5.3 会话间隔 → §4.5.4 cooldown → §4.1
        long catalogRevAfter = redis.getLong(CATALOG_REV);
        if (catalogRevAfter > catalogRevAtStart) {
            runFullSyncInternal(payload); // sync 期间目录变更，补跑一轮
        }
    } finally {
        unlock();
    }
}
```

**要点**：

1. **无 debounce 延迟**：单条发问后尽快 sync，不阻塞 `streamChat`。  
2. **用户锁 = 合并 + 防并发**：进行中触发丢弃；多实例共享同一把锁。  
3. **catalog-rev 补跑**：避免 sync 进行中标准技能变更、且并发触发被丢弃时漏更。

##### 4.5.2.4 与闸门层的执行顺序

```text
syncForUserAsync(..., conversationId, trigger)
  └─ executeFullSync（立即）
         ├─ tryLock(userId) 失败 → sync in progress skip → return
         ├─ §4.5.5 旁路判断（POT_FIRST_READY / failed / catalog-rev / perm-hash）
         ├─ §4.5.3 会话间隔（同 conversationId 10min 内已 sync → skip）
         ├─ §4.5.4 用户 cooldown
         ├─ 计算期望集合 + 加载 deployed
         ├─ 逐条 §4.1 两层 diff → 组装 batch
         ├─ POST /skills/batch（若有）
         ├─ 写会话标记 + catalog-rev / perm-hash / 用户 cooldown 快照
         └─ catalog-rev 较 sync 前递增 → 同锁内再跑一轮 runFullSyncInternal
```

**会话间隔在抢锁成功之后、用户 cooldown 之前**：先尝试 sync，再按 **会话** 限频（10min），最后看用户级 120s 冷却。

##### 4.5.2.5 线程与异常

- `syncForUserAsync`：在 `OpenClawChannel` 触发的 `@Async` 线程内调用，组装 payload 后**立即** `executeFullSync`。  
- `executeFullSync` / `runFullSyncInternal`：同上异步线程；异常 catch 打 `[openclaw-skill-deploy] error`，**不**影响对话线程。

##### 4.5.2.6 日志（便于验证）

| 日志 | 含义 |
|------|------|
| `phase=trigger trigger=…` | 挂点收到触发（OpenClawChannel / Callback，调用 `@Async` 前） |
| `phase=trigger_dispatch …` | 异步线程接受触发，即将 `executeFullSync` |
| `phase=trigger_skip reason=…` | 触发被丢弃（未启用、缺参数等） |
| `sync in progress skip userId=…` | sync 进行中，后续触发被丢弃 |
| `catalog-rev advanced during sync, retry once …` | sync 期间目录变更，补跑一轮 |
| `conversation sync skip conversationId=…` | 同会话间隔内已 sync |
| `user cooldown skip userId=…` | 用户级冷却跳过 |

#### 4.5.3 会话级同步间隔（conversationId，必做）

**目标**：同一聊天会话内用户可能连发很多轮；`conversationId` 在 `conversationSyncIntervalSeconds`（默认 **600s = 10 分钟**）内**最多跑 1 次**全量 sync。新建会话（新 `conversationId`）首次发问仍可 sync。

**Redis**：

| 键 | 值 | TTL |
|----|-----|-----|
| `openclaw:skill-deploy:conv-sync:{conversationId}` | `lastSyncAt`（毫秒时间戳） | `conversationSyncIntervalSeconds` |

**判定**（仅 `CHAT_MESSAGE`，在 §4.5.5 旁路未命中时）：

```java
if (StringUtils.isBlank(conversationId)) {
    log.warn("[openclaw-skill-deploy] conversationId blank, skip session gate only");
    // 无 conversationId 时不写会话标记，仍走用户 cooldown
} else if (redis.exists("openclaw:skill-deploy:conv-sync:" + conversationId)) {
    log.debug("[openclaw-skill-deploy] conversation sync skip conversationId={}", conversationId);
    return;
}
// ... 执行全量 diff ...
// 结束后（无论 batch 是否为空，只要跑完 diff）：
redis.set("openclaw:skill-deploy:conv-sync:" + conversationId,
    String.valueOf(System.currentTimeMillis()),
    conversationSyncIntervalSeconds, SECONDS);
```

**与新建会话**：`ConversationChatChannelServiceImpl` 在 `conversationId` 为空时会生成新 id → 新会话第一次发问无 `conv-sync` 键 → **允许 sync**（仍受用户 cooldown / 旁路约束）。

**与用户 cooldown 区别**：

| 维度 | 会话间隔 | 用户 cooldown |
|------|----------|---------------|
| 键 | `conversationId` | `userId` |
| 默认 | 10min | 2min |
| 场景 | 同一会话内多轮追问 | 跨会话、全 skip 后的兜底 |
| 新建会话 | 新 id → 可再次 sync | 仍可能受 120s 限制 |

#### 4.5.4 用户级冷却（cooldown）

**仅当同时满足**下列条件的上一次同步，才写入冷却：

- 全量 diff 已跑完；
- batch **无任何** `add` / `update` / `delete`（全部 skip）；
- 无 `failed` 记录。

Redis：

- 键：`openclaw:skill-deploy:cooldown:{userId}`
- 值：`lastFullScanAt`（毫秒时间戳）
- TTL：`cooldownSeconds`（与配置一致）

下次 `CHAT_MESSAGE` 触发时，若 `now - lastFullScanAt < cooldownSeconds` 且 §4.5.5 旁路均不命中 → **整次 return**（debug 日志 `[openclaw-skill-deploy] user cooldown skip`）。

> 冷却表示「近期已确认用户 pod 技能与库一致」；旁路条件成立时立即 sync。

#### 4.5.5 强制同步旁路（绕过会话间隔 + 用户 cooldown）

下列**任一条**命中则**必须**执行全量 diff（`POT_FIRST_READY` 另跳过会话间隔与用户 cooldown；`CHAT_MESSAGE` 仍受用户锁忙时丢弃）：

| # | 条件 |
|---|------|
| 1 | `trigger == POT_FIRST_READY` |
| 2 | 该用户存在 `deploy_status=failed` 的下发记录 |
| 3 | Redis 全局 `openclaw:skill-deploy:catalog-rev` **大于** 用户 `openclaw:skill-deploy:user-catalog-rev:{userId}` |
| 4 | 本次 `permissionSnapshotHash(userId, groupId)` ≠ Redis `openclaw:skill-deploy:perm-hash:{userId}:{groupId}` |

**`catalog-rev` 递增时机**（`FunctionChangedEvent` 监听，异步）：

- `function_detail` 写库成功且 `version_type=2`；
- 或 `function_property.process_desc` 变更且对应 detail 为 `version_type=2`。

无需按用户精确失效；用户侧仅比对全局版本号，O(1)。

**`permissionSnapshotHash`**：对 `getPermissionFunctionIds` 返回的 id 集合排序后做 SHA-256（十六进制），**不算**自建段。用于捕捉「仅权限开通/收回、技能行 update_time 未变」的场景。

#### 4.5.6 同步成功后的 Redis 快照

全量 diff 结束（无论是否有 batch）后更新：

| 键 | 内容 |
|----|------|
| `openclaw:skill-deploy:user-catalog-rev:{userId}` | 当前全局 `catalog-rev` |
| `openclaw:skill-deploy:perm-hash:{userId}:{groupId}` | 本次权限快照 hash |
| `openclaw:skill-deploy:cooldown:{userId}` | 仅当本次 batch 为空时写入 |

#### 4.5.7 与 §4.1 的分工

| 层级 | 粒度 | 何时执行 |
|------|------|----------|
| 用户锁忙时丢弃 | 用户 | sync 进行中后续触发 skip |
| §4.5.3 会话间隔 | `conversationId` | 抢锁成功后 |
| §4.5.4 用户 cooldown | 用户 | 会话间隔之后 |
| §4.1 两层 diff | 单条技能 | 通过所有闸门后 |

典型同会话多轮：第 1 轮发问 → 立即 sync 一次 → 写 `conv-sync`；**10 分钟内**同会话后续追问 → `conversation sync skip`；**新建会话**或 **10 分钟后** → 可再 sync。

#### 4.5.8 不建议的做法

| 做法 | 原因 |
|------|------|
| 每条消息都 `POST /skills/batch`（即使空数组） | 无意义打网关 |
| 去掉权限 hash，仅靠 cooldown | 权限收回可能延迟最多 `cooldownSeconds` |
| cooldown 设为很长（如 1h） | 技能变更后用户体验差；应用 `catalog-rev` 旁路 |
| 同步阻塞 `streamChat` | 违背不阻塞原则 |

---

## 5. 触发时机（仅 OpenClaw 通道）

### 5.1 主路径：pot 已就绪后发消息

`OpenClawChannel.webhookChatChannel`：

1. `openClawGatewayService.isGatewayEnabled() == false` → 直连 `streamChat`，**不挂**技能下发（无用户 pod）。
2. `queryStatus` 返回 `status.isReady()` → 在 `streamChat` **之前** 调用 `syncForUserAsync(..., CHAT_MESSAGE)`（§4.5 立即 sync + 会话间隔 + cooldown）。
3. `!isReady()` → pending 排队，**不在此刻下发**；等回调就绪后再触发。

### 5.2 回调路径：pot 异步就绪

`OpenClawCallbackServiceImpl.processCallback`：`status.isReady()` 后、消费 pending **之前**，从 pending 项 `webhookVo` 取 `conversationId`，调用 `syncForUserAsync(..., POT_FIRST_READY)`（旁路会话间隔与用户 cooldown）。

### 5.3 新建会话

- 隐式：`ConversationChatChannelServiceImpl` 在 `conversationId` 为空时创建会话，随后仍走 `OpenClawChannel`，**不单独挂点**。
- 显式：`POST .../session/create` **不触发**下发；首次在该会话发消息时由 §5.1 覆盖。

### 5.4 不触发

- 非 OpenClaw 数字人通道
- OpenClaw **直连模式**（`!isGatewayEnabled()`）或 pot **未就绪**（走 pending，等回调）
- `groupId` 为空（无法算权限集合）→ 打 warn 跳过
- Apollo `openclaw.skill-deploy.enabled=false`

---

## 6. 时序

> 全量 sync 逻辑流程见 **§4.5.0**；本节侧重与 K8s 网关、用户 pod 的交互时序。

```mermaid
sequenceDiagram
    autonumber
    participant U as 用户
    participant CBS as agenticorcha-console-service
    participant GW as K8s 网关
    participant Pod as 用户 pod

    U->>CBS: webhook 发问
    CBS->>CBS: 建会话/SSE（可选）
    CBS->>GW: queryStatus(gatewayUserId)
    alt pot 未就绪
        GW-->>CBS: k8s_state != 2
        CBS->>CBS: pending + 提示构建中
        GW->>CBS: callback 就绪
    end
    CBS->>CBS: @Async syncForUser(boId, groupId, isFarm)
    Note over CBS: diff + POST /skills/batch
    CBS->>GW: POST /skills/batch
    GW->>Pod: add/update/delete 技能目录
    GW-->>CBS: results
    CBS->>CBS: 更新 user_openclaw_skill_deploy
    CBS->>Pod: streamChat（并行，不等待 batch）
```

**原则**：batch 失败**不阻断**对话；失败写映射表 `deploy_status=failed`，下次触发重试。

---

## 7. 数据库设计

### 7.1 表：`user_openclaw_skill_deploy`

```sql
-- [2026-06-23] OpenClaw 用户技能下发记录
-- 设计：docs/sdd/llm/openclaw/2026-06-23-openclaw-skill-deploy-design.md

CREATE TABLE `user_openclaw_skill_deploy` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
  `system_id` INT NOT NULL DEFAULT 164 COMMENT '系统 id，与 user_openclaw_binding 一致',
  `user_id` BIGINT NOT NULL DEFAULT 0 COMMENT '用户 boId',
  `function_id` BIGINT NOT NULL DEFAULT 0 COMMENT 'function_detail.id',
  `function_code` VARCHAR(64) NOT NULL DEFAULT '' COMMENT 'function_detail.code',
  `skill_name` VARCHAR(100) NOT NULL DEFAULT '' COMMENT 'english_name，对应 batch name',
  `content_sha256` VARCHAR(64) NOT NULL DEFAULT '' COMMENT '上次成功 add/update 的 process_desc SHA-256',
  `last_delivery_id` VARCHAR(128) NOT NULL DEFAULT '' COMMENT '对方返回 deliveryId',
  `deploy_status` VARCHAR(32) NOT NULL DEFAULT '' COMMENT 'ready/deleted/failed',
  `last_action` VARCHAR(32) NOT NULL DEFAULT '' COMMENT 'add/update/delete/skip',
  `last_source_updated_at` DATETIME(3) NOT NULL DEFAULT '1970-01-01 00:00:00.000' COMMENT '来源侧更新时间快照',
  `last_synced_at` DATETIME(3) NOT NULL DEFAULT '1970-01-01 00:00:00.000' COMMENT '上次 batch 完成时间',
  `last_error_message` VARCHAR(512) NOT NULL DEFAULT '' COMMENT '失败原因，成功清空',
  `create_time` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `update_time` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_function` (`user_id`, `function_id`),
  KEY `idx_user_status` (`user_id`, `deploy_status`),
  KEY `idx_function_id` (`function_id`),
  KEY `idx_last_synced_at` (`last_synced_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='OpenClaw 用户标准技能下发记录';
```

### 7.2 写入规则

| `results[].status` / 动作 | 映射表 |
|---------------------------|--------|
| `add` + `ready` | `deploy_status=ready`，写 `content_sha256`、`last_source_updated_at`、`last_delivery_id`、`last_action=add`，清空 `last_error_message` |
| `update` + `ready` | 同 `add`：`deploy_status=ready`，刷新 `content_sha256`、`last_source_updated_at`、`last_delivery_id`、`last_action=update` |
| `delete` + `deleted` | `deploy_status=deleted` 或删行，`last_action=delete` |
| HTTP 失败 / `status` 异常 | `deploy_status=failed`，`last_error_message` |
| diff 无变化 | 不写库或 `last_action=skip`（仅 debug 日志） |

---

## 8. Apollo 配置

**配置项 key**：`openclaw.skill-deploy.config`（JSON 字符串）

```json
{
  "enabled": true,
  "batchUrl": "http://gateway-host/skills/batch",
  "skillsPath": "/home/node/.openclaw/workspace/skills",
  "batchSize": 20,
  "cooldownSeconds": 120,
  "conversationSyncIntervalSeconds": 600
}
```

| 字段 | 类型 | 默认 | 说明 |
|------|------|------|------|
| `enabled` | boolean | `false` | 总开关 |
| `batchUrl` | string | — | `/skills/batch` 完整 URL |
| `skillsPath` | string | `/home/node/.openclaw/workspace/skills` | batch `path` |
| `batchSize` | int | `20` | 单批条数上限 |
| `cooldownSeconds` | int | `120` | 用户级冷却（§4.5.4） |
| `conversationSyncIntervalSeconds` | int | **`600`** | 同一 `conversationId` 最少间隔秒数（§4.5.3）；可改为 `300` 等 |

本地 `application.yml` 可放空 JSON 占位，密钥与正式 URL 仅 Apollo。

---

## 9. 代码改造清单

| # | 模块 | 类 / 文件 | 说明 |
|---|------|-----------|------|
| 1 | SQL | `docs/sql/sqlupdate/2026/2026-06-23-user-openclaw-skill-deploy.sql` | 建表 |
| 2 | domain | `UserOpenClawSkillDeploy` | 实体 |
| 3 | dao | `UserOpenClawSkillDeployDao` + XML | CRUD、按 userId 列表 |
| 4 | dao | `OpenClawSkillDeployQueryDao` + XML | 批量查可下发技能行（含 process_desc） |
| 5 | config | `OpenClawSkillDeployConfigAccessor` | 解析 Apollo JSON |
| 6 | client | `OpenClawSkillBatchClient` | `POST /skills/batch`；审计日志截断 `content` |
| 7 | service | `OpenClawSkillDeployService` | 期望集合、diff、batch、写映射；含 §4.5 闸门 |
| 8 | util | `ProcessDescSha256Support` | 统一 sha256；`resolveSourceUpdatedAt(detail, property)` |
| 8b | listener | `OpenClawSkillCatalogRevListener` | `FunctionChangedEvent` → 递增 `catalog-rev` |
| 9 | hook | `OpenClawChannel` | pot 就绪后 `CHAT_MESSAGE` 触发 |
| 10 | hook | `OpenClawCallbackServiceImpl` | `POT_FIRST_READY` 触发 |
| 11 | test | `OpenClawSkillDeployServiceTest` | diff + cooldown/忙时丢弃/旁路单测 |

### 9.1 核心接口草案

```java
public interface OpenClawSkillDeployService {

    enum SyncTrigger {
        /** 每条发问（pot 已就绪），立即 sync；忙时抢锁失败则丢弃 */
        CHAT_MESSAGE,
        /** 回调 pot 首次就绪，旁路 cooldown */
        POT_FIRST_READY
    }

    void syncForUserAsync(Integer systemId, Long userId, Long groupId, Boolean isFarm,
        String conversationId, SyncTrigger trigger);
}
```

### 9.2 查询 SQL 要点（`OpenClawSkillDeployQueryDao`）

```sql
SELECT
  fd.id AS functionId,
  fd.code AS functionCode,
  fd.english_name AS englishName,
  fd.owner_type AS ownerType,
  fd.version_type AS versionType,
  fd.state,
  fd.update_time AS detailUpdateTime,
  fp.process_desc AS processDesc,
  fp.update_time AS propertyUpdateTime
FROM function_detail fd
INNER JOIN function_property fp ON fp.function_id = fd.id
WHERE fd.id IN ( ... functionIds ... )
  AND fd.version_type = 2
  AND fd.state = 1
  AND TRIM(fd.english_name) != ''
  AND TRIM(fp.process_desc) != '';
```

### 9.3 实施执行计划

**范围**：agenticorcha-console-service 后端实现 + 各环境建表 + Apollo 配置；**不含**前端通道 UI、网关联调细节（联调阶段对齐）。

#### 9.3.1 评审结论（已闭合，可直接编码）

| 类别 | 结论 |
|------|------|
| 产品 / 设计 | 下发范围、diff 两层、闸门链、挂点、表结构、Apollo 已定 |
| `english_name` | 门户编辑不改；管理端 `version_type=2` **禁止改英文名**（`FunctionDetailServiceImpl` + 管理后台表单禁用）；**无需** rename / delete+add 分支 |
| 并发 | 用户锁忙时丢弃；闸门锁内查一次（初版不做锁外快筛） |
| 灰度 | `openclaw.skill-deploy.config.enabled` 默认 `false` |
| 代码现状 | **尚未实现**（无 `OpenClawSkillDeploy*`）；`OpenClawChannel` / `OpenClawCallbackServiceImpl` **未挂**触发 |

**联调前与网关确认**（不阻塞 Phase 1–4 编码）：鉴权头、`delete` 成功 `status` 值、HTTP 超时、单条失败响应、delete 幂等。实现先按 §1.3 解析，联调微调。

#### 9.3.2 阶段划分

```mermaid
flowchart LR
    P0[Phase 0 环境] --> P1[Phase 1 数据层]
    P1 --> P2[Phase 2 diff+batch]
    P2 --> P3[Phase 3 闸门]
    P3 --> P4[Phase 4 挂点]
    P4 --> P5[Phase 5 联调灰度]
    GW[K8s 网关] -.-> P5
```

| 阶段 | 工期（估） | 任务 | 验收 |
|------|-----------|------|------|
| **Phase 0** | 0.5d | 各环境执行 [`user-openclaw-skill-deploy.sql`](../../sql/sqlupdate/2026/2026-06-23-user-openclaw-skill-deploy.sql)；Apollo 配 `openclaw.skill-deploy.config`（`enabled=false`） | 表存在；配置可读 |
| **Phase 1** | 1d | §9 表 1–5、8：`UserOpenClawSkillDeploy`、双 Dao、`OpenClawSkillDeployConfigAccessor`、`ProcessDescSha256Support` | 单测 `resolveSourceUpdatedAt`、sha256 |
| **Phase 2** | 1.5–2d | `OpenClawSkillBatchClient`；`OpenClawSkillDeployService`（期望集合、§4.1–4.2 diff、写映射 §7.2） | `OpenClawSkillDeployServiceTest` 覆盖 §12 用例 1–6b |
| **Phase 3** | 1d | Redis 用户锁 / conv-sync / cooldown / catalog-rev / perm-hash；`OpenClawSkillCatalogRevListener` | 单测 §12 用例 10–13 |
| **Phase 4** | 0.5–1d | `OpenClawChannel`：`isReady()` 后、`streamChat` 前 `CHAT_MESSAGE`；`OpenClawCallbackServiceImpl`：`POT_FIRST_READY`；`isFarm` 从 `webhookVo.msgInput` 解析（与 Zxh2 同源） | 日志见 sync / sync in progress skip；对话不阻塞 |
| **Phase 5** | 1d | 与网关 `/skills/batch` 联调；§12 全量回归；测试环境 `enabled=true` 灰度 | add/update/delete 闭环 |

#### 9.3.3 Phase 4 挂点要点（与现码差距）

**`OpenClawChannel.webhookChatChannel`**（当前就绪后直接 `streamChat`）：

```text
isGatewayEnabled && status.isReady()
  → syncForUserAsync(systemId, userId, groupId, isFarm, conversationId, CHAT_MESSAGE)
  → streamChat（不等待 batch）
```

**`OpenClawCallbackServiceImpl.processCallback`**（就绪后、消费 pending 前）：

```text
从 pending 项 webhookVo 取 conversationId、groupId、msgInput.isFarm
  → syncForUserAsync(..., POT_FIRST_READY)
  → consumeSequential → streamChat
```

**不触发**：OpenClaw 直连（通道层不挂点）、`!isReady()` pending、`groupId` 为空、`enabled=false`。

#### 9.3.4 分工

| 角色 | 事项 |
|------|------|
| agenticorcha-console-service | Phase 1–4 实现 + 单测 |
| DBA / 运维 | Phase 0 建表、Apollo |
| K8s 网关（朱天阳） | Phase 5 batch 接口稳定与联调 |

---

## 10. 日志与监控

- 统一前缀：`[openclaw-skill-deploy]`
- 每批记录：`batchId`、`userId`、`addCount`、`updateCount`、`deleteCount`、`skipCount`、`failedCount`
- **禁止**在 info 日志打印完整 `process_desc`；审计日志仅记录 `content` 长度与 sha256 前 8 位
- 指标建议（可选）：`openclaw_skill_deploy_batch_total`、`openclaw_skill_deploy_failed_total`

---

## 11. 失败策略

| 情况 | 策略 |
|------|------|
| batch HTTP 4xx/5xx | 映射表不写成功态；`failed` + 错误摘要；**不重试**（等下次对话触发） |
| 单条 result 失败 | 仅该 `function_id` 标 `failed`，同批其它成功项正常更新 |
| `groupId` 缺失 | 跳过并 warn |
| 配置 `enabled=false` | debug 跳过 |

与 AI Ability `SkillSyncService` 一致：**不做 MQ 可靠投递**；依赖用户下次发问或 pot 回调再次触发。

---

## 12. 测试计划

| # | 用例 | 预期 |
|---|------|------|
| 1 | 用户仅有权限内标准已发布技能 | batch 仅 `add` |
| 2 | 用户自建已发布标准技能 | `add`；未发布自建不出现 |
| 3 | `default.permission.skill.id.list` 中技能 | 期望集合无（含用户对该 id 有权限的情况） |
| 4 | 权限收回 | 历史 ready → `delete` |
| 5 | 保存技能导致 process_desc 变更 | 历史已有 ready → `update`（非 `add`），sha256 更新 |
| 5b | 首次下发后再次保存并变更 | 第一次 `add`，第二次 `update` |
| 6 | 无变化二次触发 | 第 1 层时间未前进 → skip，不算 sha256 |
| 6b | 只改 detail 非 process_desc 字段 | 时间前进 → 算 sha256 → 相同则 skip |
| 7 | batch 失败 | 对话仍 `streamChat` 成功 |
| 8 | pot 未就绪 | 不调用 batch；回调就绪后补发 |
| 9 | 2 分钟内连续发问、技能无变更 | 同会话：conv-sync 挡掉；新会话：可再 sync 一次 |
| 10 | 标准技能发布后 | `catalog-rev` 旁路，下一问可突破会话间隔 |
| 11 | 仅权限收回 | `perm-hash` 旁路 |
| 12 | sync 进行中连发 5 条 | 仅 1 次 sync 成功，其余 `sync in progress skip` |
| 13 | 同会话第 2 次发问（间隔 1min） | `conversation sync skip` |
| 14 | 新建 conversationId 后发问 | 不受旧会话 conv-sync 影响 |

---

## 13. 分工与依赖

| 角色 | 事项 |
|------|------|
| agenticorcha-console-service（文永远） | 本方案 §9 实现、映射表、挂 OpenClaw 通道 |
| K8s 网关（朱天阳） | 提供稳定 `/skills/batch`；`userId=boId` 路由到 `u-{boId}-0` pod |
| 前端（魏泽华） | 通道切换与列表交互；**不直接调 batch** |

---

## 14. 决策记录

| 议题 | 决策 |
|------|------|
| 下发对象 | 仅 `version_type=2` 标准技能 |
| 未发布自建 | **不下发** |
| batch `userId` | **boId 字符串** |
| 默认系统技能列表 | **不下发**：`false` 不追加 + `removeAll(listDefaultPermissionSkillIds())` 显式排除 |
| 增量依据 | 本地 `user_openclaw_skill_deploy` + **两层**：`last_source_updated_at` 快筛 + `content_sha256` 终审 |
| batch operation | 首次 `add`；内容变更 `update`；移除 `delete` |
| 是否查 pod 技能列表 | **否**（主路径）；可选对账接口后续再加 |
| 与 AI Ability 同步 | 分表、分服务、并行 |
| 反向同步 | 本期不做 |
| 工具 skill_detail | 本期不单独 batch |
| 高频性能 | 用户锁忙时丢弃 + **会话 10min** + 用户 cooldown 120s + 旁路（§4.5） |
| `english_name` | 创建后不可改（门户 + 管理端 `version_type=2`）；pod 目录名与库一致，下发**无 rename 分支** |

---

## 15. 相关文档与代码

| 资源 | 路径 |
|------|------|
| OpenClaw 通道总设计 | [2026-04-16-openclaw-通道对接设计方案.md](./2026-04-16-openclaw-通道对接设计方案.md) |
| 权限技能解析 | `FunctionAIBrainServiceImpl#getPortalGeneralSkillsFunctionIds` |
| 标准技能描述 | `UserGeneralSkillsResolverImpl` |
| process_desc / tar | `FunctionPortalCreateServiceImpl#publishSkill` |
| AI Ability 同步（勿混用） | [技能同步第三方集成方案.md](../技能/外部对接/技能同步到第三方方案（李辉老师侧）) |
| OpenClaw 通道入口 | `OpenClawChannel`、`OpenClawCallbackServiceImpl` |

---

## 16. 修订记录

| 日期 | 说明 |
|------|------|
| 2026-06-23 | 初稿：范围、diff、表结构、挂点、已定 boId / 未发布不下发 |
| 2026-06-23 | 补充 `update` operation：内容变更用 update，不用 add 覆盖 |
| 2026-06-23 | 澄清 `useDefaultPermissionSkill=false` 为不追加，排除默认列表须 `removeAll` |
| 2026-06-23 | §4.1 明确两层变更检测（时间快筛 + sha256 终审）为必做，非可选 |
| 2026-06-23 | §4.5 高频性能：cooldown、debounce、catalog-rev、perm-hash 旁路 |
| 2026-06-23 | §4.5.2 补充 debounce 版本号合并算法、Redis 键、伪代码与时序 |
| 2026-06-23 | §4.4 明确 debounce 不需双重检查；闸门锁内检查或锁外快筛+锁内复检 |
| 2026-06-23 | §4.1.1 补充 sourceUpdatedAt 取值、null 退化、last_source_updated_at 读写与快筛比较 |
| 2026-06-23 | §9.3 实施执行计划；§14 标准版 english_name 不可改；状态改为可实施 |
| 2026-06-23 | 移除 `requireK8sGateway` 配置项；是否走 pod 由 OpenClaw 通道挂点决定 |
| 2026-06-23 | §4.5.2 改为方案 B：立即 sync + 用户锁忙时丢弃；移除 debounceMs / debounce Redis 键 |
| 2026-06-23 | §4.5.0 补充全量 sync 端到端流程图（触发入口 + executeFullSync 主流程） |
d
