# OpenClaw 通道 Tool 调用及结果分析方案（2026-06-24）

## 1. 目标与范围

### 1.1 目标

在 OpenClaw 通道（`POST /v1/responses` 流式）中，**识别、透出、落库并分析**工具调用全过程，使前端/运维/统计与 ZXH2 通道语义对齐：

| 能力 | 说明 |
|------|------|
| **流式透出** | SSE 推送 `tool_call` / `tool_result` 事件，供门户实时展示「正在调用 xxx 技能」 |
| **结果分析** | 结构化记录每次调用的工具名、参数摘要、耗时、成功/失败、结果摘要 |
| **落库追溯** | 写入 `chat_message_history.extra.tools`，支持会话回放与问题排查 |
| **多轮闭环** | Client Tools 模式下支持 `function_call` → 执行业务 HTTP → `function_call_output` 续聊 |

### 1.2 范围

- **在范围内**：`OpenClawServiceImpl` 流解析、`OpenClawChannel` SSE 推送、与 ZXH2 对齐的 `CallbackType`、Apollo 开关、单元测试与联调清单。
- **不在范围内**：改 `chat_message_history` 表结构；前端 UI 组件实现（仅定义 SSE 契约）；OpenClaw Gateway 内部 Agent 工具策略变更。

### 1.3 关联文档

| 文档 | 关系 |
|------|------|
| `2026-04-16-openclaw-通道对接设计方案.md` §4.5 | tools 组装与请求体 |
| `2026-05-07-skills-resources-openclaw-semantic-tools-design.md` | 技能 → tools 映射 |
| `2026-06-23-openclaw-skill-deploy-design.md` | 技能部署到用户 Gateway |
| OpenClaw 官方 [OpenResponses API](https://docs.openclaw.ai/gateway/openresponses-http-api) | SSE 事件与 client tools 语义 |

---

## 2. 现状与缺口

### 2.1 已实现

```text
OpenClawChannel → OpenClawServiceImpl.streamChat()
  → 仅解析 response.output_text.delta / choices.delta / token_usage
  → 推送 GENERATING → END → REPLY → FINISH
  → extra 仅含 usage
```

- `CallbackType` 已定义 `TOOL_CALL` / `TOOL_RESULT`（与 ZXH2 共用）。
- `ChatChannelEvent.tools`（`JSONArray`）字段已存在，ZXH2 在 `END` 时写入 `extra.tools`。
- `buildTools()` 已实现 DB + classpath 技能合并，但 **请求体当前固定 `tools:[]`**（tools 注入被注释）。

### 2.2 缺口

| 缺口 | 影响 |
|------|------|
| 未解析 `response.output_item.*` 中 `function_call` | Client Tools 调用不可见 |
| 未推送 `tool_call` / `tool_result` SSE | 前端无法展示工具过程 |
| 未实现 Client Tools 多轮 `function_call_output` | 技能 HTTP 无法由 chatbot 执行并续聊 |
| Gateway 内置工具执行过程无结构化透出 | 仅能看到最终文本，无法分析「调了哪些内置工具」 |
| `extra.tools` 未写入 | 历史会话无法复盘工具链 |

---

## 3. OpenClaw Gateway SSE 事件模型

依据 OpenClaw `openresponses-http` 实现与官方文档，流式事件类型如下：

### 3.1 文本类（已支持）

| `type` | 含义 | chatbot 映射 |
|--------|------|--------------|
| `response.output_text.delta` | 助手文本增量 | `GENERATING` |
| `response.completed` | 本轮结束 | 解析 `usage`；检查 `output` |
| `event: token_usage` | 扩展用量 | `TokenUsageRecorder` |

### 3.2 工具类（待接入）

| `type` | 载荷要点 | 含义 |
|--------|----------|------|
| `response.output_item.added` | `item.type=function_call`，含 `name`、`call_id`、`arguments` | 模型决定调用 client tool |
| `response.output_item.done` | 同上 + `status` | 单次 function_call 项完成 |
| `response.function_call_arguments.delta` | 参数流式片段（部分网关版本） | 需累积后合并 |
| `response.completed` | `response.status=incomplete`，`output[]` 含多个 `function_call` | 等待 client 回传结果 |

**function_call 项示例**（来自 OpenClaw 测试用例）：

```json
{
  "type": "response.output_item.added",
  "output_index": 1,
  "item": {
    "type": "function_call",
    "id": "call_xxx",
    "call_id": "call_1",
    "name": "pig_price_predict",
    "arguments": "{\"region\":\"华北\"}"
  }
}
```

### 3.3 两种工具执行路径

```mermaid
flowchart TB
  subgraph ModeA [模式 A：Gateway 内置执行]
    A1[chatbot 不传 client tools 或仅部署技能到 Gateway]
    A2[OpenClaw Agent Loop 内部执行 exec/read/技能插件]
    A3[SSE  mainly output_text.delta]
    A4[可选：response.completed.output 含 commentary 阶段文本]
  end

  subgraph ModeB [模式 B：Client Tools]
    B1[chatbot POST tools 数组]
    B2[Gateway 返回 function_call + status incomplete]
    B3[chatbot 执行技能 HTTP]
    B4[chatbot POST function_call_output 续轮]
    B5[最终 response.completed status completed]
  end

  A1 --> A2 --> A3 --> A4
  B1 --> B2 --> B3 --> B4 --> B5
```

| 模式 | 适用场景 | chatbot 职责 |
|------|----------|--------------|
| **A 内置执行** | 技能已通过 `skill-deploy` 安装到用户 Gateway；或仅用 Gateway 自带工具 | 解析文本流；**可选**从 `response.completed.output` 提取工具痕迹做分析 |
| **B Client Tools** | 技能元数据在 chatbot DB，由 chatbot 注册 `tools[]` 并执行 HTTP | 完整解析 `function_call`、执行、回传、多轮直到 `completed` |

**产品建议**：农信业务技能（带业务 URL、鉴权）优先走 **模式 B**；已部署到用户 Pod 的 OpenClaw 插件技能走 **模式 A**。

---

## 4. 统一 SSE 透出契约（对齐 ZXH2）

### 4.1 事件类型

与现有 `CallbackType` 一致，门户/SSE 客户端已识别的 `event` 字段：

| event | 时机 | content 建议 |
|-------|------|--------------|
| `tool_call` | 解析到完整 `function_call`（`output_item.done` 或 `completed` 兜底） | JSON 字符串或结构化对象的序列化 |
| `tool_result` | 业务 HTTP 执行完毕（模式 B）；或 Gateway 回传工具结果片段（若未来扩展） | 结果摘要 JSON |
| `generating` | 不变 | 文本增量 |
| `reply` / `end` / `finish` | 不变 | 最终回复 |

### 4.2 `tool_call` 载荷结构（建议）

与 ZXH2 `ZXHChatStreamResponseBase` 对齐，写入 `ChatChannelEvent.tools` 单条元素：

```json
{
  "call_id": "call_1",
  "tool_name": "pig_price_predict",
  "arguments": { "region": "华北" },
  "arguments_raw": "{\"region\":\"华北\"}",
  "phase": "client",
  "started_at": 1719200000123,
  "source": "openclaw"
}
```

| 字段 | 说明 |
|------|------|
| `call_id` | OpenClaw `call_id`，续轮 `function_call_output` 必填 |
| `tool_name` | `function.name`，与技能注册名一致 |
| `arguments` | 解析后的对象；解析失败则仅保留 `arguments_raw` |
| `phase` | `client` \| `gateway`（区分模式 B / A） |
| `source` | 固定 `openclaw` |

### 4.3 `tool_result` 载荷结构（建议）

```json
{
  "call_id": "call_1",
  "tool_name": "pig_price_predict",
  "success": true,
  "latency_ms": 842,
  "result_preview": "未来7日猪价预测：…",
  "result_bytes": 2048,
  "http_status": 200,
  "error": null,
  "source": "openclaw"
}
```

| 字段 | 说明 |
|------|------|
| `result_preview` | 截断至 Apollo 配置长度（默认 500 字符），**禁止**完整泄露敏感业务明细到 SSE |
| `success` | HTTP 2xx 且业务码成功为 true |
| `latency_ms` | chatbot 执行技能 HTTP 耗时 |

### 4.4 SSE 推送实现要点

- 复用 `AbstractChannel.runNextStepMessageByChannel`，扩展 overload 或在 OpenClaw 专用方法中设置 `ChatChannelEvent.tools`：
  - `tool_call`：单元素 `JSONArray` 追加到 `channelEvent.setTools(...)`。
- **智农通 BYPASS**：`TOOL_CALL` / `TOOL_RESULT` 默认 **不** 双推 ZNT（与 `CAPTION` 一致），避免 IM 消息过长；可通过 Apollo 单独开启。
- `content_type`：建议 `json`（若门户已支持）或 `text` 内嵌 JSON 字符串（与 ZXH2 历史兼容）。

---

## 5. 模块设计

### 5.1 包结构（建议）

```text
com.nxin.chatbot.llm.openclaw.support
  OpenClawStreamEventParser.java      # SSE JSON → 领域事件
  OpenClawToolCallAccumulator.java    # 跨 chunk 累积 arguments
  OpenClawToolCallExecutor.java       # 模式 B：按技能元数据调 HTTP
  OpenClawToolTraceFormatter.java     # 分析/日志/落库摘要

com.nxin.chatbot.llm.openclaw.model
  OpenClawToolCallEvent.java
  OpenClawToolResultEvent.java
  OpenClawStreamParseResult.java      # textDelta | toolCall | usage | completed
```

### 5.2 `OpenClawStreamEventParser`

职责：将每个 `data:` JSON 行解析为 `OpenClawStreamParseResult` 列表（一行可产生 0~N 个结果）。

| 输入 `type` | 输出 |
|-------------|------|
| `response.output_text.delta` | `TEXT_DELTA` |
| `response.output_item.added` + `item.type=function_call` | 登记 accumulator |
| `response.output_item.done` + `function_call` | `TOOL_CALL_COMPLETE` |
| `response.function_call_arguments.delta` | 累积到 accumulator |
| `response.completed` | `TURN_COMPLETE`（含 `output[]`、`status`、`usage`） |
| `event=token_usage` | `TOKEN_USAGE` |

**`response.completed` 兜底**：若流中漏掉 `output_item.done`，从 `response.output` 扫描 `type=function_call` 补发 `tool_call`。

### 5.3 `OpenClawServiceImpl.streamChat` 改造主循环

```text
初始化：fullContent、toolTraceList、pendingClientCalls、responseId

loop 每行 SSE:
  results = parser.parse(chunk)
  for each result:
    TEXT_DELTA     → GENERATING
    TOOL_CALL      → 记录 pending + SSE tool_call
    TURN_COMPLETE:
      if status=incomplete && pendingClientCalls 非空:
        对每条 call 执行 OpenClawToolCallExecutor
        推送 tool_result SSE
        组装 function_call_output input
        发起第二轮 streamChat（或内部 while 循环，max_rounds 限制）
      else:
        汇总文本 → END/REPLY/FINISH
        extra.tools = toolTraceList
        异步入库
```

### 5.4 模式 B：技能 HTTP 执行（`OpenClawToolCallExecutor`）

输入：`tool_name`、`arguments`、`WebhookVo` 业务上下文。

查找顺序：

1. `DigitalHumanSkillsService` 按 `function.name` 匹配技能元数据（含 `url`、`method`、鉴权）。
2. classpath `skills/**` manifest 回退。
3. 未匹配 → `tool_result.success=false`，`error=unknown_tool`。

执行：

- 复用现有 action/网关 HTTP 能力（与 ZXH2 技能调用同源，避免重复实现）。
- 注入 `enterpriseId` / `boId` 等业务头（与 `runtime/json` payload 一致）。
- 超时、重试由 Apollo 控制。

续轮请求体增量：

```json
{
  "input": [
    { "type": "function_call_output", "call_id": "call_1", "output": "<JSON string>" }
  ],
  "previous_response_id": "<上轮 response.id>"
}
```

> `previous_response_id` 是否必填以联调 Gateway 版本为准；若不支持则改为在 `input` 数组中携带完整历史（V2）。

### 5.5 模式 A：内置工具可观测性（可选增强）

Gateway 内部执行工具时，HTTP 流可能仅含 `commentary` 阶段文本（如 "Working..."）。分析侧建议：

| 手段 | 说明 |
|------|------|
| `response.completed.output` | 扫描 `phase=commentary` 与 `function_call` 共存项 |
| 日志关联 | `questionId` + `conversationId` + Gateway `response.id` |
| 未来 Gateway 扩展 | 若 OpenClaw 增加 `response.tool_invocation.*` 事件，parser 直接接入 |

模式 A **不阻塞** MVP；模式 B 为农信技能主路径。

---

## 6. 结果分析

### 6.1 运行时日志

结构化日志（示例）：

```text
[openclaw-tool] questionId={} callId={} tool={} phase=client latencyMs={} success={} httpStatus={}
```

- 参数日志：仅记录 key 列表 + `arguments` 截断预览，**不**打全量业务参数。
- 失败时记录 `error` 摘要，不记录完整响应体（可开 debug 开关）。

### 6.2 落库（`chat_message_history.extra`）

与 ZXH2 对齐，在 `asyncUpdateReplyToChatMessageHistory` 的 `extra` 中增加：

```json
{
  "usage": { ... },
  "tools": [
    {
      "call_id": "call_1",
      "tool_name": "pig_price_predict",
      "arguments_summary": "region=华北",
      "success": true,
      "latency_ms": 842,
      "result_preview": "…",
      "round": 1
    }
  ],
  "tool_rounds": 2,
  "openclaw_response_id": "resp_xxx"
}
```

不改表结构；管理端统计可后续从 `extra` JSON 抽取。

### 6.3 统计指标（二期）

| 指标 | 维度 | 用途 |
|------|------|------|
| `openclaw_tool_calls_total` | tool_name, success | 技能命中率 |
| `openclaw_tool_latency_ms` | tool_name, histogram | 慢调用排查 |
| `openclaw_tool_rounds` | questionId | 多轮复杂度 |

可先以日志 + ELK 聚合，再接 Micrometer。

### 6.4 分析维度清单

| 维度 | 来源 | 分析问题示例 |
|------|------|--------------|
| 工具选型 | `tool_name` | 用户问猪价却调了别的技能？ |
| 参数质量 | `arguments` vs schema | 缺必填字段导致 HTTP 4xx？ |
| 执行结果 | `success` / `http_status` | 业务接口是否稳定？ |
| 时延 | `latency_ms` | 哪个技能拖慢整轮对话？ |
| 多轮次数 | `tool_rounds` | 是否陷入 tool 循环？ |
| Token 成本 | `usage` + 工具次数 | 单问成本归因 |

---

## 7. Apollo 配置

```properties
# 是否向 OpenClaw 请求体注入 tools（模式 B 总开关）
openclaw.tools.enabled=false

# classpath 技能合并（已有设计）
openclaw.tools.classpath-skills.enabled=true

# Client Tools 多轮上限（含首轮）
openclaw.tools.max-rounds=5

# 单次技能 HTTP 超时（秒）
openclaw.tools.http-timeout-seconds=30

# tool_result SSE / 落库的结果预览最大字符
openclaw.tools.result-preview-max-chars=500

# 是否推送 tool_call/tool_result 到 SSE（关闭则仅落库+日志）
openclaw.tools.sse.enabled=true

# 智农通 BYPASS 是否推送工具事件
openclaw.tools.znt-push.enabled=false

# 模式 A：尝试从 response.completed 解析工具痕迹
openclaw.tools.parse-gateway-output.enabled=false
```

---

## 8. 实施阶段

| 阶段 | 内容 | 验收 |
|------|------|------|
| **P0 解析与透出** | `OpenClawStreamEventParser`；`tool_call` SSE；启用 `tools[]` 注入 | 联调 Gateway 返回 `function_call` 时门户可见 |
| **P1 执行闭环** | `OpenClawToolCallExecutor` + `function_call_output` 多轮 | 猪价等 classpath 技能端到端返回业务数据 |
| **P2 落库与分析** | `extra.tools`、结构化日志、预览截断 | 管理端会话详情可看到工具链摘要 |
| **P3 可观测增强** | 指标、模式 A 输出解析、管理端统计页 | 运维可按技能排行慢调用 |

---

## 9. 测试计划

### 9.1 单元测试

| 用例 | 说明 |
|------|------|
| `OpenClawStreamEventParserTest` | 覆盖 `output_item.added/done`、`completed` 多 function_call、arguments 分片累积 |
| `OpenClawToolCallExecutorTest` | mock 技能 HTTP，成功/超时/unknown_tool |
| `OpenClawServiceImplStreamTest` 扩展 | mock SSE 含 function_call + 二轮 completed |

### 9.2 联调

1. Gateway 开启 `gateway.http.endpoints.responses.enabled`。
2. Apollo `openclaw.tools.enabled=true`，绑定含技能的数字人。
3. 提问触发技能 → 观察 SSE `tool_call` → `tool_result` → `reply`。
4. 查 DB `extra.tools` 与日志 `[openclaw-tool]`。

### 9.3 回归

- `tools.enabled=false` 时行为与现网一致（仅文本流）。
- K8s pending / runtime/json / ZSK 召回链路不受影响。

---

## 10. 风险与约束

| 风险 | 缓解 |
|------|------|
| Gateway 版本 SSE 字段差异 | parser 做宽松解析 + `completed` 兜底 |
| 多 tool 并行调用（#52288 已修） | 按 `output_index` 顺序处理，逐个执行 |
| 敏感数据经 SSE 泄露 | `result_preview` 强制截断；完整结果仅落库可控字段 |
| 多轮死循环 | `max-rounds` + 总超时 |
| tools 过多导致 token 膨胀 | 沿用 Top-K / 功能绑定技能策略（见语义 tools 设计） |

---

## 11. 代码锚点（改造入口）

| 文件 | 改动 |
|------|------|
| `OpenClawServiceImpl.java` | 主循环、多轮、`buildRequest` 启用 tools |
| `OpenClawChannel.java` | 可选：工具事件专用推送 |
| `AbstractChannel.java` | 可选：`sendToolEvent()` 设置 `ChatChannelEvent.tools` |
| `CallbackType.java` | 已具备，无需改 |
| `ZXH2ServiceImpl.java` | 参考 `TOOL_RESULT` 与 `extra.tools` 写法 |

---

## 12. 文档维护

- 本文件：`docs/sdd/llm/openclaw/2026-06-24-openclaw-tool-call-result-analysis-design.md`
- 上游变更：OpenClaw OpenResponses SSE 事件列表以官方文档为准，联调后回填 §3.2。
