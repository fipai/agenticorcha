# bot — Bot 通道配置

| 项 | 值 |
|----|-----|
| 源码包 | `com.nxin.chatbot.bot`（7 文件） |
| 实现状态 | ✅ 已落地 |
| 最后核对 | 2026-07-06 |

## 1. 目标与边界

- `bot_channel` 表：模型 endpoint、密钥引用、RoleType 绑定。
- 为 `LLMChannelFactory` 与数字人多通道提供 `BotChannel` 解析。

## 2. API（与 Controller 一致）

| 路径 | Controller |
|------|------------|
| `/api/manage/v1/bot/` | BotChannelController |
| `/api/portal/v1/bot/` | PortalBotChannelController |

## 3. 关联

- [digital/design/2026-06-11-digital-human-multi-channel-design.md](../digital/design/2026-06-11-digital-human-multi-channel-design.md)
- [llm/design/2026-06-12-llm-channel-routing-design.md](../llm/design/2026-06-12-llm-channel-routing-design.md)
