# 集团/企业级 Token 消耗与请求次数控额设计

**日期**：2026-07-28  
**状态**：P0 企业级数据记录实施中（2026-07-29）  
**范围**：agenticorcha-console-service（`:core`）+ 管理端 `nxin-manage-back-ui`  
**关联**：
- [`2026-06-22-token-usage-statistics-design.md`](./2026-06-22-token-usage-statistics-design.md)
- [`2026-07-08-token-statistics-phase123-supplement-design.md`](./2026-07-08-token-statistics-phase123-supplement-design.md)
- [`../knowledge/design/2026-07-22-enterprise-knowledge-isolation-design.md`](../../knowledge/design/2026-07-22-enterprise-knowledge-isolation-design.md)

---

## 1. 背景与目标

### 1.1 现状

| 能力 | 现状 |
|------|------|
| Token 明细 | `chat_message_token` 已落库 input/output/cache，通道统一经 `TokenUsageRecorder` |
| 请求次数 | 管理端以 `chat_message_history` 行数作「问题次数」 |
| 组织维 | `WebhookVo` / `chat_stage_*` 已有集团、企业；**Token/History 明细无组织字段** |
| 控额 | `:core` **无**配额；`ClawAgent.tenant_quota` 独立模块，不接入本管理端 |
| 开通 | 现有 `activation_record` 仅服务「功能×企业×数字人」技能开通，**不可复用**为本方案 |

### 1.2 目标

1. **记账组织化**：`chat_message_token` + `chat_message_history` **双表冗余**写入 `enterprise_id`、`group_id`（**业务集团，着重标识**）。
2. **轻量控额**：按集团/企业配置 Token 总量与请求次数上限（日/月），Redis 热路径预检 + MySQL 对账。
3. **开通闭环**：开通列表、开通管理（开/关/改配额）、企业级统计面板。
4. **开关分层**：全局 / 指标 / 行级启停解耦；**记账与限流分离**（关限流仍记账）。

### 1.3 非目标（本期不做）

- 对接 ClawAgent `tenant_quota` 或跨模块统一配额中心。
- 按用户 / 数字人 / 通道的细粒度配额（表结构预留扩展，首期不做 UI）。
- 超额降级模型、排队、计费结算、订单支付流。
- 改造 `chat_message_conversation.group_id`（会话文件夹，语义冲突，不动）。

### 1.4 已确认决策

| 决策点 | 选择 |
|--------|------|
| 明细组织字段 | **C**：Token + History 双表冗余 |
| 整体方案 | **方案二**：轻量控额 |
| 管理端补齐 | 开通列表 + 开通管理 + 企业级统计面板 |
| 超额策略（建议默认） | 软硬结合：超 soft 告警；超 hard 且 `policy=REJECT` 时阻断（可配置为仅告警） |

---

## 2. 概念与命名

### 2.1 组织层级

```text
集团(group_id)          ← WebhookVo.groupId / chat_stage.group_id
  └── 企业(enterprise_id)    ← WebhookVo.enterpriseId / OrgDetail.id
        └── 场(factory_id)   ← 本期控额不使用，仅记账可选扩展
```

| 字段名（DB/API） | 含义 | 切勿混淆 |
|------------------|------|----------|
| `group_id`（本方案明细/控额相关表） | **业务集团 ID（着重标识）** | 与 `WebhookVo.groupId`、`chat_stage_*.group_id` 同义 |
| `enterprise_id` | **企业 / 组织 Org ID** | 与知识库中间表、会话表一致；字符串入库防 JS 精度丢失 |
| `chat_message_conversation.group_id` | 会话文件夹 | **同名不同义**，禁止与明细表 `group_id` JOIN 混用 |

### 2.2 「开通」语义（本方案）

> **开通** = 某集团或某企业被纳入「用量控额产品」：创建开通主档 + 默认配额行，可启停、可改限额。

与 `activation_record`（功能开通）无关；本方案使用独立表 `org_usage_activation`。

### 2.3 指标口径

| 指标 | 计数来源 | 说明 |
|------|----------|------|
| `REQUEST_COUNT` | 每次成功落库一条问答 history（一问一次） | 预检在调 LLM **前** incr 或 check；失败策略见 §6.4 |
| `TOKEN_TOTAL` | `SUM(chat_message_token.token_num)` / Redis 累加 | 预检只能做「已用 vs 上限」；当次消耗事后累加 |
| `TOKEN_INPUT` / `TOKEN_OUTPUT` | 可选扩展 | 首期可不配，表结构支持 |

---

## 3. 总体架构

```mermaid
flowchart TB
  subgraph Admin[管理端]
    AL[开通列表]
    AM[开通管理]
    EP[企业级统计面板]
    GS[全局统计扩展筛选]
  end

  subgraph Core[agenticorcha-console-service :core]
    WH[对话入口 WebhookVo]
    QC[UsageQuotaChecker]
    LLM[LLM 通道]
    TUR[TokenUsageRecorder]
    HIS[History 落库]
  end

  subgraph Store[存储]
    ACT[(org_usage_activation)]
    CFG[(org_usage_quota_config)]
    TOK[(chat_message_token)]
    HST[(chat_message_history)]
    RDS[(Redis 窗口计数)]
  end

  AL --> ACT
  AM --> ACT
  AM --> CFG
  EP --> TOK
  EP --> HST
  EP --> CFG
  GS --> TOK
  GS --> HST

  WH --> QC
  QC -->|未开通或开关关| LLM
  QC -->|已开通且超硬限 REJECT| Reject[拒绝提问]
  QC -->|通过| LLM
  LLM --> TUR
  TUR --> TOK
  HIS --> HST
  TUR --> RDS
  HIS --> RDS
  QC --> ACT
  QC --> CFG
  QC --> RDS
```

### 3.1 模块边界

| 模块 | 职责 |
|------|------|
| `usagequota`（新建包，建议 `com.nxin.chatbot.usagequota`） | 开通 CRUD、配额 CRUD、Checker、Redis 计数、管理 API |
| `conversation` / `TokenUsageRecorder` | 明细写入时带组织字段；调用计数钩子 |
| `digital.statistic` | 扩展组织筛选；新增企业面板聚合 API |
| 管理端 | 开通列表 / 开通管理 / 企业面板三页（或同菜单下三 Tab） |

---

## 4. 数据模型

### 4.1 明细表改造（双表冗余）

SQL 文件：`docs/sql/sqlupdate/2026/2026-07-29-chat-message-org-attrs.sql`

```sql
-- Token 明细
ALTER TABLE chat_message_token
  ADD COLUMN enterprise_id  VARCHAR(64) NOT NULL DEFAULT '0' COMMENT '企业ID（Org）；0=未设置' AFTER system_id,
  ADD COLUMN group_id  VARCHAR(64) NOT NULL DEFAULT '0' COMMENT '业务集团ID（WebhookVo.groupId；非会话文件夹）；0=未设置' AFTER enterprise_id,
  ADD KEY idx_token_enterprise_ctime (enterprise_id, create_time),
  ADD KEY idx_token_group_ctime (group_id, create_time);

-- History（请求次数组织维）
ALTER TABLE chat_message_history
  ADD COLUMN enterprise_id  VARCHAR(64) NOT NULL DEFAULT '0' COMMENT '企业ID（Org）；0=未设置' AFTER system_id,
  ADD COLUMN group_id  VARCHAR(64) NOT NULL DEFAULT '0' COMMENT '业务集团ID（WebhookVo.groupId；非会话文件夹）；0=未设置' AFTER enterprise_id,
  ADD KEY idx_history_enterprise_ctime (enterprise_id, create_time),
  ADD KEY idx_history_group_ctime (group_id, create_time);
```

**写入规则**：

1. History 创建时：从 `WebhookVo.enterpriseId` / `groupId` 写入（空则 `''`）。
2. Token upsert 时：优先用同次请求上下文；若缺则按 `conversation_id` 回查会话 `enterprise_id`，集团仍取上下文或 stage；最终允许空串。
3. 两表字段类型统一 `VARCHAR(64)`，与知识库企业 ID 字符串策略一致，避免 JS Number 精度问题。

**存量回填（可选脚本，同日或次日）**：

- 企业：`conversation_id → chat_message_conversation.enterprise_id`
- 集团：`question_id / conversation_id → chat_stage_detail.group_id`（能关联则填，否则保持 `''`）
- 回填失败不影响新流量控额。

### 4.2 开通主档 `org_usage_activation`

```sql
CREATE TABLE org_usage_activation (
  id                BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  scope_type        VARCHAR(16)  NOT NULL COMMENT 'BLOC / ENTERPRISE',
  scope_id          VARCHAR(64)  NOT NULL COMMENT '集团ID或企业ID',
  scope_name        VARCHAR(128) NOT NULL DEFAULT '' COMMENT '名称快照（便于列表）',
  parent_bloc_id    VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '企业开通时冗余所属集团，便于集团汇总',
  status            TINYINT      NOT NULL DEFAULT 1 COMMENT '1已开通有效 0停用/关闭',
  remark            VARCHAR(255) NULL COMMENT '备注',
  activated_by      BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '开通操作人',
  activated_by_name VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '开通人姓名快照',
  activated_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '开通时间',
  create_by         BIGINT UNSIGNED NOT NULL DEFAULT 0,
  update_by         BIGINT UNSIGNED NOT NULL DEFAULT 0,
  create_time       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_scope (scope_type, scope_id),
  KEY idx_status_activated (status, activated_at),
  KEY idx_parent_bloc (parent_bloc_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='集团/企业用量控额开通主档';
```

### 4.3 配额配置 `org_usage_quota_config`

```sql
CREATE TABLE org_usage_quota_config (
  id                BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  activation_id     BIGINT UNSIGNED NOT NULL COMMENT '关联开通主档',
  scope_type        VARCHAR(16)  NOT NULL COMMENT '冗余：BLOC / ENTERPRISE',
  scope_id          VARCHAR(64)  NOT NULL COMMENT '冗余 scope_id',
  metric_type       VARCHAR(32)  NOT NULL COMMENT 'REQUEST_COUNT / TOKEN_TOTAL / TOKEN_INPUT / TOKEN_OUTPUT',
  window_kind       VARCHAR(16)  NOT NULL COMMENT 'DAY / MONTH',
  limit_value       BIGINT       NOT NULL COMMENT '硬上限',
  soft_limit        BIGINT       NULL COMMENT '软阈值；空表示不告警',
  policy_on_exceed  VARCHAR(32)  NOT NULL DEFAULT 'REJECT' COMMENT 'REJECT / NOTIFY_ONLY',
  enabled           TINYINT(1)   NOT NULL DEFAULT 1 COMMENT '行级启停',
  create_by         BIGINT UNSIGNED NOT NULL DEFAULT 0,
  update_by         BIGINT UNSIGNED NOT NULL DEFAULT 0,
  create_time       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_activation_metric_window (activation_id, metric_type, window_kind),
  KEY idx_scope_metric (scope_type, scope_id, metric_type, enabled)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='开通对象配额明细';
```

### 4.4 默认配额模板（开通时写入）

可通过 Apollo 覆盖默认值；开通时按模板插入（含总额 TOTAL）：

| metric_type | window_kind | limit_value（示例） | soft_limit | policy |
|-------------|-------------|-------------------|------------|--------|
| REQUEST_COUNT | TOTAL | 100000 | 80000 | REJECT |
| TOKEN_TOTAL | TOTAL | 500_000_000 | 400_000_000 | REJECT |
| REQUEST_COUNT | DAY | 1000 | 800 | REJECT |
| REQUEST_COUNT | MONTH | 20000 | 16000 | REJECT |
| TOKEN_TOTAL | DAY | 5_000_000 | 4_000_000 | REJECT |
| TOKEN_TOTAL | MONTH | 100_000_000 | 80_000_000 | REJECT |

`TOTAL`：累计不按日/月重置（私有化开通「总额」）；日/月为辅助控速。

### 4.5 Redis 键设计

```text
usagequota:used:{scopeType}:{scopeId}:{metric}:{windowKind}:{windowKey}
# 例：usagequota:used:ENTERPRISE:12345:TOKEN_TOTAL:DAY:20260728
#     usagequota:used:GROUP:99:REQUEST_COUNT:MONTH:202607
#     usagequota:used:ENTERPRISE:12345:TOKEN_TOTAL:TOTAL:ALL

TTL：DAY → 2 天；MONTH → 40 天；TOTAL → 不过期或极长 TTL（覆盖合同期）
```

热路径用 Lua：`checkAndIncr`（请求次数）/ `get` + 事后 `incrBy`（Token）。

可选日汇总表 `org_usage_daily`（P2+）：降低大表 SUM 压力；首期可用 Redis + 明细 SUM 对账。

---

## 5. 配置开关分层

| 层级 | 配置项 | 默认 | 作用 |
|------|--------|------|------|
| L0 全局 | Apollo `chatbot.usage-quota.enabled` | `false` | 总开关；关则 Checker 直接放行 |
| L1 指标 | `chatbot.usage-quota.request-enabled` / `token-enabled` | `true`（在 L0 开时） | 只开次数或只开 Token |
| L2 开通主档 | `org_usage_activation.status` | 开通=1 | 关闭开通 = 该组织不参与限流 |
| L3 配额行 | `org_usage_quota_config.enabled` | 1 | 单指标启停 |
| L4 策略 | `policy_on_exceed` | REJECT | REJECT 阻断；NOTIFY_ONLY 仅告警 |
| 记账 | Token/History 组织字段 | **始终写** | 与限流开关无关 |

**判定伪代码**：

```text
if !apollo.usageQuota.enabled → PASS
if !hasActiveActivation(enterprise) && !hasActiveActivation(bloc) → PASS  // 未开通不限
load quotas(enterprise) then quotas(bloc)
for each enabled metric matching L1:
  if used + delta > hard && policy==REJECT → REJECT
  if used + delta > soft → NOTIFY
PASS
```

继承与叠加：

1. **未开通**：不限流（仅记账）。
2. **仅企业开通**：只检企业配额。
3. **仅集团开通**：该集团下所有企业流量计入集团配额并检查。
4. **两者皆开通**：先检企业，再检集团（企业消耗同时累加集团 Redis 计数）。
5. 企业 `parent_bloc_id` 在开通时写入，变更集团归属需运营在开通管理中更新。

---

## 6. 运行时流程

### 6.1 提问预检（请求次数）

```text
用户提问
  → 解析 enterpriseId / groupId
  → L0 关？→ 放行
  → 解析有效开通（企业优先有主档，否则看集团）
  → 无开通 → 放行
  → REQUEST 指标启用？→ Redis GET 日/月 used
  → 超 hard + REJECT → 返回业务错误码（建议 42901）+ 文案「本企业今日对话次数已达上限」
  → 通过 → 继续 LLM（请求次数在 history 成功写入后 incr；或预检占位 + 失败回滚，见下）
```

### 6.2 Token 事后累加

```text
token_usage 回调
  → TokenUsageRecorder.upsert（写入 enterprise_id / group_id）
  → 若 L0 开且存在开通 → Redis INCRBY TOKEN_* 
  → 若 incr 后越过 soft → 打告警日志 / 可选通知
  → 不因 Token 事后超额打断已生成的回复（当次已发生）；下次预检可对 TOKEN 做「已用≥hard」阻断新请求
```

### 6.3 History 写入

创建 `chat_message_history` 时同步写入组织字段，并在成功后对 `REQUEST_COUNT` 做 Redis incr（企业 + 集团若开通）。

### 6.4 并发与一致性

| 问题 | 策略 |
|------|------|
| 预检与完成之间的竞态 | REQUEST 使用 Lua `checkAndIncr` 预占；LLM/落库失败则 `decr`（最佳努力） |
| Redis 丢失 | 定时任务按明细 SUM 校准当日/当月键（低频，如每小时） |
| 未带企业 ID 的请求 | 组织字段写 `''`；不命中任何企业开通；若仅集团开通且缺集团 ID → 不限流并打 warn |

### 6.5 阻断响应

- HTTP/业务码：与现有 `AjaxResult` 风格一致，如 `code=42901`，`msg` 可配置。
- 门户前端展示友好提示；不进入 LLM 计费路径。

---

## 7. 管理端能力设计

菜单建议挂在「数字人 / 运营」下，与现有 Token 统计并列：

```text
用量控额
  ├── 开通列表
  ├── 开通管理（也可做成列表行内「管理」抽屉）
  └── 企业统计面板
```

现有 `digital/statistics` **保留为平台全局观测**，增加企业/集团筛选项；企业面板是**面向单企业运营视图**。

### 7.1 开通列表

**用途**：运营查看哪些集团/企业已开通控额，及当前状态与用量概览。

| 列 | 说明 |
|----|------|
| 范围类型 | 集团 / 企业 |
| 名称 | `scope_name` |
| scopeId | 可复制 |
| 所属集团 | 企业行展示 `parent_bloc_id` 名称 |
| 状态 | 有效 / 已关闭 |
| 开通时间 / 开通人 | |
| 今日请求 | used / limit（取 REQUEST DAY） |
| 今日 Token | used / limit |
| 本月 Token | used / limit |
| 操作 | 管理、关闭/重新开启、进入企业面板 |

**筛选**：类型、状态、名称/ID、所属集团、开通时间范围。  
**操作**：

- 「新建开通」→ 开通管理表单  
- 「关闭」→ `activation.status=0`（保留配置，限流立即失效）  
- 「重新开启」→ `status=1`

API：

| 方法 | 路径 | 说明 |
|------|------|------|
| POST | `/api/manage/v1/usage-quota/activation/pageList` | 分页列表（含用量摘要） |
| POST | `/api/manage/v1/usage-quota/activation/open` | 新建开通（写主档 + 默认配额） |
| PUT | `/api/manage/v1/usage-quota/activation/status` | 开/关 |
| GET | `/api/manage/v1/usage-quota/activation/detail` | 详情含配额行 |

### 7.2 开通管理

**用途**：对单条开通进行配额维护。

表单字段：

1. 范围类型：集团 / 企业（创建后不可改）
2. 选择器：复用 `EnterpriseSelect`；集团先支持 ID + 名称手工/接口
3. 企业开通时必填或可解析 `parentBlocId`
4. 配额表格（可编辑多行）：
   - 指标、窗口、硬上限、软阈值、超额策略、行级启用
5. 备注

校验：

- 同一 `(scope_type, scope_id)` 不可重复开通（唯一键）
- `soft_limit` 为空或 `< limit_value`
- `limit_value > 0`

API：

| 方法 | 路径 | 说明 |
|------|------|------|
| PUT | `/api/manage/v1/usage-quota/config/save` | 批量保存某开通下的配额行 |
| GET | `/api/manage/v1/usage-quota/config/list` | 按 activationId 列出 |

关闭某配额行 `enabled=0` 不等同关闭开通：仅该指标不限。

### 7.3 企业级统计面板

**用途**：进入某个**已开通企业**（或从列表点入）查看用量健康度与构成，支撑运营判断是否调额。

#### 布局（单企业上下文）

1. **页头**：企业名、企业 ID、所属集团、开通状态、快捷「调整配额」
2. **用量仪表盘（对配额）**
   - 今日/本月：请求次数、Token 总量进度条（used / limit / soft 线）
   - 状态标签：正常 / 接近软限 / 已触硬限
3. **趋势**
   - 近 30 日：请求次数折线、Token 折线（可双轴）
4. **构成（复用现有统计能力，强制带 enterpriseId）**
   - 模型构成、通道构成、数字人 TopN、用户 TopN
5. **明细入口**
   - 跳转全局统计页并预填该企业筛选；或页内下钻 questionDetail
6. **导出**
   - 该企业 CSV（汇总 + 日趋势 + 模型/通道）

#### API（新建或扩展）

| 方法 | 路径 | 说明 |
|------|------|------|
| GET | `/api/manage/v1/usage-quota/enterprise/overview` | 仪表盘：配额 + used + 状态 |
| POST | `/api/manage/v1/usage-quota/enterprise/dayTrend` | 日趋势（请求 + token） |
| POST | `/api/manage/v1/statistic/...` 扩展 | 现有 statistic 接口增加 `enterpriseId` / `groupId` 筛选 |

集团视角（可选同页 Tab）：选集团后聚合下属已开通企业用量；集团配额进度单独展示。

### 7.4 全局统计页增强

`StatisticParam` / History `Statistic_Where_Clause` / `TokenStatistic_Where_Clause` 已支持：

- `enterpriseId`（企业）
- `groupId`（业务集团，着重标识）

管理端 `digital/statistics` 筛选区已增加「集团Id / 企业Id」；导出 CSV 同参。
存量未回填行的组织字段为空串，筛选时不会命中旧数据。

**存量回填**：见 `docs/sql/sqlupdate/2026/2026-07-29-chat-message-org-attrs-backfill.sql`  
优先从 `history.params`（WebhookVo）提取 `enterpriseId`/`groupId`，再补会话企业、stage 明细，最后同步 Token。

---

## 8. 后端改造清单

### 8.1 写入链路

| 点 | 改造 |
|----|------|
| History 插入 | 写入 `enterprise_id` / `group_id`；成功后 REQUEST incr |
| `TokenUsageRecorderImpl` | upsert 带组织字段；TOKEN incr |
| 各通道回调 | 保证上下文能传到 Recorder（WebhookVo 或显式 org 参数） |

### 8.2 预检挂载点

在「即将调用 LLM」的统一入口挂 `UsageQuotaChecker.checkRequest(...)`（优先选会话服务/通道路由汇聚点，避免每个通道漏挂）。  
未开通或开关关 → 空操作。

### 8.3 包与类（建议）

```text
com.nxin.chatbot.usagequota
  ├── domain / OrgUsageActivation, OrgUsageQuotaConfig
  ├── dao / xml
  ├── service / ActivationService, QuotaConfigService, UsageQuotaChecker
  ├── support / UsageQuotaRedisKeys, UsageQuotaProperties
  └── controller / UsageQuotaManageController
```

Apollo：`UsageQuotaProperties`（`@ConfigurationProperties(prefix = "chatbot.usage-quota")`）。

---

## 9. 分期实施

| 阶段 | 内容 | 验收 |
|------|------|------|
| **P0** | 双表加字段 + 写入 + 存量可选回填；statistic 增加组织筛选 | 新对话明细带企业/集团；统计可筛 |
| **P1** | 开通主档 + 默认配额 + 开通列表/管理 API + 管理端两页；L0 默认关 | 可开通/关停/改配额；开关关时行为与现网一致 |
| **P2** | Redis Checker + 预检挂载 + Token/Request 计数；企业统计面板 | 开 L0 后超限可阻断；面板 used/limit 正确 |
| **P3** | 校准任务、导出、集团聚合 Tab、告警通知渠道 | 对账误差可控；运营可导出 |

---

## 10. 风险与缓解

| 风险 | 影响 | 缓解 |
|------|------|------|
| `group_id` 命名混淆 | 错误控额 | 明细/控额 `group_id`=业务集团；会话文件夹同名不同义；注释与代码审查着重区分 |
| 双表字段不一致 | 请求与 Token 组织维对不齐 | 同一次请求共用上下文写入；定期抽检 |
| 无企业 ID 的历史通道 | 无法控额 | warn + 空串；推动调用方传齐 |
| Redis 与明细偏差 | 误阻断或超用 | 小时级校准；soft 先行灰度 |
| 默认 L0 打开导致生产误伤 | 大面积拒答 | **默认 false**；按企业灰度开通 |

---

## 11. 测试要点

1. 双表写入：有/无 enterprise、有/无 groupId 的 Webhook 用例。
2. 未开通企业：L0 开仍放行。
3. 仅企业开通：超 REQUEST 日限返回 42901；关 status 后恢复。
4. 企业+集团双开通：企业未超但集团超 → 拒；两边 used 均增加。
5. Token 事后超 hard：当次不截断，下一次预检拒新请求。
6. `policy=NOTIFY_ONLY`：超限不拒，有日志。
7. 管理端：开通唯一键冲突、soft≥hard 校验、面板进度与明细 SUM 一致（允许 Redis 微小延迟）。
8. 回归：现有全局 Token 统计在无新筛选时结果不变。

---

## 12. 开放问题（评审时确认）

1. **超额默认策略**：是否确认「软硬结合 + 默认 REJECT」？若首期只要观测，可将默认 `policy=NOTIFY_ONLY`。
2. **集团选择器**：管理端集团主数据是否已有稳定 API，还是首期 ID+名称手工录入？
3. **请求预占失败回滚**：LLM 失败是否严格 decr（推荐是）。
4. **平台级数字人 + 空企业**：是否强制要求门户传 `enterpriseId` 才能对话（控额场景）？

---

## 13. 文档与 SQL 产出清单

| 产物 | 路径 |
|------|------|
| 本设计 | `docs/sdd/digital/statistics/2026-07-28-org-usage-quota-design.md` |
| 明细字段 SQL | `docs/sql/sqlupdate/2026/2026-07-29-chat-message-org-attrs.sql`（DEFAULT `'0'`） |
| 默认值订正 SQL | `docs/sql/sqlupdate/2026/2026-07-29-chat-message-org-attrs-default-zero.sql`（已执行旧版 DEFAULT `''` 的库） |
| 开通/配额表 SQL | `docs/sql/sqlupdate/2026/2026-07-28-org-usage-quota-tables.sql` |
| 回填脚本（可选） | `docs/sql/sqlupdate/2026/2026-07-29-chat-message-org-attrs-backfill.sql` |
