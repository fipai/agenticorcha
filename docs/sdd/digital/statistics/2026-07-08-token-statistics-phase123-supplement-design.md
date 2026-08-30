# Token 统计 P1/P2/P3 补充方案设计

## 1. 背景

Phase 1/2 已实现汇总卡、日趋势、模型/通道构成、结构堆叠、TopN 排行。本次补齐 P1～P3 缺口，统一复用 `TokenStatistic_Where_Clause` 筛选口径。

## 2. 范围

| 优先级 | 能力 | 实现方式 |
|--------|------|----------|
| P1 | 通道 cache 对比表 | 复用 `channelSummaryList`（已含 cache 字段），前端表格 |
| P1 | 衍生指标（模型集中度、单用户平均 Token） | 前端由 `totalData` + `modelSummaryList` 计算 |
| P2 | 通道日趋势 | 新 API `token/channelDayList` |
| P2 | 缓存命中率日趋势 | 前端由 `structureDayList` 计算 `hit/(hit+miss)` |
| P2 | 数字人 Token 柱状图 | 复用 `humanRankingList` + 新 `drawBarChart` |
| P3 | 问题 Token 下钻 | `GET token/questionDetail?questionId=` |
| P3 | 筛选结果导出 | `GET token/export` CSV 多段 |
| P3 | 多模型单问分布 | `token/questionModelCountDistribution` + `token/multiModelQuestionList` |

## 3. 新增 API

| 方法 | 路径 | 说明 |
|------|------|------|
| POST | `/api/manage/v1/statistic/token/channelDayList` | 按日 × 通道 SUM(token_num) |
| POST | `/api/manage/v1/statistic/token/questionModelCountDistribution` | 每问 distinct model 数分布（5+ 桶） |
| POST | `/api/manage/v1/statistic/token/multiModelQuestionList` | 多模型问题 TopN（默认 10） |
| GET | `/api/manage/v1/statistic/token/questionDetail` | 单问各模型 token 行 |
| GET | `/api/manage/v1/statistic/token/export` | CSV：汇总/日结构/模型/通道/多模型分布 |

### 3.1 channelDayList

响应 `StatisticDayDetailVo` 扩展字段 `channelSource`：`date` + `channelSource` + `tokenCount`。

### 3.2 questionModelCountDistribution

响应 `QuestionModelCountVo`：`modelCountLabel`（1/2/3/4/5+）、`questionCount`、`sharePercent`。

### 3.3 multiModelQuestionList

响应 `TokenMultiModelQuestionVo`：`questionId`、`modelCount`、`tokenCount`、`userId`、`humanCode`、`createTime`。

### 3.4 questionDetail

响应 `TokenQuestionDetailVo`：单问下各 `model_name` 行及 input/output/cache 明细。

## 4. 管理端布局

1. **汇总区**：衍生指标一行（Top1 模型占比、单用户平均 Token）
2. **模型构成**：已有 cache 列（前序迭代）
3. **多维分析**：
   - 通道饼图 + **通道 cache 表**
   - 结构堆叠 + **通道日趋势** + **缓存命中率日趋势**
   - 数字人 **柱状图** + TopN 表
4. **下钻与分布（P3）**：
   - 问题 ID 查询 + 明细表
   - 多模型分布柱状图 + 多模型问题列表（点击下钻）
   - **导出 CSV** 按钮

## 5. 数据局限

- cache 明细依赖 ZXH2 `token_usage` 入库；历史行为 0。
- 多模型分布按 `question_id` + `model_name` 去重，与业务「一问多模型」口径一致。
- 导出为 CSV（UTF-8 BOM），便于 Excel 打开。

## 6. 测试

- `TokenUsageStatisticSupportTest`：模型数分桶、sharePercent
- 手工：管理端筛选后各图表与导出 CSV 口径一致
