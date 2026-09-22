# 问答请求耗时分析与落库设计方案

**日期**：2026-07-03  
**状态**：Phase 1 全栈已落地（2026-07-03）；菜单在管理端配置，组件路径 `digital/reply-timing/index`  
**范围**：Chat / ZNT / Bypass / 异步 / 定时任务等经 LLM 通道的问答链路  
**关联**：[Token 消耗统计](./2026-06-22-token-usage-statistics-design.md)、[Webhook 通道路由标记](../会话管理/2026-06-26-webhook-resolved-channel-and-context-handoff-design.md)、现有 `[channel-reply-timing]` 日志（`ChannelReplyTimingSupport`）

---

## 1. 背景与目标

### 1.1 历史局限（Phase 1 前）

Phase 1 实施前，系统已通过 `ChannelReplyTimingSupport` 在 **SSE 出站** 时统计首包 / 末包耗时，但存在以下局限（**Phase 1 已解决加粗项**）：

- **数据仅存内存 + 日志** → ✅ Phase 1 sidecar 表 `chat_message_reply_timing` + 管理端 API
- 起点偏晚，不含 questionId 确定至 Channel 的平台内分段 → ✅ `ReplyTimingIngressSupport` + `pre_channel_ms`
- 智农通旧入口、部分同步 HTTP 通道覆盖不全 → ⏳ **Phase 2 待做**
- 无 userId/humanCode 等业务维度 → ✅ 落库字段 + 管理端多维分析
- 无 FINISH 的请求可能泄漏内存上下文 → ✅ `ReplyTimingTimeoutJob` + bypass 孤儿清理 SQL

Phase 1 后，FINISH / ASYNC_FINISH 时仍输出结构化日志（与 DB 双写）：

```
[channel-reply-timing] channel=... channelSource=... channelImpl=... sseChannel=...
  questionId=... conversationId=... firstEvent=... endEvent=...
  requestStartMs=... firstResponseMs=... finishMs=...
  firstWaitMs=... lastWaitMs=... totalMs=...
```

### 1.2 目标

| 编号 | 目标 |
|------|------|
| G1 | 单次问答耗时 **sidecar 落库**，与 `chat_message_history` 通过 `question_id` 关联 |
| G2 | **起点在 questionId 确定后**，并单独记录 **questionId 确定 → Channel** 的平台内耗时 |
| G3 | **保留** `[channel-reply-timing]` 日志（扩展字段，与 DB 双写） |
| G4 | 管理端支持 **通道、数字人、用户、系统、入口、事件类型** 等维度的汇总、趋势、慢请求明细 |
| G5 | 与 `channel_source` / `resolvedBotId` / Token 统计口径一致 |

### 1.3 已确认决策

| # | 决策 | 说明 |
|---|------|------|
| D1 | **新表 sidecar + 落库** | 不修改 `chat_message_history`（含不新增 `total_ms` 等冗余列） |
| D2 | **起点 = questionId 确定后** | Controller 至 UUID 赋值窗口极短**不计入**；`pre_channel_ms` = questionId 确定 → Channel 调用 |
| D3 | **日志保留** | DB 负责分析，日志负责实时排查与分布式追踪 |
| D4 | **分析维度对等** | 通道、数字人、用户、系统、入口、事件类型均为一等公民，API / 前端均需支持 |
| D5 | **history 不冗余耗时** | `chat_message_history` 不新增 `total_ms` 等列；展示与分析一律 JOIN sidecar 或走专用 API |
| D6 | **Phase 1 仅 SSE 主路径** | Phase 1 覆盖 Chat/Bypass/调度等 **SSE FINISH** 链路；智农通 **同步 HTTP**（AnswerChannel 等）放 Phase 2 |
| D7 | **失败请求落库** | `Channel=null` 或 Channel 调用前失败时落库 `timing_status=4`，纳入失败率统计 |
| D8 | **权限码** | `human:reply-timing:list`（查询/分析）、`human:reply-timing:export`（导出） |

---

## 2. 耗时模型

### 2.1 时间线

```
requestIngressMs             channelStartMs        firstResponseMs         finishMs
 (questionId 确定后)                |                      |                    |
      |                          |                      |                    |
      |<----- preChannelMs ----->|<---- firstWaitMs --->|<--- lastWaitMs --->|
      |<--------------------------- totalMs (E2E) ---------------------------->|
```

| 字段 | 公式 | 含义 |
|------|------|------|
| `controller_entry_ms` | questionId 确定后打点 | **请求起点**（列名保留；值为 `questionId` 可用后的时刻，非 HTTP Controller 进入时刻） |
| `channel_start_ms` | Channel 调用前打点 | `webhook()` / `webhookChatChannel()` 即将执行 |
| `pre_channel_ms` | `channel_start_ms - controller_entry_ms` | 路由、校验、敏感词、异步建会话/问题、模板判断等平台内耗时 |
| `first_response_ms` | 首条有效 SSE 出站 | 排除 `finish` / `async_finish` / `token_usage` |
| `finish_ms` | `finish` / `async_finish` 出站 | 流式结束 |
| `first_wait_ms` | `first_response_ms - channel_start_ms` | **通道首包延迟**（模型 / 上游 TTFT，与旧指标语义一致） |
| `last_wait_ms` | `finish_ms - first_response_ms` | 首包后流式生成时长 |
| `first_wait_total_ms` | `first_response_ms - controller_entry_ms` | **用户感知首包**（含平台内耗时） |
| `total_ms` | `finish_ms - controller_entry_ms` | **端到端总耗时**（SLA 口径） |

> **口径说明**（决策 D2）：`questionId=-1` 时须先在 Service 内生成 UUID 再打点；Controller 内登录解析、`questionId` 赋值前耗时通常 **&lt; 1ms 级**，**刻意不计入**。`first_wait_ms` 仍从 Channel 起算，用于区分平台慢 vs 模型慢。

### 2.2 维度字段（分析一等公民）

| 维度 | 落库列 | 来源 |
|------|--------|------|
| **通道-配置名** | `channel_name` | `webhookVo.resolvedChannelName` / `botChannel.name` |
| **通道-统计源** | `channel_source` | `ResolvedChannelSupport`（与 `chat_message_token` 一致） |
| **通道-实现类** | `channel_impl` | `Zxh2Channel` 等 SimpleName |
| **通道-botId** | `resolved_bot_id` | `webhookVo.resolvedBotId` |
| **数字人** | `human_code` | `webhookVo.code` / history |
| **用户** | `user_id` | `webhookVo.boId` |
| **系统** | `system_id` | `webhookVo.systemId` |
| **入口** | `entry_point` | 见 §2.3 |
| **SSE 通道** | `sse_channel` | `CHAT_BOT` / `BYPASS` / `ASYNC` |
| **首条事件类型** | `first_event` | `CallbackType.code` |
| **结束事件类型** | `end_event` | `finish` / `async_finish` |
| **历史通道类型** | `role_type` | 与 history 一致，便于旧报表兼容 |

### 2.3 入口枚举 `entry_point`

| 值 | 触发位置 | 说明 |
|----|----------|------|
| `chat_bot` | `ConversationChatChannelController` | `/api/con/chat/v1/`、`/api/ex/chat/v1/` 同步 webhook |
| `chat_bot_async` | 同上 `async==1` | 先建异步 SSE，Channel 延后触发 |
| `znt` | `ConversationController` | `/api/con/v1/webhooks/rest/webhook` |
| `bypass` | `ConversationBypassController` | `/api/con/bypass/v1/` |
| `schedule` | `AgentTaskHandler` | 定时任务 Agent 触发 |
| `unknown` | 兜底 | 未显式打点的内部调用 |

与现有 `MessageChannel`（`znt` / `chat_bot`）**并存**：`entry_point` 描述 **HTTP/调度入口**；`message_channel`（WebhookVo）描述 **消息投递通道**，分析页两者均可筛。

### 2.4 状态 `timing_status`

| 值 | 含义 |
|----|------|
| 0 | 进行中（可选，一般仅内存态） |
| 1 | 正常结束（收到 FINISH / ASYNC_FINISH） |
| 2 | 无首包结束（仅有 FINISH，无有效首 host） |
| 3 | 超时（超过阈值未 FINISH，定时任务兜底落库） |
| 4 | 异常（Channel 未调用即失败等） |

---

## 3. 数据库设计

文件：`docs/sql/sqlupdate/2026/2026-07-03-chat-message-reply-timing.sql`

```sql
-- [2026-07-03] 问答请求耗时 sidecar 表

CREATE TABLE chat_message_reply_timing (
  id                    BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  question_id           VARCHAR(100)    NOT NULL DEFAULT '' COMMENT '问题 id，关联 chat_message_history',
  conversation_id       VARCHAR(100)    NOT NULL DEFAULT '' COMMENT '会话 id',
  user_id               BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '用户 ID',
  human_code            VARCHAR(25)     NOT NULL DEFAULT '' COMMENT '数字人识别码',
  system_id             INT             NOT NULL DEFAULT 1 COMMENT '系统 id',
  role_type             INT             NOT NULL DEFAULT 1 COMMENT '通道类型，与 history 一致',
  entry_point           VARCHAR(32)     NOT NULL DEFAULT '' COMMENT '入口: chat_bot/chat_bot_async/znt/bypass/schedule',
  message_channel       VARCHAR(32)     NOT NULL DEFAULT '' COMMENT '消息通道: znt/chat_bot',
  channel_name          VARCHAR(64)     NOT NULL DEFAULT '' COMMENT '通道配置名',
  channel_source        VARCHAR(32)     NOT NULL DEFAULT '' COMMENT '统计源: zxh2/fast/openclaw/legacy 等',
  channel_impl          VARCHAR(64)     NOT NULL DEFAULT '' COMMENT 'Channel 实现类名',
  resolved_bot_id       BIGINT          NOT NULL DEFAULT 0 COMMENT '实际 bot_channel.bot_id',
  sse_channel           VARCHAR(32)     NOT NULL DEFAULT '' COMMENT 'SSE 枚举: CHAT_BOT/BYPASS/ASYNC',
  first_event           VARCHAR(50)     NOT NULL DEFAULT '' COMMENT '首条有效 SSE 事件类型',
  end_event             VARCHAR(50)     NOT NULL DEFAULT '' COMMENT '结束事件类型',
  controller_entry_ms   BIGINT          NOT NULL DEFAULT 0 COMMENT 'questionId 确定后请求起点毫秒时间戳',
  channel_start_ms      BIGINT          NOT NULL DEFAULT 0 COMMENT 'Channel 调用毫秒时间戳',
  first_response_ms     BIGINT          NOT NULL DEFAULT 0 COMMENT '首条 SSE 毫秒时间戳',
  finish_ms             BIGINT          NOT NULL DEFAULT 0 COMMENT '结束 SSE 毫秒时间戳',
  pre_channel_ms        INT UNSIGNED    NOT NULL DEFAULT 0 COMMENT 'questionId 确定至 Channel 毫秒',
  first_wait_ms         INT UNSIGNED    NOT NULL DEFAULT 0 COMMENT 'Channel 至首包毫秒',
  last_wait_ms          INT UNSIGNED    NOT NULL DEFAULT 0 COMMENT '首包至结束毫秒',
  first_wait_total_ms   INT UNSIGNED    NOT NULL DEFAULT 0 COMMENT 'questionId 确定至首包毫秒',
  total_ms              INT UNSIGNED    NOT NULL DEFAULT 0 COMMENT 'questionId 确定至结束毫秒',
  timing_status         TINYINT         NOT NULL DEFAULT 1 COMMENT '0进行中 1成功 2无首包 3超时 4异常',
  status                TINYINT(1)      NOT NULL DEFAULT 1 COMMENT '0删除 1正常',
  create_time           DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  update_time           DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (id),
  UNIQUE KEY uk_question_id (question_id),
  KEY idx_create_time (create_time),
  KEY idx_human_create (human_code, create_time),
  KEY idx_user_create (user_id, create_time),
  KEY idx_system_create (system_id, create_time),
  KEY idx_entry_create (entry_point, create_time),
  KEY idx_channel_source_create (channel_source, create_time),
  KEY idx_first_event_create (first_event, create_time),
  KEY idx_total_ms_create (total_ms, create_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='问答请求耗时 sidecar';
```

**不在 `chat_message_history` 冗余耗时字段**（已确认）：列表与分析均通过 `question_id` JOIN `chat_message_reply_timing` 或管理端 API 聚合，避免主表膨胀与双写一致性成本。

---

## 4. 后端架构

### 4.1 组件

```
HTTP/Schedule 入口
  → Controller：仅写 webhookVo.timingEntryPoint（入口枚举），**不在此打 requestIngressMs**
  → Service：questionId 确定（`-1` → UUID）后 → ReplyTimingIngressSupport.markRequestIngress(webhookVo)
  → ... 路由、敏感词、入库 ...
  → ReplyTimingIngressSupport.markChannelStart(webhookVo, botChannel, channelImpl)
  → Channel 上游调用 ...
  → SsePushService.push → ChannelReplyTimingSupport.onOutboundEvent
  → FINISH → ReplyTimingRecorder.recordFinish(ctx)
       → upsert chat_message_reply_timing
       → log.info("[channel-reply-timing] ...")
```

| 类 | 职责 |
|----|------|
| `ReplyTimingIngressSupport` | **`questionId` 确定后** `markRequestIngress`；Channel 调用前 `markChannelStart`；维护 `entryPoint` |
| `ChannelReplyTimingSupport` | 内存上下文、SSE 首包/结束检测、日志（**改造**） |
| `ReplyTimingRecorder` | 终态 upsert sidecar；history 缺失时仍用 WebhookVo 写入 |
| `ReplyTimingTimeoutJob` | 扫描超时上下文 / 孤儿请求，status=3 落库 |
| `ReplyTimingStatisticService` | 管理端聚合查询 |
| `ReplyTimingManageController` | `/api/manage/v1/reply-timing/*` |

### 4.2 WebhookVo 扩展

```java
/** 非持久化：questionId 确定后的请求起点毫秒时间戳（写入 TimingContext，映射 controller_entry_ms） */
private Long requestIngressMs;
/** 非持久化：入口枚举 chat_bot / znt / ...，由 Controller 或调度 Handler 写入 */
private String timingEntryPoint;
```

**打点顺序（决策 D2）**：

1. Controller / `AgentTaskHandler`：只设置 `timingEntryPoint`（及既有业务字段）。  
2. Service：**`questionId` 非空且非 `-1` 之后**（若原为 `-1` 则紧接 UUID 赋值后）调用 `markRequestIngress` → 以 `questionId` 为 key 注册 `TimingContext`。  
3. 禁止在 Controller 对 `questionId=-1` 预注册上下文；禁止 `registerContext` 延迟绑定方案。

写入 `params` JSON **可选**；优先内存字段传递。

### 4.3 入口接入清单

| 入口 | 类 | `timingEntryPoint` | `markRequestIngress` | `markChannelStart` |
|------|-----|-------------------|---------------------|-------------------|
| Chat 同步 | `ConversationChatChannelController` → Service | Controller 写入 | Service：`questionId` 确定后 | 调用 Channel 前 |
| Chat 异步 | 同上 `async==1` | Controller 写入 | 实际触发 Channel 的 Service（questionId 已就绪） | 同上 |
| 智农通 | `ConversationController` → Service | Controller 写入 | `ConversationServiceImpl`：`questionId` 就绪后 | `channel.webhook()` 前 |
| Bypass | `ConversationBypassController` → Service | Controller 写入 | Bypass Service：`questionId` 就绪后 | 调用 Channel 前 |
| 定时任务 | `AgentTaskHandler` | Handler 写入 `schedule` | `execute` 内 WebhookVo 组装且 **questionId 已赋值后** | `webhookChatChannel` 前 |

**参考位置（Chat 主路径）**：与 `ConversationChatChannelServiceImpl` 中 `questionId=-1` → UUID 赋值代码块 **紧邻下一行** 调用 `markRequestIngress`。

**清理**：各 Channel 内重复的 `markChannelRequestStart` **逐步移除**，仅保留 Service 层统一 `markChannelStart`，避免双起点。

### 4.4 日志格式（保留 + 扩展）

```
[channel-reply-timing] entryPoint={} messageChannel={} channel={} channelSource={} channelImpl={} sseChannel={}
  questionId={} conversationId={} userId={} humanCode={} systemId={}
  firstEvent={} endEvent={} timingStatus={}
  controllerEntryMs={} channelStartMs={} firstResponseMs={} finishMs={}
  preChannelMs={} firstWaitMs={} lastWaitMs={} firstWaitTotalMs={} totalMs={}
```

与 DB 字段 **一一对应**，便于 ELK 临时分析与 DB 交叉验证。

### 4.5 与问答历史的关系

| 场景 | 策略 |
|------|------|
| history 已存在 | JOIN 补全维度；以 sidecar 耗时为准 |
| history 尚未入库（竞态） | 用 `TimingContext` + `WebhookVo` 直接写 sidecar |
| 仅有 history 无 timing | 分析页展示「—」；不反写估算值 |
| `chat_stage_list` 日志页 | 列表 API LEFT JOIN `chat_message_reply_timing`（或 BFF 二次查询）；**不回写 history** |

### 4.6 失败 / 短路落库（决策 D7）

在 **已调用** `markRequestIngress` 且 **未进入 Channel** 或 **无 SSE FINISH** 的短路场景，调用 `ReplyTimingRecorder.recordAbort(...)`：

| 场景 | 触发位置 | `timing_status` | 说明 |
|------|----------|-----------------|------|
| 路由失败 `channel == null` | `ConversationChatChannelServiceImpl` 等 | **4** | 记录 `pre_channel_ms`（至失败时刻）；`channel_start_ms=0` |
| 敏感词短路 | 同上（已有 markRequestStart 的路径） | **4** 或走模板 SSE FINISH | 若仍推送 FINISH，按 **1** 正常结束 |
| 同步 HTTP 无 FINISH | AnswerChannel 等 | Phase 2 处理 | 见决策 D6 |

`recordAbort` 与 `recordFinish` 共用 `uk_question_id` upsert；summary 接口中 **成功率** = `timing_status=1` / 有效样本数（含 status=4，不含 status=3 超时除非纳入分母—默认纳入）。

---

## 5. 管理端 API

前缀：`/api/manage/v1/reply-timing/`（参考 `StatisticManageController`）

### 5.1 筛选参数 `ReplyTimingStatisticParam`

继承 / 对齐 `StatisticParam`：

| 字段 | 维度 | 说明 |
|------|------|------|
| `startDay` / `endDay` | 时间 | `create_time` 闭区间 |
| `systemId` | 系统 | |
| `humanCode` | 数字人 | |
| `userId` | 用户 | |
| `entryPoint` | 入口 | 多选可选 |
| `messageChannel` | 消息通道 | znt / chat_bot |
| `channelSource` | 通道统计源 | zxh2 / fast / openclaw … |
| `channelImpl` | 实现类 | |
| `channelName` | 配置名 | 模糊 |
| `sseChannel` | SSE 枚举 | |
| `firstEvent` / `endEvent` | 事件类型 | |
| `roleType` | 历史通道类型 | |
| `minTotalMs` / `minFirstWaitMs` / `minPreChannelMs` | 慢请求阈值 | |
| `timingStatus` | 状态 | |
| `rankLimit` | TopN | 默认 10，最大 100 |

**口径**：顶部 KPI、趋势图、分维度表格 **共用** 同一套 `normalize()` 筛选。

### 5.2 接口列表

| 方法 | 路径 | 说明 |
|------|------|------|
| POST | `/summary` | 总览：请求数、成功率、avg/p50/p95/p99（total / firstWait / preChannel） |
| POST | `/dayTrendList` | 按日趋势（可多条序列） |
| POST | `/entrySummaryList` | **按入口** 汇总 |
| POST | `/channelSummaryList` | **按 channelSource + channelImpl** 汇总 |
| POST | `/humanRankingList` | **数字人** TopN 慢请求 / 高 P95 |
| POST | `/userRankingList` | **用户** TopN |
| POST | `/systemSummaryList` | **按 systemId** 汇总 |
| POST | `/firstEventSummaryList` | **按首条事件类型** 汇总 |
| POST | `/endEventSummaryList` | **按结束事件类型** 汇总 |
| POST | `/slowList` | 慢请求明细分页 |
| GET | `/slowList/export` | 慢请求明细 Excel 导出（最多 1 万条，Phase 1） |
| GET | `/detail` | `questionId` 单条详情 |

### 5.3 响应 VO 示例

**`ReplyTimingSummaryVo`**

| 字段 | 含义 |
|------|------|
| `requestCount` | 样本数 |
| `successRate` | status=1 占比 |
| `avgTotalMs` / `p95TotalMs` / `p99TotalMs` | 总耗时 |
| `avgFirstWaitMs` / `p95FirstWaitMs` | 通道首包 |
| `avgPreChannelMs` / `p95PreChannelMs` | 平台内耗时 |
| `avgFirstWaitTotalMs` | 用户感知首包 |

**`ReplyTimingGroupVo`**（分维度表格）：`groupKey`、`groupLabel`、`requestCount`、上述指标、`sharePercent`（可选）

**`ReplyTimingDetailVo`**：sidecar 全字段 + 跳转 `chat_stage_list.id`（若可解析）

### 5.4 分位数实现

- 数据量可控：`ORDER BY total_ms` + 应用层分位（与 Token 排行一致）  
- 数据量大：Phase 2 引入日聚合表 `chat_message_reply_timing_day`（按维度 + 日期预聚合）

---

## 6. 管理端前端（nxin-manage-back-ui）

### 6.1 新页面

路径建议：`src/views/digital/reply-timing/index.vue`  

**权限（决策 D8）**：

| 权限码 | 用途 |
|--------|------|
| `human:reply-timing:list` | 分析页查询、趋势、分维度汇总、慢请求列表、日志页耗时列只读 |
| `human:reply-timing:export` | 慢请求明细 / 汇总导出 |

后端：`ReplyTimingManageController` 查询接口校验 `list`，导出接口校验 `export`（对齐 `human:log:list` / `human:log:export`）。菜单与按钮在管理端权限模块配置。

布局参考 `statistics/index.vue`：

1. **筛选栏**：日期、系统、数字人、用户、入口、通道源、首条事件、状态、慢阈值  
2. **KPI 卡片**：请求数、成功率、P95 总耗时、P95 首包、P95 平台耗时  
3. **趋势图**：日粒度 `total_ms` / `first_wait_ms` / `pre_channel_ms`  
4. **多维 Tab**：入口 | 通道 | 数字人 | 用户 | 系统 | 首条事件  
5. **慢请求表格**：questionId、数字人、入口、通道、各段耗时、跳转问答日志（表格标题：**耗时明细**）  

API 模块：`src/api/digital/replyTiming.ts`

### 6.2 现有页增强

| 页面 | 增强 |
|------|------|
| `digital/log/index.vue` | 列：`首包(ms)`、`总耗时(ms)`、`入口` |
| `digital/statistics/index.vue` | 可选卡片：「P95 响应耗时」（Phase 2） |

---

## 7. 实施分期

### Phase 1 范围（SSE 主路径，决策 D6）

**纳入**：`ConversationChatChannelController`（含 async 触发链）、`ConversationBypassController`、`AgentTaskHandler`；凡经 `SsePushService.push` 且以 `FINISH` / `ASYNC_FINISH` 结束的链路。

**不纳入**（Phase 2）：智农通 **同步 HTTP** 通道（`AnswerChannel`、`ReportChannel`、`AnalyticChannel`、`DifyChannel`、`RasaChannel` 等无 SSE FINISH 的路径）。

### Phase 1 — 最小闭环（优先）

1. 执行 DDL  
2. `ReplyTimingIngressSupport` + 改造 `ChannelReplyTimingSupport` + `ReplyTimingRecorder`（含 **`recordAbort`**，决策 D7）  
3. 接入 Phase 1 范围内入口（§4.3；Controller 只写 `timingEntryPoint`，`markRequestIngress` 在 Service questionId 确定后）  
4. 扩展 `[channel-reply-timing]` 日志  
5. API：`summary`、`dayTrendList`、`channelSummaryList`、`entrySummaryList`、`slowList`  
6. 前端：独立分析页 MVP + 日志列表两列；权限 **`human:reply-timing:list` / `export`**（决策 D8）  
7. **`channel == null` 等短路**：`recordAbort`，`timing_status=4`

### Phase 2 — 质量与全覆盖

1. `ReplyTimingTimeoutJob`  
2. 补齐 `firstEventSummaryList` / `systemSummaryList` / `userRankingList` 等  
3. 移除 Channel 内重复打点  
4. **智农通同步 HTTP**（决策 D6）：`AnswerChannel` 等在 HTTP 响应返回时 `recordFinish`，或无法计量时 `recordAbort`/`timing_status=4`  
5. 日志历史回填脚本（ELK → DB，可选）  

### Phase 3 — 深度（可选）

1. `chat_stage_detail.callback_timestamp` 阶段瀑布图  
2. 与 `chat_message_token` 联合分析  
3. 日聚合表 + 告警  

---

## 8. 设计复查

### 8.1 与决策一致性

| 决策 | 设计落点 | 结论 |
|------|----------|------|
| D1 sidecar 落库 | `chat_message_reply_timing` + `ReplyTimingRecorder` | ✅ |
| D2 questionId 后起点 | `markRequestIngress` 在 UUID 赋值后；`controller_entry_ms` 语义见 §2.1 | ✅ |
| D3 日志保留 | §4.4 扩展 log，双写 | ✅ |
| D4 多维对等 | §2.2 落库 + §5 API 分接口 / Tab | ✅ |
| D5 history 不冗余 | §3 仅 sidecar；§4.5 / §6.2 JOIN 或 API | ✅ |
| D6 Phase 1 仅 SSE | §7 Phase 1 范围 / Phase 2 §4 | ✅ |
| D7 失败落库 | §4.6 `recordAbort`、`timing_status=4` | ✅ |
| D8 权限码 | §6.1 `list` / `export` | ✅ |

### 8.2 与现有系统一致性

| 项 | 结论 |
|----|------|
| `channel_source` 口径 | 复用 `ResolvedChannelSupport`，与 Token 统计一致 ✅ |
| `question_id` 关联 | 与 `chat_message_history` / `chat_message_token` 同键 ✅ |
| 管理端风格 | 对齐 `StatisticManageController` + `StatisticParam` ✅ |
| `MessageChannel` vs `entry_point` | 语义分离，文档已说明，避免混用 ✅ |

### 8.3 风险与对策（Phase 1 已落地）

| 风险 | 影响 | 对策 | 实现 |
|------|------|------|------|
| **questionId 在 Controller 尚未生成**（`-1`） | 无法用 questionId 作 key | **在 questionId 生成后立即 `markRequestIngress`** | `ConversationChatChannelServiceImpl` UUID 后打点 |
| **Chat 异步路径** Channel 延迟触发 | `pre_channel_ms` 含异步排队 | `entry_point=chat_bot_async` 单独分析 | Controller 写 `CHAT_BOT_ASYNC`；分析 API 支持 `entryPoint` 筛选 |
| **智农通同步 HTTP 无 SSE** | 无 FINISH 事件 | **Phase 2**（D6） | Phase 1 未改 AnswerChannel 等 |
| **history 与 timing 竞态** | 偶发 JOIN 不到 | Recorder 不依赖 history 必存在 | `ReplyTimingRecorderImpl.enrichFromHistoryIfNeeded` 可选补全 |
| **多实例内存 Map** | FINISH 与 ingress 跨 Pod 时 fallback 上下文、维度失真 | **Redis 共享上下文** + ZSet 待完成索引 + FINISH 互斥锁 | `ReplyTimingContextRedisStore`（key=`chatbot:reply_timing:ctx:{questionId}`，pending ZSet，TTL=timeout+10min） |
| **channel-null 未 abort** | ZNT / Schedule 失败样本缺失 | **`recordAbort`** | `ConversationServiceImpl`、`AgentTaskHandler` |
| **首包误判** | `start`/`end`/`async_start` 计为首包 | 扩展 **`IGNORE_FIRST_EVENTS`** | `ChannelReplyTimingSupport` |
| **GRPC M2 回调未 FINISH** | 智农通 ZXH2 流式回调走 `CumStreamObserver` + `MsgSendService`，绕过 `SsePushService` | **`CumStreamObserver` 改走 `SsePushService.push`** | 与 HTTP 流式 `AbstractChannel` 对齐，FINISH 触发 `recordFinish` |
| **Chat 异步无 ingress** | `chat_bot_async` 缺起点 | connect 前 **`markRequestIngress`**（questionId 有效时） | `ConversationChatChannelController` |
| **slowList pageNum** | 返回 SQL offset 非页码 | 响应 **`pageIndex`** | `PageInfo.getPageIndex()` |
| **FINISH 重复** | 重复落库 | `uk_question_id` upsert + `ctx.finished` + finish lock | `ChatMessageReplyTimingDao.upsert` + Redis lock |
| **P95 大表性能** | 查询慢 | 索引 + 日期必选 | 表索引 + `ReplyTimingStatisticParamSupport.ensureDateRange` |
| **日志列表 JOIN timing** | 列表无耗时列 | 按 questionId 批量 sidecar 合并 | `ChatStageListServiceImpl` + `selectByQuestionIdList` |

### 8.4 已关闭评审项

| # | 问题 | 结论 |
|---|------|------|
| Q1 | `chat_message_history` 是否冗余 `total_ms` | **不加**（D5） |
| Q2 | 同步 HTTP 通道 Phase 1 是否纳入 | **Phase 1 仅 SSE；ZNT 同步 HTTP 放 Phase 2**（D6） |
| Q3 | 失败请求（Channel=null）是否落库 | **落库 `timing_status=4`**（D7） |
| Q4 | 权限码命名 | **`human:reply-timing:list` / `human:reply-timing:export`**（D8） |

### 8.5 验收标准

1. Chat 主路径问答结束后，`chat_message_reply_timing` 存在且 `question_id` 可关联 history。  
2. `pre_channel_ms` + `first_wait_ms` + 平台外耗时 ≈ `total_ms`（允许 1ms 舍入误差）。  
3. 管理端可按 **入口 / 通道 / 数字人 / 用户 / 系统 / 首条事件** 分别查看 P95。  
4. `[channel-reply-timing]` 日志仍可在日志平台检索，字段与 DB 对齐。  
5. 30 分钟无 FINISH 的请求被标记 `timing_status=3`，内存上下文释放。  
6. **`channel == null` 短路** 产生 `timing_status=4` 记录，summary 成功率可反映失败样本（D7）。  
7. 无 `human:reply-timing:list` 权限无法访问分析 API；导出需 `export`（D8）。

---

## 9. 附录：类与文件清单（实施参考）

| 类型 | 路径 |
|------|------|
| SQL | `docs/sql/sqlupdate/2026/2026-07-03-chat-message-reply-timing.sql` |
| Domain | `conversation/domain/ChatMessageReplyTiming.java` |
| Dao/XML | `conversation/dao/ChatMessageReplyTimingDao.java`、`sqlmap/conversation/ChatMessageReplyTimingDao.xml` |
| Support | `llm/support/ChannelReplyTimingSupport.java`（改）、`ReplyTimingContextRedisStore.java`（新）、`ReplyTimingIngressSupport.java`（新） |
| Service | `conversation/service/ReplyTimingRecorder.java`（含 `recordFinish` / `recordAbort`）、`digital/service/ReplyTimingStatisticService.java` |
| Controller | `digital/controller/ReplyTimingManageController.java` |
| 入口改造 | `ConversationChatChannelController`、`ConversationController`、`ConversationBypassController`、`AgentTaskHandler`、对应 Service |
| 前端 | `nxin-manage-back-ui/src/views/digital/reply-timing/index.vue`、`src/api/digital/replyTiming.ts` |
| 测试 | `ChannelReplyTimingSupportTest`（扩展）、`ReplyTimingRecorderTest` |

---

**文档版本**：v1.3（多实例 Redis context、abort 补全、首包过滤扩展）  
**下次评审**：Phase 1 完成后根据 SSE 覆盖率与 Phase 2 同步 HTTP 范围做验收复盘。
