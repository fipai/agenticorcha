# 快速通道（FastChannel）对接设计方案

## 1. 目标与范围

- **目标**：在现有 `agenticorcha-console-service` 通道体系中新增 `快速通道`（`role_type=10`），对接 AI Brain `/brain/chat` SSE 问答接口（含 Engram 记忆能力，见《记忆问答集成文档》）。
- **范围**：
  - 覆盖 `chatChannel` 主链路（会话、SSE 推送、消息入库）。
  - **不修改**聊天消息相关表结构。
  - 管理端（`nxin-manage-back-ui`）模型通道页、数字人通道绑定页增加类型 `10` 的创建/编辑/展示。
- **对齐原则**：遵循 `OpenClawChannel` / `ClawAgentChannel` 建设模式，`FastChannel` 只做路由与 SSE 协议转换。

## 2. 现状与约束

- 通道分发：`RoleType` + `LLMChannelFactory#createLLMChannel`。
- 会话主链路：`ConversationChatChannelServiceImpl#chatChannelWebhookConversation` → `LLMChannel#webhookChatChannel`。
- SSE 推送：统一经 `AbstractChannel#runNextStepWithZntBypass` / `runNextFinish`。
- 上游接口：`POST {host}{path}`，默认 path=`/brain/chat`，响应 `text/event-stream`。
- 鉴权：`Authorization: Bearer {datasetToken}`，`datasetToken` 来自前端 `msgInput`，**不使用** `bot_channel.app_key`。

## 3. 总体架构

```
前端 chatChannel
  → LLMChannelFactory（选路 bot_channel / channelId）
  → FastChannel#webhookChatChannel（@Async）
  → FastChannelService#streamChat
  → POST /brain/chat（SSE）
  → 解析 delta / reasoning / citation …
  → AbstractChannel SSE 推送 + ChatMessageService 异步入库
```

| 层级 | 类 | 职责 |
|------|-----|------|
| 枚举 | `RoleType.FAST_CHANNEL("10")` | 通道类型标识 |
| 通道 | `FastChannel` | 实现 `LLMChannel`，异步触发生成 |
| 服务 | `FastChannelService` / `FastChannelServiceImpl` | HTTP SSE 请求、事件解析、异常降级 |
| 构建 | `FastChannelRequestBuilder` | `WebhookVo` + `msgInput` → 上游 JSON |
| 工厂 | `LLMChannelFactory` | `role_type=10` 路由到 `FastChannel` |

## 4. 字段映射

### 4.1 入参（系统 → `/brain/chat`）

| 上游字段 | 来源 | 规则 |
|----------|------|------|
| `Authorization` | `msgInput.datasetToken` | 必填；无 token 则本轮失败并 SSE 提示 |
| `message` | `webhookVo.messages.title` | 必填 |
| `conversation_id` | `webhookVo.conversationId` | 透传 |
| `user_id` | `webhookVo.boId` | 透传（兼容字段） |
| `thinking` | 默认 `true`；`msgInput.deepThinking=0` 时为 `false` | 默认开启思考 |
| `use_kb` | 自动 | `knowledge_base_ids` 或 `knowledge_ids` 非空时为 `true` |
| `knowledge_base_ids` | `msgInput.knowledge_base_ids` | 数组，可选 |
| `knowledge_ids` | `msgInput.knowledge_ids` | 数组，可选 |
| `match_count` | 固定 `10` | 仅当存在知识库/知识条目 ID 时下发 |
| `skills` | `msgInput.atSkillId` → `function_external_binding`（`binding_type=2`）的 `external_id` → `perm-{external_id}` | 无绑定则不传 |
| `agent_id` | `botChannel.modelName`，空则 `breeding` | 默认 `breeding` |
| `image` | `messages` 图片附件 | 仅图片：`payload` 为 `data:image/*` 或 `fileType=image` 且 `fileUrl` 为 http(s)；非图片不传 |

**skills 转换规则（与 `function_external_binding` 一致）**

| 步骤 | 说明 |
|------|------|
| 入参 | `msgInput.atSkillId` → 本地 `function_detail.id` |
| 查表 | `function_external_binding`，`binding_type = 2`（新权限中心功能 id），`status` 有效 |
| 取值 | 首条非空 `external_id` |
| 下发 | `skills: ["perm-" + external_id]`（已带 `perm-` 前缀则不重复拼接） |
| 缺省 | 技能不存在、已删除、无 binding_type=2 行 → **不传** `skills` |

**通道配置（`bot_channel`）**

| 字段 | 用途 |
|------|------|
| `host` | AI Brain 服务根地址，如 `http://host:8010` |
| `path` | 默认 `/brain/chat` |
| `model_name` | 映射为上游 `agent_id`，默认 `breeding` |
| `app_key` | 快速通道不使用（管理端可不填） |

### 4.2 出参（SSE → 系统）

| 上游事件字段 | 系统事件 | 说明 |
|--------------|----------|------|
| `delta` | `GENERATING` | 正文增量 |
| `reasoning` | `REASONING` | 思考过程增量（`thinking=true` 时） |
| `injected` | `INJECTED`（`ChatChannelEvent.injected`，`type=injected`） | 实时 SSE + 历史 `injected` |
| `citation` | `CITATION`（`ChatChannelEvent.citation`，`type=citation`；多条多次推送） | 实时 SSE + 历史 `citations[]` |
| `followups` | `FOLLOWUPS`（`ChatChannelEvent.followups`，`type=followups`） | 实时 SSE + 历史；后者覆盖 |
| `trust` | `TRUST`（`ChatChannelEvent.trust`，`type=trust`） | 实时 SSE + 历史 |
| `options` | `OPTIONS`（`ChatChannelEvent.options`，`type=options`） | 实时 SSE + 历史 |
| `conversation_id` | 不单独 SSE | 历史 `brain_conversation_id` |
| 流结束 `[DONE]` | `END` → `REPLY` → `FINISH` | 与 OpenClaw 一致 |
| HTTP 非 2xx / 无 token | `runNextFinish(ERROR_CONTENT)` | 用户可见「服务器繁忙…」 |

## 5. 主链路时序

1. 用户经 AI 大脑入口发起问答，`msgInput` 携带 `datasetToken`、`channelId`（可选）、知识库 ID、`atSkillId` 等。
2. `LLMChannelFactory` 解析数字人/技能/显式 `channelId`，得到 `bot_channel`；`applyRouteConfig` 叠加绑定表配置。
3. `role_type=10` → `FastChannel#webhookChatChannel`（异步）。
4. `FastChannelRequestBuilder` 组装请求体；`datasetToken` 缺失则记录 warn 并结束。
5. OkHttp 流式读取 SSE，逐条 `data:` JSON 解析。
6. 聚合全文后 `asyncUpdateReplyToChatMessageHistory` 入库（`ContentType.MARKDOWN`）。

## 6. 与 Engram 的关系

- Engram 由 AI Brain 服务侧根据 `ENGRAM_BASE` 自动接入；**agenticorcha-console-service 不直接调用 Engram API**。
- 本通道只负责携带 `conversation_id`、`user_token`，由上游完成 recall / sync_turn / close。
- 详见《记忆问答集成文档》第 10～12 节。

## 7. 管理端改造

| 文件 | 改造 |
|------|------|
| `bot/index.vue` | `roleTypeOptions` / `roleTypeMap` / `watch(roleType)` 增加 `10: 快速通道`；模型默认 `breeding` |
| `human/detail.vue` | 同上（展示用） |
| `ChannelManagement/index.vue` | `roleTypeMap` 增加 `10: 快速通道` |
| `useChannelModelOptions.ts` | `roleType===10` 返回 `[{ value:'breeding', label:'breeding' }]`；无需 AppKey |

## 8. 文件清单

| 文件 | 类型 |
|------|------|
| `llm/enums/RoleType.java` | 修改 |
| `llm/LLMChannelFactory.java` | 修改 |
| `llm/service/channel/FastChannel.java` | 新增 |
| `fastchannel/service/FastChannelService.java` | 新增 |
| `fastchannel/service/impl/FastChannelServiceImpl.java` | 新增 |
| `fastchannel/support/FastChannelRequestBuilder.java` | 新增 |
| `test/.../FastChannelRequestBuilderTest.java` | 新增 |

## 9. 联调检查清单

- [x] 管理端创建 `role_type=10` 通道：`host=https://cortex.nxin.com` + `path=/brain/chat` + `model_name=breeding`
- [x] 数字人绑定该通道并设为默认（或 msgInput 指定 `channelId`）
- [x] 请求携带有效 `datasetToken`
- [x] SSE 可见 `generating` 增量与最终 `reply`
- [x] `@技能` 场景：`atSkillId` 对应技能已注册 UniSphere 且 `external_id` 非空
- [x] 带 `knowledge_base_ids` 时请求体含 `use_kb=true`、`match_count=10`
- [ ] 图片问答：`fileType=image` + 可访问 `fileUrl` 或 `data:image/*` payload

## 10. 测试

| 测试类 | 类型 | 说明 |
|--------|------|------|
| `FastChannelRequestBuilderTest` | 单元 | 字段映射、图片、thinking |
| `FastChannelParamsJsonTest` | 单元 | 加载 `test/resources/fastchannel/params.json`，断言 cortex 契约 |
| `FastChannelLiveIT` | 联调（可选） | 环境变量 `FAST_CHANNEL_LIVE_TEST=1` 时对 `https://cortex.nxin.com/brain/chat` 发真实 SSE |

样例参数文件：`docs/sdd/llm/fastchannel/params.json`（测试 classpath 同步为 `core/src/test/resources/fastchannel/params.json`）。

```powershell
# 单元测试
gradle :core:test --tests "com.nxin.chatbot.fastchannel.support.*"

# 联调（需 params.json 内 datasetToken 有效）
$env:FAST_CHANNEL_LIVE_TEST="1"
gradle :core:test --tests "com.nxin.chatbot.fastchannel.FastChannelLiveIT"
```

## 11. 后续增强（非 V1）

- ~~`citation` / `trust` / `followups` 独立 SSE 事件类型~~（2026-07-03 已落地：`CallbackType` + `ChatChannelEvent` 分字段 + 历史入库）
- `conversation_id` 与 Engram `session_id` 持久映射（长会话 Trace 召回）。
- Apollo 开关：`fastchannel.default.agent-id`、`fastchannel.default.match-count`。
