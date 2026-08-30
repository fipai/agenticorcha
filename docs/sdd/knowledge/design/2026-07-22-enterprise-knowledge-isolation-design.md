# 企业级知识库隔离设计（数字人绑定 + AI 大脑按企业分割）

**日期**：2026-07-22  
**状态**：已确定（同日修正：多企业归属在知识库侧，非数字人侧）  
**范围**：agenticorcha-console-service（`:core`）+ 管理端 `nxin-manage-back-ui`（P0 运营能力）  
**关联**：[`2026-06-23-zsk-knowledge-base-design.md`](./2026-06-23-zsk-knowledge-base-design.md)、[`2026-06-24-knowledge-zsk-module-design.md`](./2026-06-24-knowledge-zsk-module-design.md)

---

## 1. 背景与目标

### 1.1 现状

- 知识库登记在全局表 `knowledge_base`，经中间表 `digital_knowledge` 绑定数字人。
- 运行时通过 `mergeBoundZskIntoMsgInput*` 将绑定的 ZSK UUID 与 `msgInput.knowledge_base_ids` 并集后交给 Zxh2 / FastChannel / OpenClaw。
- 对话侧原先不按企业裁剪；会话可显式传入任意 UUID。

### 1.2 目标（P0）

1. **一个知识库可归属多个企业**（中间表 `knowledge_base_enterprise`；`enterprise_id=0` 表示平台共享）。
2. 数字人 ↔ 知识库仍通过 `digital_knowledge` 绑定（一对多库即可）；**不再**把「多企业」理解成数字人跨企业预挂多种库。
3. 对话 / AI 大脑按**有效企业**裁剪：仅当知识库的企业集合包含「有效企业」或「平台 0」时可用。
4. 平台级与企业级数字人使用不同的有效企业判定规则。

### 1.3 非目标（本期不做）

- WeKnora 开放召回按 `tenant_id` 鉴权改造。
- 同一 ZSK UUID 多份镜像登记。
- 企业自助上传 / 解析 / 切片应用（内容生命周期仍在 ZSK）。
- 存量库自动猜测企业归属（默认挂平台 `0`，运营再补企业）。

---

## 2. 整体愿景（路线图）

| 阶段 | 内容 |
|------|------|
| **P0（本期）** | 知识库多企业归属 + 运行时按有效企业裁剪 + 管理端维护企业集合 |
| **P1** | 存量归属工具；绑定/召回审计日志 |
| **P2** | WeKnora `tenant_id` ↔ 企业映射 |
| **P3** | 企业自助知识库应用 |

---

## 3. 隔离模型与规则

### 3.1 架构

```mermaid
flowchart TD
  Admin[管理端创建/导入KB] -->|写入多企业| KBE[(knowledge_base_enterprise)]
  KB[(knowledge_base)] --> KBE
  Bind[数字人绑定] --> DK[digital_knowledge]
  DK --> KB
  Chat[对话 WebhookVo] --> Eff[解析 effectiveEnterpriseId]
  DH[digital_human 类型与企业] --> Eff
  ChatEnt[webhookVo.enterpriseId] --> Eff
  DK --> Merge[绑定库 union msgInput ids]
  Msg[msgInput.knowledge_base_ids] --> Merge
  Merge --> Scope[EnterpriseKbScopeFilter]
  KBE --> Scope
  Eff --> Scope
  Scope -->|按有效企业裁剪| Zxh2[Zxh2Channel]
  Scope --> Fast[FastChannel]
  Scope --> OC[OpenClaw]
```

### 3.2 规则表

| 规则 | 行为 |
|------|------|
| 知识库归属 | **一对多企业**（仅企业模式）或 **仅平台 0**；平台与指定企业**互斥**：选平台只保留 `0` 并移除全部企业；填企业则集合中不得含 `0` |
| 数字人绑定 | 仍用 `digital_knowledge`；校验库存在、未重复、status 有效。**不**校验「数字人企业 ∈ 知识库企业集合」 |
| 列表筛选 | 分页可按 `enterpriseId`：存在对应归属行即命中（含同时挂了其他企业的库） |
| 候选集合 | `candidates = 数字人绑定库 ∪ msgInput.knowledge_base_ids` |
| 召回白名单 | 有有效企业：知识库企业集合含 `effectiveEnterpriseId` **或** `0`；无有效企业：仅含 `0` 的库。未知/越权 id 丢弃并 warn |
| AI 大脑 | 只传过滤后的 `knowledge_base_ids` |
| WeKnora | 仍用开放 API Key；安全边界 = chatbot 白名单 |

### 3.3 「多企业绑定」与平台互斥

- **多企业**：同一知识库在「指定企业」模式下可挂多个企业 ID（均 `>0`）。
- **平台互斥**：选「平台共享」时中间表**仅保留** `enterprise_id=0`，已绑定企业全部移除；指定企业模式下**不得**再含 `0`。
- **数字人绑定**：仍用 `digital_knowledge`，与上述归属无关。

### 3.4 有效企业判定

| 数字人类型 | 判定条件 | `effectiveEnterpriseId` | 无会话企业时 |
|------------|----------|-------------------------|--------------|
| **平台级** | `type=0` 或 `enterpriseId` 为空/0 | **`webhookVo.enterpriseId`（主）** | 仅平台归属（含 `0`）的库 |
| **企业级** | `enterpriseId > 0` | **`digitalHuman.enterpriseId`（主）**；会话企业不覆盖 | 仍用数字人企业 |

### 3.5 伪代码

```text
if isPlatformDigitalHuman(dh):
  effectiveEnt = webhookVo.enterpriseId   // 可空
else:
  effectiveEnt = dh.enterpriseId

candidates = boundKbIds(dh) ∪ msgInput.knowledge_base_ids
// 每个 kb 有 enterpriseIds 集合（来自 knowledge_base_enterprise）

if effectiveEnt 有值:
  allow = { kb | 0 ∈ kb.enterpriseIds OR effectiveEnt ∈ kb.enterpriseIds }
else:
  allow = { kb | 0 ∈ kb.enterpriseIds }

finalIds = candidates ∩ allow.business_ids
```

---

## 4. 表结构与 SQL

增量脚本：`docs/sql/sqlupdate/2026/2026-07-22-knowledge-base-enterprise-id.sql`

**不在** `knowledge_base` 上增加 `enterprise_id` 列；企业归属仅存中间表。

```sql
CREATE TABLE IF NOT EXISTS `knowledge_base_enterprise` ( ... );

-- 存量默认挂平台 0
INSERT IGNORE INTO `knowledge_base_enterprise` (`knowledge_id`, `enterprise_id`, `status`)
SELECT `knowledge_id`, 0, 1 FROM `knowledge_base` WHERE `status` = 1;
```

列表按企业筛选：`EXISTS (SELECT 1 FROM knowledge_base_enterprise ...)`。  
实体上的 `enterpriseId` / `enterpriseIds` 均为非表字段（筛选参数 / 查询填充）。  
**精度约定**：企业 ID 超过 JS `Number.MAX_SAFE_INTEGER`，前后端 JSON **一律用字符串**（禁止 `Number()`），库内仍为 `bigint`。

---

## 5. 管理端 API / 绑定流程

| 能力 | 变更 |
|------|------|
| 创建 / ZSK 导入 | 入参 `enterpriseIds`；平台与企业互斥（含 0 则只写 `0`） |
| 编辑归属 | 支持覆盖/追加知识库的企业集合 |
| `base/pageList` | 可选 `enterpriseId`：EXISTS 中间表 |
| `human/{id}/add` | 数字人绑定库不变；列表返回 `enterpriseIds` |
| 缓存 V3 | `enterpriseIds` 数组，供运行时裁剪 |

---

## 6. AI 大脑三通道

`EnterpriseKbScopeFilter`：按知识库的 **enterpriseIds 集合** 判断是否落入有效企业范围。  
挂载点：Zxh2 / FastChannel / OpenClaw（merge 之后）。

---

## 7. 存量迁移

1. 执行增量 SQL：有 `enterprise_id` 的行迁入中间表；无则默认 `0`。
2. 运营为需共享的库追加企业行（INSERT 中间表）。
3. 未挂任何企业行的库视为不可用（实现上创建必写至少一行；历史灌入保证有行）。

---

## 8. 测试与验收（P0）

| # | 场景 | 期望 |
|---|------|------|
| 1 | 同一知识库挂企业 A、B（不含平台） | 中间表 2 行；列表可见 |
| 1b | 选平台共享 | 中间表仅 `0`；原企业行被移除 |
| 2 | 企业级数字人 A，绑定该库 | 有效企业 A 时可召回；msgInput 传入仅挂 B 的库则丢弃 |
| 3 | 平台数字人 + 会话企业 E | 可用「含 0 或含 E」的绑定库 ∪ msgInput |
| 4 | 平台数字人无会话企业 | 仅含 `0` 的库 |
| 5 | 分页按 enterpriseId=A | 返回挂了 A 的库（即使同时挂了 B） |
| 6 | OpenClaw 合法库召回 | 裁剪后仍可召回 |

---

## 9. 风险

| 风险 | 缓解 |
|------|------|
| 开放召回仍信任 API Key | P0 chatbot 白名单；P2 租户鉴权 |
| msgInput 伪造 id | 按中间表企业集合丢弃 |
| 只写冗余列未写中间表 | 创建/导入统一走写中间表服务方法 |

---

## 10. 实现清单

- [x] 设计修正（本文件）
- [x] 中间表 SQL + Dao + 迁移
- [x] Filter / 导入 / V3 / 管理端按 enterpriseIds
- [x] 单测
