# 定时任务升级方案：多执行人 + 执行时动态 dataset-token

> 版本：v1.4（**代码已落地**，2026-07-06 核对）  
> 日期：2026-06-18  
> 基线文档：[2026-04-15 定时任务方案.md](./2026-04-15%20定时任务方案.md)  
> 关联实现：`core/src/main/java/com/nxin/chatbot/schedule/**`

---

## 1. 背景与目标

### 1.1 现状

| 能力 | 当前实现 | 痛点 |
|------|----------|------|
| 执行人 | `schedule_task_def.executor_user_id` 单值；实例快照同字段 | 同一任务无法配置多人；Cron 续约/清理均按「任务 + 单执行人」维度 |
| dataset-token | 创建任务时写入 `payload_json.msgInput.datasetToken` 静态 JWT | JWT 有效期约 2h（`expires_in=7200`），长周期任务到期执行时 token 已失效，技能/数据集鉴权失败 |
| STS 换票 | 门户侧已有 `ArchitecturePrivilegesClient#fetchPdpiAccessToken`（需 Cookie） | 定时任务 Worker **无用户 Cookie**，不能复用门户换票链路 |

### 1.2 升级目标

1. **多执行人**：任务定义支持绑定多个执行人；触发、实例、权限、推送全链路可追踪到「本次实际执行人」。
2. **动态 dataset-token**：任务**执行瞬间**按执行人 + 企业/集团/菜单维度调用 STS 接口换取 token，写入 `msgInput.datasetToken`，不依赖创建时静态 token。
3. **token 缓存**：同一 `(userId, enterpriseId, groupId, menuId)` 在有效期内复用 Redis 缓存，降低 STS 压力、缩短执行冷启动。
4. **错位执行**：`ALL` 策略下 N 个执行人**不同时刻**入队/触发，削峰 STS、LLM、DB CAS 与 Stream 消费并发。

### 1.3 非目标（本期不做）

- 执行人维度的个性化 `payload_json` 差异（多人共用同一份业务 payload，仅 `boId`/token 按人变化）。
- 替换 `ArchitecturePrivilegesClient` 门户 Cookie 换票链路。
- `BIZ_API` 执行模式的多执行人扩展。

---

## 2. 全流程分析（现状 → 升级后）

### 2.1 阶段 A：注册（创建/编辑任务）

```mermaid
flowchart TD
    A[前端/Portal 提交任务] --> B{校验}
    B --> B1[执行人列表非空且去重]
    B --> B2[push_type / skill / cron 等既有规则]
    B --> B3[payload 含 groupId + enterpriseId]
    B1 --> C[写 schedule_task_def]
    B2 --> C
    B3 --> C
    C --> D[写 schedule_task_executor 多行]
    D --> E{route_strategy}
    E -->|ALL| F[为每个执行人各生成 1 条 INIT 实例]
    E -->|ROUND_ROBIN / RANDOM| G[选 1 人生成 1 条 INIT 实例]
    F --> F1{错位执行?}
    F1 -->|是| F2[plan = base + sortOrder × interval]
    F1 -->|否| F3[plan = base 同一时刻]
    F2 --> H[ZADD delayed 各实例不同 score]
    F3 --> H
    G --> H
```

**变更要点**：

| 步骤 | 现状 | 升级后 |
|------|------|--------|
| 执行人落库 | `def.executor_user_id` 单字段 | 新增关联表；`def.executor_user_id` **保留**为「主执行人/兼容字段」= 列表第一人 |
| 待执行实例唯一性 | `(task_def_id, executor_user_id)` 仅 1 条 pending | `route_strategy=ALL` 时每人 1 条；`ROUND_ROBIN/RANDOM` 时任务级 1 条 |
| 多执行人并发 | 不涉及 | `ALL` + 未错位时 N 人同秒入 `ready:stream`；**推荐默认开启错位**（§4.5） |
| payload | 可含静态 `datasetToken` | **创建时不再要求** `datasetToken`；若传入则忽略或仅作联调占位 |
| menu_id | 无 | 来自 Apollo `chatbot.schedule.dataset-token.menu-id` 或 `payload_json.menuId`（后者优先） |

### 2.2 阶段 B：到期入队（逻辑不变，时序可分散）

Redis Lua 原子 `ZREM + XADD`、批量 `INIT→READY` 逻辑**不变**。

差异：

- delayed 中同一 `task_def_id` 可能对应**多个** `instanceId`（多执行人 fan-out）。
- 开启错位后，各实例 **score（触发毫秒）不同**，调度器按时间先后分批摘取，天然削峰，**无需新增队列类型**。

### 2.3 阶段 C：执行（核心变更）

```mermaid
sequenceDiagram
    participant W as Schedule Worker
    participant DB as MySQL
    participant TC as DatasetTokenService
    participant R as Redis Cache
    participant STS as PDPI STS
    participant A as AgentTaskHandler
    participant LLM as LLM Channel

    W->>DB: CAS READY→RUNNING
    W->>DB: 读实例快照 executor_user_id / payload_json
    W->>TC: resolveToken(executor, enterprise, group, menu)
    TC->>R: GET cache key
    alt 缓存命中且未临近过期
        R-->>TC: token
    else 缓存未命中或需刷新
        TC->>STS: GET /sts?user_id&enterprise_id&group_id&menu_id
        STS-->>TC: token + expires_in
        TC->>R: SETEX cache
    end
    TC-->>W: datasetToken
    W->>A: build WebhookVo + 注入 msgInput.datasetToken
    A->>LLM: webhookChatChannel
```

**注入点（MUST）**：在 `ScheduleWebhookAssembler.buildForExecution` 之后、`AgentTaskHandler` 调用 `createLLMChannel` 之前，由 `ScheduleDatasetTokenService` 写入 `msgInput.datasetToken`。

**硬规则（延续 §11.2.1）**：

- `boId` **MUST** 取 `instance.executor_user_id`（按人执行）。
- **MUST NOT** 使用 `payload_json` 内历史静态 `datasetToken` 作为权威；执行时一律走 STS 或缓存。
- STS 失败：记 `result_code=TOKEN_FAIL`，按既有重试策略处理（`RetryableScheduleException` 若 STS 5xx/超时）。

#### 2.3.1 技能执行路由（`function_detail.version_type`）

任务带 `skill_id` 时，`AgentTaskHandler.prepareSkillMode` 按 `function_detail` 版本写入 `msgInput`（`skill_id` 仍存 **code**，执行时 `selectByCode`）：

| `version_type` | 含义 | 写入 `msgInput` | `LLMChannelFactory` 分支 |
|----------------|------|-----------------|--------------------------|
| **1**（默认） | 兼容版 | `functionCode` = 技能 code | `functionCode` → `selectByCode` |
| **2** | 标准版 | `sourceKey=ai_brain`、`atSkillId` = 技能 **主键 id**（字符串） | `handleOfAIBrainSkillCode` → `selectById` |

- 标准版 **MUST NOT** 再写 `functionCode`；`query` / `datasetToken` 等仍来自 `payload_json.msgInput`。
- 实现：`ScheduleSkillMsgInputSupport.applySkillToMsgInput`（`AgentTaskHandler` 内、`createLLMChannel` 前）。

### 2.4 阶段 D：Cron 续约 / 失败重试

| 场景 | 现状 | 升级后 |
|------|------|--------|
| Cron SUCCESS 后续约 | `enqueueSinglePendingInstance(def, next)` 1 条 | 按 `route_strategy` 生成下批实例（见 §4.3） |
| 失败重试 | 沿用失败实例的 `executor_user_id` | 不变；重试实例绑定原执行人 |
| 编辑任务改执行人列表 | 清理旧/新执行人 pending | 清理**所有**关联执行人 pending 后按新列表重排 |

### 2.5 权限与查询

| 操作 | 规则 |
|------|------|
| 创建/编辑/暂停/删除 | 仅 `created_by`（不变） |
| 取消实例 | 该实例的 `executor_user_id` **或** 任务创建人 |
| 我的任务列表 | `executor_user_id = me` **或** EXISTS `schedule_task_executor` |
| 任务实例列表 | 创建人看全部；执行人仅看 `executor_user_id = me` 的实例 |
| 结果会话查询 | 仍校验 `instance.executor_user_id = currentUserId` |

---

## 3. STS 接口约定

### 3.1 接口说明

| 项 | 值 |
|----|-----|
| 生产 Host | `pdpi.i.nxin.com` |
| 测试 Host | `pdpi.t.t.nxin.com` |
| Path | `/sts` |
| Method | GET |
| 鉴权 | 无 Cookie；服务端到服务端调用（内网） |

**Query 参数**：

| 参数 | 来源 | 必填 |
|------|------|------|
| `user_id` | `instance.executor_user_id` | 是 |
| `enterprise_id` | `payload_json.enterpriseId` / `WebhookVo.enterpriseId` | 是 |
| `group_id` | `payload_json.groupId` / `WebhookVo.groupId` | 是 |
| `menu_id` | `payload_json.menuId` 或 Apollo 默认 | 是 |

**请求示例**：

```
GET http://pdpi.i.nxin.com/sts?user_id=1673225&enterprise_id=634086739144001641&group_id=957088881000000&menu_id=2604291636446306701
```

**成功响应**：

```json
{
  "message": "success",
  "data": {
    "token": "eyJ0eXAiOiJKV1QiLCJhbGciOiJFZERTQSJ9...",
    "token_type": "Bearer",
    "expires_in": 7200
  },
  "timestamp": "2026-06-18T06:06:16.730619282+00:00"
}
```

**失败处理**：

| HTTP / message | 处理 |
|----------------|------|
| 2xx 且 `message=success` | 解析 `data.token` |
| 4xx | `NonRetryableScheduleException`（配置/权限错误，告警） |
| 5xx / 超时 | `RetryableScheduleException` |
| `data.token` 为空 | `TOKEN_FAIL` 终态失败 |

### 3.2 与门户 PDPI 的关系

| 对比项 | 门户 `ArchitecturePrivilegesClient` | 定时任务 STS |
|--------|--------------------------------------|--------------|
| 凭证 | 用户 Cookie | 无（内网服务身份） |
| 路径 | `/api/nxin.architecture.pdpi/1.0` | `/sts` |
| 使用场景 | 用户在线操作 | Worker 离线执行 |
| token 用途 | 相同：下游 `Authorization: Bearer {datasetToken}` | 同左 |

---

## 4. 多执行人设计

### 4.1 数据模型

#### 4.1.1 新增表 `schedule_task_executor`

```sql
CREATE TABLE IF NOT EXISTS `schedule_task_executor`
(
    `id`           bigint   NOT NULL AUTO_INCREMENT COMMENT '主键',
    `task_def_id`  bigint   NOT NULL COMMENT '任务定义 ID',
    `user_id`      bigint   NOT NULL COMMENT '执行人用户 ID',
    `sort_order`   int      NOT NULL DEFAULT 0 COMMENT '排序；ROUND_ROBIN 指针基准',
    `status`       tinyint  NOT NULL DEFAULT 1 COMMENT '1 启用 0 禁用',
    `created_time` datetime NULL DEFAULT CURRENT_TIMESTAMP,
    `updated_time` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_def_user` (`task_def_id`, `user_id`),
    KEY `idx_user` (`user_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='定时任务执行人';
```

#### 4.1.2 `schedule_task_def` 增量字段

```sql
ALTER TABLE `schedule_task_def`
    ADD COLUMN `executor_route_strategy` varchar(32) NOT NULL DEFAULT 'ALL'
        COMMENT '执行人路由：ALL/ROUND_ROBIN/RANDOM' AFTER `route_strategy`,
    ADD COLUMN `executor_stagger_seconds` int NOT NULL DEFAULT 30
        COMMENT '错位间隔秒数；0=同一时刻触发（仅 ALL 有效）' AFTER `executor_route_strategy`;
```

说明：

- 既有 `route_strategy` 预留「Worker 节点路由」，**不混用**；执行人路由用 `executor_route_strategy`。
- `executor_user_id` **保留**：写入时同步为执行人列表第一人，兼容旧接口与报表。

#### 4.1.3 实例表（可选审计字段）

`schedule_task_instance.executor_user_id` 语义不变：表示**本条实例**的实际执行人快照。

**SHOULD** 增加可选字段便于排查错位：

```sql
ALTER TABLE `schedule_task_instance`
    ADD COLUMN `stagger_index` int NULL DEFAULT 0
        COMMENT '本批次内错位序号（0 起，与 schedule_task_executor.sort_order 对齐）' AFTER `executor_user_id`;
```

`plan_trigger_time` 存**错位后的实际计划时刻**（非 Cron 基准时刻），与 `delayed` ZADD score 一致。

### 4.2 执行人路由策略

| 策略 | 枚举值 | 触发行为 | pending 唯一性 |
|------|--------|----------|----------------|
| 全部执行 | `ALL` | 每人各 1 实例，同触发时刻 | `(task_def_id, executor_user_id)` 各 1 条 |
| 轮询 | `ROUND_ROBIN` | 每次触发选 1 人 | `(task_def_id)` 仅 1 条 pending |
| 随机 | `RANDOM` | 每次触发随机 1 人 | 同 ROUND_ROBIN |

**ROUND_ROBIN 指针**：Redis key `chatbot:schedule:executor-rr:{taskDefId}` 存上次下标；选 `(lastIndex + 1) % N`。

默认值建议：

- 管理端新建任务：`ALL` + `executorStaggerSeconds=30`（多人默认错位；单人任务错位无效果）。
- 旧数据迁移：单执行人任务等价于 `ALL` 且仅 1 人；`executor_stagger_seconds` 默认 30。

### 4.3 Cron 续约算法（伪代码）

```
onInstanceSuccess(def, instance):
  if not cron: return
  baseNext = cronPlanner.next(def, instance.plan_trigger_time)  // Cron 基准下一触发点
  strategy = def.executor_route_strategy

  if strategy == ALL:
    executors = listExecutors(def.id)  // 按 sort_order 升序
    for i, userId in enumerate(executors):
      plan = applyStagger(baseNext, i, def.executor_stagger_seconds)
      enqueueSinglePendingInstance(def, plan, userId, staggerIndex=i)
  else if strategy == ROUND_ROBIN:
    userId = pickRoundRobin(def.id)
    enqueueSinglePendingInstance(def, baseNext, userId, staggerIndex=0)
  else if strategy == RANDOM:
    userId = pickRandom(def.id)
    enqueueSinglePendingInstance(def, baseNext, userId, staggerIndex=0)
```

`enqueueSinglePendingInstance` 签名扩展为 `(def, plan, executorUserId, staggerIndex, traceId)`，内部 `clearPendingInstances` 仅清理**该执行人**维度 pending。

### 4.4 错位执行设计（并发削峰）

#### 4.4.1 动机：并发风险面

`ALL` 策略下若 N 人在**同一 `plan_trigger_time`** 触发，会在极短时间叠加：

| 层级 | 并发现象 |
|------|----------|
| Redis `delayed` | Lua 一次 batch 可摘取 N 个 member，同批 `XADD` 进 `ready:stream` |
| Worker | 多实例 `XREADGROUP` 并行消费 N 条消息 |
| STS | N 个不同 `user_id` → N 次换票（缓存 key 按人隔离，无法合并） |
| LLM Channel | N 路 `webhookChatChannel` 同时发起，占满连接/限流配额 |
| DB | N 次 `READY→RUNNING` CAS、会话落库 |

token 缓存锁（§5.4）只能缓解**同人重复**惊群，无法解决**多人同刻** fan-out。

#### 4.4.2 方案：调度层时间错位（推荐）

**核心思路**：`executor_stagger_seconds` 表示同批次**总跨度**（默认 30s），在 `[base, base+span]` 内按执行人数均分：

```
intervalMs = batchSpanSeconds * 1000 / (executorCount - 1)   // executorCount > 1
plan(i)    = basePlan + i * intervalMs
```

**示例**（Cron `09:00`，5 人，`batchSpanSeconds=30`）：

| sort_order | user_id | plan_trigger_time | 步进 |
|:---:|:---:|:---:|:---:|
| 0 | A | 09:00:00 | — |
| 1 | B | 09:00:07.5 | +7.5s |
| 2 | C | 09:00:15 | +7.5s |
| 3 | D | 09:00:22.5 | +7.5s |
| 4 | E | 09:00:30 | +7.5s |

二人时步进等于总跨度（30s）；人数越多，单人间隔越小，**整批仍在 30s 窗口内完成**。

```mermaid
gantt
    title ALL 策略错位执行时间线（interval=60s）
    dateFormat HH:mm:ss
    axisFormat %H:%M:%S
    section 执行人A
    ZADD→执行     :a1, 09:00:00, 30s
    section 执行人B
    ZADD→执行     :b1, 09:01:00, 30s
    section 执行人C
    ZADD→执行     :c1, 09:02:00, 30s
```

#### 4.4.3 适用范围

| 场景 | 是否错位 | 说明 |
|------|----------|------|
| `ALL` + 创建首实例 | 是 | 按 `sort_order` 展开 |
| `ALL` + Cron 续约 | 是 | `baseNext` 为 Cron 基准，每人加偏移 |
| `ROUND_ROBIN` / `RANDOM` | 否 | 仅 1 实例，无 fan-out |
| `triggerNow` 立即执行 | **MAY** 错位 | 默认**不错位**（用户期望即时）；若一次触发多人且 `staggerSeconds>0`，**MAY** 从 `now` 起错开 |
| 失败重试 | 否 | 保持原执行人 + 退避时间，不叠加 staggerIndex |

#### 4.4.4 配置与上限

**任务级**（优先）：

| 字段 | 默认 | 说明 |
|------|------|------|
| `executor_stagger_seconds` | `30` | 同批次**总跨度**（秒）；`0` = 关闭错位 |

**全局**（Apollo 兜底 / 校验）：

```yaml
chatbot:
  schedule:
    executor-stagger:
      default-seconds: 30          # 批次总跨度默认值
      max-span-seconds: 600        # 单批次总跨度上限
      max-interval-seconds: 120    # 相邻步进间隔上限（二人时步进=总跨度）
```

**跨度校验（MUST）**：

```
batchSpan = executor_stagger_seconds
interval  = batchSpan / (N - 1)   // N > 1
if batchSpan > max-span-seconds 或 interval > max-interval-seconds:
  创建/编辑失败
```

例：10 人 × 60s = 540s < 600s ✓；20 人 × 60s 需调间隔或改策略。

#### 4.4.5 与既有并发机制的关系

错位执行是**调度层削峰**；以下机制**保留**作为执行层兜底，互为补充：

| 机制 | 层级 | 作用 |
|------|------|------|
| **错位执行** | 登记 / ZSet score | 降低同刻入队数量 |
| delayed Lua 原子摘取 | 调度 | 防多调度节点重复摘取 |
| DB `READY→RUNNING` CAS | 执行 | 防多 Worker 重复执行同实例 |
| dataset-token 分布式锁 | STS | 防同人同 key 惊群 |
| `workerReadCount` / batch | 消费 | 限制单轮拉取条数 |
| （可选）任务级 RUNNING 上限 | 执行 | 见 §4.4.6 |

#### 4.4.6 可选增强：任务级执行并发上限

若业务要求「同一任务定义同时最多 K 路在执行」（与错位正交），**MAY** 增加：

```
Redis: chatbot:schedule:running-count:{taskDefId}  INCR/DECR + 上限 K
Worker 抢占 RUNNING 前 tryAcquire；失败则延迟 requeue（或保持 READY 待 PEL 回收）
```

首期 **SHOULD NOT** 实现，优先靠错位 + 既有 CAS；仅在监控仍见尖峰时再开。

#### 4.4.7 排序稳定性

- 错位序号 **MUST** 与 `schedule_task_executor.sort_order` 一致（创建时按 `executorUserIds` 数组顺序写入）。
- 编辑任务若调整执行人顺序，**SHOULD** 清理 pending 后按新顺序重算错位。

### 4.5 API 变更摘要

**创建/编辑请求**新增：

```json
{
  "executorUserIds": [1673225, 1787161],
  "executorUserNames": ["自己", "张三"],
  "executorRouteStrategy": "ALL",
  "executorStaggerSeconds": 60,
  "payloadJson": "{\"groupId\":\"...\",\"enterpriseId\":\"...\",\"msgInput\":{\"query\":\"请生成日报\"}}"
}
```

上例：若 Cron 为每天 9:00，三人分别在 9:00 / 9:01 / 9:02 触发。

**执行人字段**：

| 字段 | 说明 |
|------|------|
| `executorUserIds` | 推荐；与 `executorUserNames` 同序、同长（去重后） |
| `executorUserNames` | 列表/详情回显；创建时可选，与 ids 对齐 |
| `executorUserId` | 兼容单值；与 `executorUserIds` 同时传时合并去重，单值排首位 |

校验：`executorUserId` 与 `executorUserIds` **至少一种非空**；仅传列表时服务端 `normalize` 补 `executorUserId=首人`。`executorUserIds` 支持 JSON 数字/字符串元素。

兼容：

- 仅传 `executorUserId`（单值）→ 等价 `executorUserIds: [executorUserId]`。
- **同时传** `executorUserId` 与 `executorUserIds` → **合并去重**，`executorUserId` 作为主执行人排在首位并写入 `def.executor_user_id`。
- 未传 `executorStaggerSeconds` → 服务端用全局默认 `30`；传 `0` 显式关闭错位。
- 响应 `taskDef` 回显 `executorUserIds`、`executorRouteStrategy`、`executorStaggerSeconds`。

---

## 5. dataset-token 缓存机制（细节 1）

### 5.1 设计原则

1. **执行时刷新**：缓存是优化，不是权威；权威来自 STS 实时响应。
2. **按执行上下文隔离**：不同用户、企业、集团、菜单不得共用 token。
3. **提前刷新**：在过期前 `refreshAheadSeconds` 主动换票，避免执行中 token 失效。
4. **故障降级**：缓存不可用 → 直连 STS；STS 失败不读过期缓存（**MUST NOT** 静默使用过期 token）。

### 5.2 Redis Key 设计

```
chatbot:schedule:dataset-token:{userId}:{enterpriseId}:{groupId}:{menuId}
```

| 字段 | 类型 | 说明 |
|------|------|------|
| value | JSON String | `{"token":"...","tokenType":"Bearer","expiresAt":1781769976000}` |
| TTL | 秒 | `expires_in - refreshAheadSeconds`，且 **≥ 60s** |

**refreshAheadSeconds** 默认 `300`（5 分钟），Apollo 可配：`chatbot.schedule.dataset-token.refresh-ahead-seconds`。

### 5.3 读取流程

```
resolveToken(userId, enterpriseId, groupId, menuId):
  cached = redis.get(key)
  if cached != null:
    if now < cached.expiresAt - refreshAheadSeconds:
      return cached.token
  fresh = stsClient.fetch(userId, enterpriseId, groupId, menuId)
  expiresAt = now + fresh.expiresIn * 1000
  redis.setex(key, ttlSeconds(fresh.expiresIn), serialize(fresh))
  return fresh.token
```

### 5.4 并发控制（同一 key 惊群）

多实例 Worker 同时 miss 时 **SHOULD** 使用 Redisson 分布式锁：

```
lockKey = chatbot:schedule:dataset-token:lock:{userId}:{enterpriseId}:{groupId}:{menuId}
tryLock(3s wait, 10s lease)
  double-check cache
  if still miss: call STS + set cache
```

未拿到锁的线程 **SHOULD** 短暂自旋重读缓存（50ms × 最多 20 次），仍失败则直接调 STS。

### 5.5 配置项（Apollo）

```yaml
chatbot:
  schedule:
    dataset-token:
      enabled: true                    # 总开关；false 时仅告警并失败（不回退静态 token）
      host: pdpi.i.nxin.com            # 测试：pdpi.t.t.nxin.com
      scheme: http
      connect-timeout-ms: 3000
      read-timeout-ms: 5000
      menu-id: "2604291636446306701"   # 全局默认 menu_id
      refresh-ahead-seconds: 300
      cache-enabled: true
```

### 5.6 监控指标

| 指标 | 说明 |
|------|------|
| `schedule_dataset_token_cache_hit` | 缓存命中 |
| `schedule_dataset_token_cache_miss` | 缓存未命中 |
| `schedule_dataset_token_sts_latency_ms` | STS 耗时 |
| `schedule_dataset_token_fail` | 按错误码分类 |

### 5.7 安全

- token **MUST NOT** 写入 `schedule_task_def.payload_json` 持久化。
- 日志脱敏：仅打印 token 前 8 后 4 字符。
- Redis value 使用既有 FastJSON2 序列化；key 不含敏感信息。

---

## 6. 代码改造清单

### 6.1 新增类

| 类 | 职责 |
|----|------|
| `PdpiStsClient` | HTTP 调用 `/sts`，解析响应为 `DatasetToken` record |
| `ScheduleDatasetTokenService` | 缓存 + 锁 + `resolveForInstance(instance)` |
| `ScheduleExecutorService` | 执行人 CRUD、路由选取、RR 指针、`applyStagger` |
| `ExecutorRouteStrategyEnum` | ALL / ROUND_ROBIN / RANDOM |
| `ScheduleStaggerPlanner` | 计算每人 `plan_trigger_time`、校验 `max-span` |
| `ScheduleSkillMsgInputSupport` | 按 `version_type` 写 `functionCode` 或 `atSkillId` |
| `ScheduleExecutorUserIdsResolver` / `ScheduleExecutorUserNamesResolver` | 执行人 id/姓名合并去重 |
| `FlexibleLongListDeserializer` | `executorUserIds` 反序列化兼容字符串元素 |

### 6.2 修改类

| 类 | 变更 |
|----|------|
| `ScheduleTaskServiceImpl` | 多执行人落库；执行人校验/normalize；Cron 续约 |
| `AgentTaskHandler` | STS 换票 + `ScheduleSkillMsgInputSupport` 技能路由 |
| `ScheduleWebhookAssembler` | 合并 token 到 `msgInput`；剥离 payload 内旧 `datasetToken` |
| `ScheduleTaskCreateRequest` / `UpdateRequest` | 多执行人、姓名列表、`executorUserIds` 反序列化 |
| `ScheduleTaskController` / `ScheduleTaskPortalController` | 创建前执行人非空校验 |

### 6.3 执行链路注入示例

```java
// AgentTaskHandler.execute() 内，buildForExecution 之后
String token = scheduleDatasetTokenService.resolveForInstance(instance);
if (token == null) {
    return TaskExecutionResult.builder()
        .success(false).resultCode("TOKEN_FAIL")
        .resultMessage("dataset-token 获取失败").build();
}
JSONObject msg = parseMsgInput(vo);
msg.put("datasetToken", token);
vo.setMsgInput(msg.toJSONString());
```

---

## 7. 数据迁移

```sql
-- 1. 新表 + 新字段（见 §4.1）

-- 2. 历史执行人迁移
INSERT INTO schedule_task_executor (task_def_id, user_id, sort_order, status)
SELECT id, executor_user_id, 0, 1
FROM schedule_task_def
WHERE executor_user_id IS NOT NULL AND is_deleted = 0;

-- 3. 默认策略与错位间隔
UPDATE schedule_task_def SET executor_route_strategy = 'ALL' WHERE executor_route_strategy IS NULL;
UPDATE schedule_task_def SET executor_stagger_seconds = 30 WHERE executor_stagger_seconds IS NULL;
```

**payload 清理（可选运维脚本）**：批量移除 `payload_json` 内 `msgInput.datasetToken`，避免误导排查。

---

## 8. 测试计划

| 用例 | 验证点 |
|------|--------|
| 多执行人 ALL + Cron | 到期产生 N 条实例；每人 `boId`、token 各自正确 |
| 错位执行 3 人 interval=60s | `plan_trigger_time` 相差 60s；`delayed` score 递增；9:00 仅 1 人入 ready |
| stagger=0 显式关闭 | N 人同刻进 ready；用于压测对比 |
| 跨度超限 20人×60s | 创建/编辑返回校验错误 |
| ROUND_ROBIN 连续 3 次 Cron | 执行人轮换；Redis 指针递增 |
| token 缓存命中 | 第二次执行同上下文不调 STS（Mock 计数） |
| token 临近过期 | `expires_in=400`、ahead=300 时触发刷新 |
| STS 5xx | 实例 FAILED + 重试 |
| STS 4xx | 不重试，告警 |
| 缺 groupId/enterpriseId | 创建校验失败 |
| 编辑增减执行人 | 旧 pending 清理；新 pending 按策略生成 |
| 兼容单 `executorUserId` 创建 | 行为与升级前一致 |
| 仅传 `executorUserIds` 创建/编辑 | 不报 `executor_user_id 必填` |
| 标准版技能 `version_type=2` | `msgInput` 含 `atSkillId`+`sourceKey`，走 AI 大脑链路 |
| 兼容版技能 `version_type=1` | `msgInput` 含 `functionCode`，走原链路 |

---

## 9. 上线与回滚

| 步骤 | 说明 |
|------|------|
| 1 | 执行 DDL + 数据迁移 |
| 2 | 部署代码；`dataset-token.enabled=false` 灰度 |
| 3 | 测试环境指向 `pdpi.t.t.nxin.com` 验证 STS |
| 4 | 生产开启 `enabled=true`；观察缓存命中率与 STS 错误率 |
| 回滚 | 关闭 `enabled` 不能恢复静态 token（已禁止）；回滚代码 + 保留多执行人表无妨 |

---

## 10. 开放问题（评审）

| # | 问题 | 建议 |
|---|------|------|
| 1 | `menu_id` 是否随技能/数字人变化 | 首期 Apollo 全局默认；后续可扩展 `skill_id → menu_id` 映射 |
| 2 | ~~`ALL` 策略下 N 人同时触发对 LLM 的压力~~ | **v1.1 已解**：默认 `executor_stagger_seconds=30` 错位执行；极端场景可调 `ROUND_ROBIN` 或 `stagger=0` |
| 3 | 公司工作任务同步是否一人一条 | 维持「每实例一条」；与公司侧确认多人 fan-out |
| 4 | Portal 无 CAS 接口是否支持多执行人 | `ScheduleTaskPortalController` 同步扩展 `executorUserIds` |
| 5 | `triggerNow` 多人是否错位 | 首期默认不错位；若需可配置 `trigger-now-stagger-enabled` |

---

## 11. 修订记录

| 版本 | 日期 | 说明 |
|------|------|------|
| v1.0 | 2026-06-18 | 初稿：多执行人全流程 + STS 动态 token + Redis 缓存 |
| v1.1 | 2026-06-18 | 新增 §4.4 错位执行：ZSet score 时间分散，默认 interval=30s，含跨度上限与测试用例 |
| v1.2 | 2026-06-18 | 开发落地；修复 ALL+Cron 多实例重复续约（Redis cron-renew 锁） |
| v1.3 | 2026-06-19 | §2.3.1 技能 `version_type` 路由；§4.5 执行人 ids/姓名与校验；用户端多选执行人 |
| v1.4 | 2026-06-23 | 错位改为批次总跨度均分间隔；Cron 续约等同批次未跑完时延后 |
| v1.5 | 2026-07-06 | **文档与代码对齐**：多执行人、`ScheduleDatasetTokenService`、Worker 动态 token 已在代码落地；灰度由 Apollo `chatbot.schedule.dataset-token.enabled` 控制 |
