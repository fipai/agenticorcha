# Token 消耗统计升级设计方案

## 1. 背景与目标

上游 LLM 通道（ZXH2、FastChannel 等）在流式结束前推送 `token_usage` 事件，携带单次请求（`request`）的 input/output/cache 明细。现系统仅记录 `chat_message_token.token_num` 总量，且 FastChannel 未入库、ZXH2 回调路径未入库。

**目标：**

- 解析并持久化 `request` 层 token 明细（**`session` 不入库**）
- 兼容旧 `END.token_total` / `HashMap<String,Long>` 格式
- 管理端统计展示 input/output/cache 维度

## 2. 上游协议

### 2.1 ZXH2（END 前）

```json
{
  "event": "token_usage",
  "payload": "{\"thread_id\":\"demo:bob:...\",\"model\":\"deepseek-v4-flash\",\"request\":{\"input_tokens\":7372,\"output_tokens\":38,\"total_tokens\":7410,\"cache_hit_tokens\":7296,\"cache_miss_tokens\":76,\"cache_write_tokens\":0},\"session\":{...}}"
}
```

| 字段 | 说明 |
|------|------|
| `payload` | JSON 字符串，需二次解析 |
| `model` | 模型名（ZXH2） |
| `request` | **唯一入库口径** |
| `session` | **忽略，不入库** |
| `thread_id` | 上游会话标识，入库 `thread_id` 列 |

流式对象亦可能使用 `type=token_usage`（与 `event` 等价）。

### 2.2 FastChannel（流末尾）

```json
{
  "event": "token_usage",
  "payload": "{\"model_name\":\"qwen3.7-max\",\"request\":{\"input_tokens\":1027,\"output_tokens\":13,\"total_tokens\":1040},\"thread_id\":\"...\"}"
}
```

| 差异 | 说明 |
|------|------|
| 模型名 | `model_name`（Fast）vs `model`（ZXH2），Parser 统一 |
| `session` | 无 |
| `cache_*` | 可缺失，默认 0 |

### 2.4 OpenClaw（流结束 usage / 可选 token_usage）

OpenClaw Gateway OpenResponses SSE 在 `response.completed` 等分片携带 **扁平 usage**（非 `request` 包装）：

```json
{
  "type": "response.completed",
  "response": {
    "usage": {
      "input_tokens": 81633,
      "output_tokens": 2077,
      "total_tokens": 23756
    }
  }
}
```

或直接：

```json
{ "usage": { "input_tokens": 81633, "output_tokens": 2077, "total_tokens": 23756 } }
```

| 字段 | 说明 |
|------|------|
| `usage.*` | 顶层或 `response.usage`，**入库口径** |
| `model_name` | **`openclaw-{boId}`**（与历史 Kimi 入库键规则一致） |
| `thread_id` | 取 `webhookVo.conversationId` |
| `cache_*` | 通常无，默认 0 |
| `session` | 无 |

**与旧实现差异：**

| 旧 | 新 |
|----|-----|
| `tokenTotal["openclaw-" + boId]` 仅总量 | 保留 **`model_name = openclaw-{boId}`**，并写入 input/output/total 明细 |
| 仅 `total_tokens` 入库 | `input/output/total` 明细 + `extraParams.usage` 保留 |

可选：若上游对齐 ZXH2，推送 `event=token_usage` + `payload`，走统一 `TokenUsageParser.parsePayload`。

### 2.5 旧格式（兼容）

ZXH2 `END` 事件携带 `token_total: {"model-name": 1234}`（仅总量）。

**优先级：** `token_usage` > `token_total`；同一 `question_id + model_name` 已有明细行时，旧格式不再覆盖。

## 3. 数据库变更

文件：`docs/sql/sqlupdate/2026/2026-06-22-chat-message-token-usage-detail.sql`

```sql
ALTER TABLE chat_message_token
  ADD COLUMN input_token_num       BIGINT NOT NULL DEFAULT 0 COMMENT '输入 token 数' AFTER token_num,
  ADD COLUMN output_token_num      BIGINT NOT NULL DEFAULT 0 COMMENT '输出 token 数' AFTER input_token_num,
  ADD COLUMN cache_hit_token_num   BIGINT NOT NULL DEFAULT 0 COMMENT '缓存命中 token 数' AFTER output_token_num,
  ADD COLUMN cache_miss_token_num  BIGINT NOT NULL DEFAULT 0 COMMENT '缓存未命中 token 数' AFTER cache_hit_token_num,
  ADD COLUMN cache_write_token_num BIGINT NOT NULL DEFAULT 0 COMMENT '缓存写入 token 数' AFTER cache_miss_token_num,
  ADD COLUMN thread_id             VARCHAR(128) NOT NULL DEFAULT '' COMMENT '上游 thread_id' AFTER cache_write_token_num,
  ADD COLUMN channel_source        VARCHAR(32) NOT NULL DEFAULT '' COMMENT '通道: zxh2/fast/openclaw' AFTER thread_id;

ALTER TABLE chat_message_token
  ADD UNIQUE KEY uk_question_model (question_id, model_name);
```

说明：

- `token_num` 保留，值 = `request.total_tokens`，兼容现有 `SUM(token_num)` 统计
- 不增加 `usage_scope`（仅 request 入库）
- 唯一键保证幂等 upsert

## 4. 后端架构

```
token_usage SSE/回调
  → TokenUsageParser.parsePayload(payload, fallbackModel, channelSource)
  → TokenUsageRecorder.recordRequestUsage(webhookVo, detail)
       → upsert chat_message_token
       → 回写 chat_message_history.token_num = SUM(明细)

END / finishReply
  → 若已记录 token_usage：tokens=null
  → 否则 legacy token_total → TokenUsageRecorder.saveLegacyIfAbsent
  → ChatMessageServiceImpl.asyncUpdateReplyToChatMessageHistory（不再把 token_num 置 0）
```

### 4.1 核心类

| 类 | 职责 |
|----|------|
| `TokenUsageDetail` | 内存 DTO |
| `TokenUsageParser` | 解析 payload / legacy Map |
| `TokenUsageRecorder` | upsert 明细 + 汇总 history |
| `CallbackType.TOKEN_USAGE` | 枚举扩展 |

### 4.2 接入点

| 通道 | 类 | 时机 |
|------|-----|------|
| ZXH2 SSE | `ZXH2ServiceImpl` | `token_usage` 事件；END 前 |
| ZXH2 gRPC | `CumStreamObserver` | 同上 |
| FastChannel | `FastChannelServiceImpl` | 流中 `event=token_usage`，finish 前 |
| OpenClaw | `OpenClawServiceImpl` | 流末 `usage` / 可选 `token_usage` |
| 通用入库 | `ChatMessageServiceImpl` | 委托 Recorder；修复 tokens=null 覆盖为 0 |

## 5. 统计 API 与筛选汇总

### 5.1 筛选参数（`StatisticParam`）

| 字段 | 说明 |
|------|------|
| `startDay` / `endDay` | 问题/Token 创建时间范围（`create_time >= startDay` 且 `<= endDay`） |
| `systemId` | 归属系统 |
| `humanCode` | 数字人编码；前端占位 `0` 经 `StatisticParamSupport.normalize` 视为未选 |
| `userId` | 用户 ID |
| `modelName` | 仅 Token 明细查询可选 |

**口径一致性：** 顶部汇总卡、问答折线图、Token 折线图三处接口共用同一套 `StatisticParam`（前端 `buildStatParams()` / 后端 `normalize()`）。

### 5.2 双表数据源

| 指标 | 主表 | 说明 |
|------|------|------|
| 问答数、用户数、会话数、活跃数字人数 | `chat_message_history` | `status=1`；按 WHERE 聚合 |
| Token 总量、input/output、cache 命中/未命中 | `chat_message_token` | `status=1`；明细级 SUM，**不再**用 history 的 `SUM(token_num)` 作为 Token 卡主值 |

`getTotalData` 合并两表结果：`historyTotal` 提供问答/用户/会话/数字人；`tokenTotal` 覆盖 Token 相关字段。

### 5.3 响应字段（`StatisticTotalVo`）

| 字段 | 含义 |
|------|------|
| `questionTotalCount` | 问题条数 `COUNT(*)` |
| `userTotalCount` | 去重用户数 `COUNT(DISTINCT user_id)` |
| `conversationTotalCount` | 去重会话数 `COUNT(DISTINCT conversation_id)` |
| `humanTotalCount` | 去重数字人数 `COUNT(DISTINCT human_code)` |
| `tokenTotalCount` | `SUM(token_num)`（明细表） |
| `inputTokenTotalCount` / `outputTokenTotalCount` | 入/出 Token |
| `cacheHitTokenTotalCount` / `cacheMissTokenTotalCount` | 缓存命中/未命中 Token |

`StatisticDayDetailVo` 日明细增加：`inputTokenCount`、`outputTokenCount`、`cacheHitTokenCount`（按模型分组）。

### 5.4 接口

| 接口 | 变更 |
|------|------|
| `POST /api/manage/v1/statistic/totalData` | **支持全量 StatisticParam 筛选**；返回会话数、数字人数、cache 汇总 |
| `POST /api/manage/v1/statistic/token/dayDetailList` | 每模型 input/output/cache；WHERE 与 totalData Token 部分一致 |
| `POST /api/manage/v1/statistic/question/dayDetailList` | 保持问答维度；WHERE 与 totalData 问答部分一致 |

## 6. 管理端（nxin-manage-back-ui）

`src/views/digital/statistics/index.vue`：

### 6.1 顶部汇总卡（与筛选联动）

- **查询 / 重置** 时同步调用 `getTotalData(buildStatParams())`，与下方图表同一条件。
- 无筛选时文案为「全量合计」；有系统/数字人/日期/用户任一条件时为「筛选合计」，并展示一行筛选摘要。
- 五张卡片：问答数、用户数、**会话数**、**活跃数字人数**、消耗 Token（副标题：入/出 Token；有 cache 数据时展示命中率）。

### 6.2 图表

- **问答折线图**：按日会话/数字人/问题/用户；数据来自 `question/dayDetailList`，受筛选控制。
- **Token 折线图**：按日 × 模型，每模型总计/输入/输出；数据来自 `token/dayDetailList`，**受同一套筛选控制**。
- **模型 Token 构成**：`token/modelSummaryList` → 表格 + 饼图。
- **通道占比饼图**：`token/channelSummaryList`。
- **Token 结构日趋势**：`token/structureDayList` → 输入/输出/cache 堆叠面积图。
- **数字人 / 用户 TopN 表格**：`token/humanRankingList`、`token/userRankingList`（`rankLimit` 默认 10）。

### 6.3 Phase 2 接口（已实现）

| 接口 | 说明 |
|------|------|
| `POST /api/manage/v1/statistic/token/modelSummaryList` | 按模型汇总 + sharePercent |
| `POST /api/manage/v1/statistic/token/channelSummaryList` | 按 channel_source 汇总 |
| `POST /api/manage/v1/statistic/token/humanRankingList` | 数字人 TopN |
| `POST /api/manage/v1/statistic/token/userRankingList` | 用户 TopN |
| `POST /api/manage/v1/statistic/token/structureDayList` | 按日 input/output/cache |

### 6.4 前端参数约定

- `humanCode === '0'` 或空：请求前删除，不参与过滤。
- 未选开始日期：默认近 **7** 天（`startDay = today - 6`）。

### 6.5 已知问题与修复（Token 曲线不随筛选更新）

| 现象 | 根因 | 修复 |
|------|------|------|
| 缩小筛选范围后，Token 图仍显示已过滤掉的模型曲线 | ECharts `setOption` **默认 merge**，series 变少时旧 series 不会删除 | `myEcharts.drawCharts` 使用 `notMerge: true` + `replaceMerge: ['series']`，每次 dispose 后重建实例 |
| 仅有 Token、无问答的日期不出现在 Token 图 | Token 图 X 轴曾**绑定问答图日期**（`getTokenDayDetail(x)`） | Token 图 X 轴改为 **token 接口返回日期的并集**，与问答图解耦 |
| 快速连点「查询」时曲线闪回旧数据 | 异步响应乱序 | Token 请求增加 `tokenRequestSeq`，丢弃过期响应 |
| 后端附加 `modelName=总计` 日汇总行 | 服务层按日插入「总计」便于人工核对 | 前端图表/构成表**排除** `总计`，避免与分模型曲线重复 |

**结论：** 后端 `token/dayDetailList` 与 `totalData` 的 Token 部分共用 `TokenStatistic_Where_Clause`，**筛选本身是生效的**；此前「不更新」主要是前端 ECharts merge 与 X 轴耦合导致的表现问题。

## 7. Token 消耗分析体系

### 7.1 分析维度总览

除顶部五卡 + 问答/Token 两张日趋势外，建议按下列维度扩展（Phase 分步）：

| 维度 | 分析问题 | 指标 / 图表 | 数据来源 | Phase |
|------|----------|-------------|----------|-------|
| **时间** | 成本何时升高？ | 日 Token 总量、入/出、cache 命中趋势 | `token/dayDetailList` 按日 SUM | 1 ✓ |
| **模型** | 哪个模型最贵？结构如何？ | 模型排行、占比饼图、出/入比 | 日明细聚合 / `modelSummaryList` | 1.5 ✓ 表 / 2 饼图 |
| **通道** | ZXH2 / Fast / OpenClaw 各占多少？ | 通道占比、通道日趋势 | `channel_source` 分组 | 2 |
| **数字人** | 哪个数字人消耗最高？ | human_code TopN 柱状 | `chat_message_token` GROUP BY human_code | 2 |
| **用户** | 是否有异常大户？ | user_id TopN、人均 Token | GROUP BY user_id | 2 |
| **会话/问题** | 单次对话有多「重」？ | 单问均值、单会话均值、P95 | history JOIN token / 分位数 SQL | 2 |
| **结构** | 成本在输入还是输出？ | 入/出堆叠面积、output/input 比趋势线 | 日 SUM input/output | 1 ✓ 线 / 2 堆叠 |
| **缓存效率** | Prompt cache 是否有效？ | 命中率日趋势、miss 成本 | cache_hit/miss 日 SUM | 2（依赖明细入库） |
| **多模型单问** | 一问是否调多个模型？ | 每问 model 数分布 | question_id GROUP BY | 3 drill-down |

### 7.2 衍生指标（建议在汇总卡或表格副标题展示）

| 指标 | 公式 | 用途 |
|------|------|------|
| 单问平均 Token | `tokenTotal / questionTotal` | 成本效率；筛选数字人后可对比 |
| 单会话平均 Token | `tokenTotal / conversationTotal` | 多轮对话成本 |
| 单用户平均 Token | `tokenTotal / userTotal` | 识别高消耗用户群 |
| 输出/输入比 | `output / input` | 生成长度 vs 上下文长度 |
| 缓存命中率 | `cache_hit / (cache_hit + cache_miss)` | ZXH2 等带 cache 字段的通道 |
| 模型集中度 | Top1 模型 Token / 总 Token | 是否过度依赖单一模型 |

### 7.3 核心指标定义（汇总卡）

| 指标 | 公式/口径 | 分析用途 |
|------|-----------|----------|
| 问答数 | 有效 history 行数 | 业务量、峰值日对比 |
| 用户数 | distinct user_id | 覆盖范围；问答数/用户数 ≈ 人均提问次数 |
| 会话数 | distinct conversation_id | 多轮对话规模；问答数/会话数 ≈ 会话深度 |
| 活跃数字人数 | distinct human_code | 数字人使用广度 |
| Token 总量 | SUM(total_tokens) | 成本主指标 |
| 输入 Token | SUM(input_tokens) | 上下文/提示成本 |
| 输出 Token | SUM(output_tokens) | 生成成本；output/input 比反映「冗长度」 |
| 缓存命中率 | `cache_hit / (cache_hit + cache_miss)` | 仅当 cache 字段有值时展示；反映 prompt cache 效益 |

### 7.4 筛选场景示例

| 场景 | 筛选 | 解读 |
|------|------|------|
| 单数字人成本 | humanCode + 日期 | 汇总卡 Token + 按模型折线看模型结构 |
| 单用户行为 | userId + 日期 | 会话数 vs 问答数判断多轮程度 |
| 系统对比 | systemId | 跨系统业务量（需分次查询或后续扩展对比视图） |
| 全平台概览 | 仅默认 startDay | 全量合计五卡 + 日趋势 |

### 7.5 数据质量与局限

- **历史数据**：升级前无 input/output/cache 明细，新字段为 0；Token 总量仍可从 `token_num` 汇总。
- **双表 slight 差异**：极少数仅 history 无 token 行的问题，问答数含、Token 不含；以 token 表为准做成本分析。
- **OpenClaw model_name**：固定 `openclaw-{boId}`，折线按 BO 维度而非底层 LLM 模型名。
- **endDay 边界**：与现有 dayDetail 一致，为 `create_time <= endDay`（含当日 0 点时刻）；若需「含 endDay 全天」需统一改为 `< endDay+1`（三处 SQL 同步改）。

### 7.6 Phase 2 建议 API（管理端新图表/表格）

| 接口 | 聚合 | 响应要点 |
|------|------|----------|
| `POST .../statistic/token/modelSummaryList` | `GROUP BY model_name` | token/input/output/share、可选 cache |
| `POST .../statistic/token/channelSummaryList` | `GROUP BY channel_source` | 通道占比 |
| `POST .../statistic/token/humanRankingList` | `GROUP BY human_code` LIMIT N | 数字人排行 |
| `POST .../statistic/token/userRankingList` | `GROUP BY user_id` LIMIT N | 用户排行（需权限脱敏） |
| `POST .../statistic/token/structureDayList` | 按日 SUM input/output/cache | 堆叠面积图，不按模型拆 |

均复用 `TokenStatistic_Where_Clause`，保证与汇总卡、日趋势**同一筛选口径**。

### 7.7 Phase 3 drill-down

- 问题详情：`question_id` → 该问下各 `model_name` 的 token 行（已有 `selectDetailByQuestionIdList` 可复用）。
- 导出：当前筛选结果 CSV（汇总 + 日明细 + 模型构成）。

## 8. 测试

| 用例 | 说明 |
|------|------|
| `TokenUsageParserTest` | ZXH2/Fast payload、model 别名、session 忽略、cache 默认 0 |
| `TokenUsageRecorderTest` | upsert 幂等、legacy 不覆盖明细 |
| `StatisticParamSupportTest` | humanCode=0 归一化、hasFilter |
| `OpenClawServiceImplStreamTest` | mock SSE usage 入库 |
| `./gradlew :core:test --tests StatisticParamSupportTest` | 筛选参数单测 |

## 9. 风险

| 风险 | 缓解 |
|------|------|
| token_usage 与 token_total 双写 | 唯一键 + 明细优先 |
| tokens=null 导致 history.token_num=0 | 改为 SUM 已有明细 |
| 历史数据无明细 | 新字段默认 0，报表可标注 |

## 10. 实施清单

- [x] 设计文档
- [x] SQL + Entity + MyBatis
- [x] Parser + Recorder + 单元测试
- [x] ZXH2 SSE / FastChannel 接入 token_usage（session 不入库）
- [x] OpenClaw `usage` 明细入库（**model_name=openclaw-{boId}**）
- [x] 统计 API 扩展 + 筛选汇总（totalData 与图表同参）
- [x] 管理端汇总卡联动筛选 + 会话/数字人/cache 命中率
- [x] Token 图筛选刷新修复（ECharts notMerge + 独立 X 轴）+ 模型构成表
- [x] Phase 2：通道/数字人/用户排行、结构日趋势 API + 图表
- [ ] 生产库执行 `2026-06-22-chat-message-token-usage-detail.sql`
- [ ] Phase 3：问题 drill-down、筛选结果导出
- [ ] gRPC 路径待 proto 增加 payload 字段后对齐
