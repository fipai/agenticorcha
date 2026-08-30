# conversation — 会话管理

| 项 | 值 |
|----|-----|
| 源码包 | `com.nxin.chatbot.conversation`（39 文件） |
| 实现状态 | ✅ 已落地 |
| 最后核对 | 2026-07-06 |

## 1. 目标与边界

- 聊天会话 CRUD、消息收发、旁路（Bypass）通道、门户/直连/商城多入口。
- 组装 `WebhookVo` 并委托 `LLMChannelFactory`；SSE 见 [sse](../sse/README.md)。

## 2. 核心类

| 类 | 职责 |
|----|------|
| `ConversationController` | 通用会话 webhook |
| `ConversationChatChannelController` | CAS/商城直连 SSE 聊天 |
| `ConversationBypassController` | 旁路通道 |
| `ChatMessageChatChannelController` | 管理端/商城消息历史 |
| `PortalChatMessageChatChannelController` | 门户消息历史 |

## 3. 调用链

```
ConversationChatChannelController → WebhookVo
  → LLMChannelFactory.createLLMChannel() / resolveMsgInputRoute()
  → SseEmitterServer.connect() 或异步路径 → *Channel → SsePushService
```

## 4. API（与 Controller 一致）

| 路径 | Controller | 说明 |
|------|------------|------|
| `/api/con/v1/webhooks/rest/webhook` | ConversationController | 通用 webhook |
| `/api/con/chat/v1/webhooks/rest/webhook` | ConversationChatChannelController | CAS 直连 SSE |
| `/api/ex/chat/v1/webhooks/rest/webhook` | ConversationChatChannelController | 商城直连 SSE |
| `/api/con/bypass/v1/webhooks/rest/webhook` | ConversationBypassController | 旁路 |
| `/api/manage/v1/message/channel/` | ChatMessageChatChannelController | 管理端消息 |
| `/api/ex/v1/message/channel/` | ChatMessageChatChannelController | 商城消息 |
| `/api/portal/v1/message/channel/` | PortalChatMessageChatChannelController | 门户消息 |

会话分组、置顶、补录等子路径见 [api/2026-03-31-会话分组与补录接口调用文档.md](./api/2026-03-31-会话分组与补录接口调用文档.md)（`group/*`、`session/pin`、`session/history/append` 等）。

> 聊天 webhook 入参/SSE 事件见 [api/](./api/)。

## 5. 专项设计（design/）

| 文档 | 状态 |
|------|------|
| [2026-03-03-conversation-对话封装优化方案](./design/2026-03-03-conversation-对话封装优化方案.md) | ✅ |
| [2026-06-26-webhook-resolved-channel-and-context-handoff-design](./design/2026-06-26-webhook-resolved-channel-and-context-handoff-design.md) | Phase 1 ✅ |
| [2026-03-26-会话分组与会话置顶设计方案](./design/2026-03-26-会话分组与会话置顶设计方案.md) | ✅ |
| [2026-08-05-会话标题模型自动生成设计方案](./design/2026-08-05-会话标题模型自动生成设计方案.md) | ✅ 已实现（门户+Webhook 异步回填） |
| [2024-09-03Channel-Design](./design/2024-09-03Channel-Design.md) | 📋 历史 SSE 语义 |
| [2024-12-05Bypass-Design](./design/2024-12-05Bypass-Design.md) | 📋 历史旁路语义 |

## 6. API 文档（api/）

- [API-聊天对话接口调用文档](./api/API-聊天对话接口调用文档.md)
- [2026-03-31-会话分组与补录接口调用文档](./api/2026-03-31-会话分组与补录接口调用文档.md)
- [2026-07-10-会话补录接口前端对接文档](./api/2026-07-10-会话补录接口前端对接文档.md)

## 7. 规划项

- ⏸ `SseEmitterManager`、Conversation Orchestrator
- ⏸ Webhook Phase 2/3 上下文转递
