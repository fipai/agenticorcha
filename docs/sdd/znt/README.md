# znt — 智农通协议（管理端）

| 项 | 值 |
|----|-----|
| 源码包 | `com.nxin.chatbot.znt`（3 文件） |
| 实现状态 | ✅ 已落地 |
| 最后核对 | 2026-07-06 |

## 1. 目标与边界

- 智农通对话/配置相关 **管理端** API。
- 主动推送 HTTP 在 [channel/znt](../channel/znt/README.md)。

## 2. API

| 路径 | Controller |
|------|------------|
| `/api/manage/v1/znt/` | ZntChatController |

## 3. 关联

- 推送通道：[channel/znt/README.md](../channel/znt/README.md)
- SSE `SSEChannel.ZNT`：[sse/README.md](../sse/README.md)
