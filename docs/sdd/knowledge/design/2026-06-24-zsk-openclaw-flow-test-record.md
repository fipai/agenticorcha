# ZSK × OpenClaw 整体流程测试记录（2026-06-24）

## 测试环境

| 项 | 值 |
|----|-----|
| 知识库 ID | `cf94b3a9-3497-4684-b13d-f2f629d29dd4` |
| ZSK 域名 | `https://zsk.t.nxin.com` |
| Apollo 环境 | dev（`apollo.t.nxin.com`） |
| 开放召回 Key | Apollo `zsk.open.retrieve.api.key`（已配置） |
| HTTP 超时 | `zsk.open.retrieve.timeout-seconds=60`（代码默认 60s） |

## 1. 单元测试（本地，无需外网）

```bash
gradle :core:test --tests "com.nxin.chatbot.knowledge.zsk.*"
```

| 用例 | 结果 | 说明 |
|------|------|------|
| `ZskMsgInputSupportTest` | 通过 | 绑定库合并、参数解析、业务字段剥离 |
| `ZskKnowledgeChunkDeduplicatorTest` | 通过 | 重复分片、子串冗余去除 |
| `ZskKnowledgeContextFormatterTest` | 通过 | 片段标识、UUID 不暴露、长度截断 |
| `ZskKnowledgeOpenClawFlowTest` | 通过 | 端到端拼装（合并→去重→格式化→instructions） |

**结论**：代码链路正确，OpenClaw 注入格式符合设计。

## 2. 联调测试（真实 ZSK HTTP）

### 2.1 首次（30s 超时）

| 步骤 | 结果 |
|------|------|
| POST `/api/v1/open/knowledge/retrieve` | **30s 超时**（两次） |
| 降级为空结果后继续 | 成功（测试未 fail） |

### 2.2 复测（60s 超时，2026-06-24 13:40）

```bash
set ZSK_LIVE_TEST=1
gradle :core:test --tests "com.nxin.chatbot.knowledge.zsk.ZskKnowledgeRetrieveLiveIT"
```

| 步骤 | 结果 |
|------|------|
| Spring Boot + Apollo 加载 | 成功 |
| 读取 `zsk.open.retrieve.api.key` | 成功 |
| POST `/api/v1/open/knowledge/retrieve`（timeout=60） | **成功**，约 33s/次 |
| ZSK 响应 | `{"success":true,"data":[]}` |
| 参数解析 `knowledge_base_ids` | 成功 |
| 测试用例 | **BUILD SUCCESSFUL**（66s） |

日志摘要：

```
[zsk-live] kbId=cf94b3a9-3497-4684-b13d-f2f629d29dd4
[zsk-live] query=测试
timeout:[60]
response:[{"data":[],"success":true}]
[zsk-live] success=true raw=0 dedup=0 latencyMs≈33000
[zsk-live] 召回结果为空（库内可能无匹配分片，链路仍通）
```

**结论**：

- 超时改为 **60s** 后，agenticorcha-console-service → ZSK **链路打通**，不再 30s 超时。
- 当前 query「测试」返回 **空分片**（`data:[]`），可能库内无匹配或 embedding 未命中；可换库内真实主题词复测。
- 超时后服务 **不阻断** 对话（降级无 RAG），符合设计。

## 3. 手工 curl（可选）

```bash
set ZSK_OPEN_RETRIEVE_API_KEY=<Apollo 中的 Key>
scripts\2026-06-24-zsk-open-retrieve-live-test.bat "你的业务问题"
```

或：

```json
POST https://zsk.t.nxin.com/api/v1/open/knowledge/retrieve
X-Open-Retrieve-Api-Key: <Key>
Content-Type: application/json

{
  "query": "与库内文档相关的具体问题",
  "knowledge_base_ids": ["cf94b3a9-3497-4684-b13d-f2f629d29dd4"],
  "knowledge_ids": [],
  "match_count": 5
}
```

## 4. OpenClaw 业务联调清单（待人工）

在 ZSK 召回可达后，按序验证：

1. 管理端：该 UUID 已登记为 `base_type=3` 并绑定目标数字人
2. 门户 `msgInput` 可带 `knowledge_base_ids`，或与绑定库自动合并
3. OpenClaw 通道对话：日志含 `[zsk] retrieve done`，`instructions` 含 `【参考知识库】`
4. 回答引用库内内容，且不向用户输出 UUID

## 5. 已知问题与建议

| 问题 | 建议 |
|------|------|
| 开放召回响应慢（曾 30s 超时） | 已改为 Apollo `zsk.open.retrieve.timeout-seconds=60`；ZSK 侧仍可优化召回耗时 |
| 联测 query 过泛（「知识库」） | 改用库内真实主题词提高命中率 |
| 日志打印完整 Api-Key | 属 `HttpClientService` 现有行为，生产注意日志脱敏 |
