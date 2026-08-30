# message — 消息发送

| 项 | 值 |
|----|-----|
| 源码包 | `com.nxin.chatbot.message`（2 文件） |
| 实现状态 | ✅ 已落地 |
| 最后核对 | 2026-07-06 |

## 1. 目标与边界

通用消息发送 Service（`MessageService` / `MessageServiceImpl`）；**无 REST Controller**，由 [sse](../sse/README.md)、[channel/znt](../channel/znt/README.md)、[conversation](../conversation/README.md) 等模块调用。

## 2. 核心类

| 类 | 职责 |
|----|------|
| `MessageService` | 消息发送接口 |
| `MessageServiceImpl` | 实现（HTTP/内部通道） |
