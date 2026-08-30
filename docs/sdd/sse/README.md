# sse — 流式推送

| 项 | 值 |
|----|-----|
| 源码包 | `com.nxin.chatbot.sse`（18 文件） |
| 实现状态 | ✅ 已落地 |
| 最后核对 | 2026-07-06 |

## 1. 目标与边界

- 维护 SSE 长连接（直连、旁路、异步）。
- 订阅 Redis Topic，将 LLM 流式/回调消息推送到前端或智农通。

## 2. 核心类

| 类 | SSEChannel | 说明 |
|----|------------|------|
| `SseEmitterServer` | CHAT_BOT + BYPASS | 直连与旁路 |
| `SseEmitterAsyncServer` | ASYNC | 异步回调 |
| `SseEmitterHub` | — | 连接、Redis 订阅、心跳 |
| `SsePushServiceImpl` | — | 统一推送门面 |
| `SseChannelRegistry` | — | 通道注册 |
| `LLMMessageListener` / `LLMMessageAsyncListener` | — | Redis 监听 |

## 3. SSEChannel 枚举

| id | 枚举 | 用途 |
|----|------|------|
| 0 | ZNT | 智农通 |
| 1 | CHAT_BOT | 直连 |
| 2 | BYPASS | 旁路 |
| 3 | ASYNC | 异步 |

## 4. 代码事实

- **不存在** `SseEmitterBypassServer`；旁路通过 `SseEmitterServer` + `SSEChannel.BYPASS` 区分。
- Redis Topic 前缀：`chat_bot_llm_sse_channel:`

## 5. API

| 方法 | 路径 |
|------|------|
| GET | `/api/sse/v1/channels` |

## 6. 专项设计

- [2025-12-16-sse-stream-async-callback-design](./design/2025-12-16-sse-stream-async-callback-design.md) — 异步通道权威设计

## 7. 规划项

- ⏸ `SseEmitterManager` 统一三类 Hub（升级路线 P2）
