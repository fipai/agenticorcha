# channel/znt — 智农通消息推送

| 项 | 值 |
|----|-----|
| 源码包 | `com.nxin.chatbot.channel.znt`（10 文件） |
| 实现状态 | ✅ 已落地 |
| 最后核对 | 2026-07-06 |

## 1. 目标与边界

- 智农通 **主动 HTML 推送**（OpenClaw 集成场景）。
- 与 `llm.OpenClawChannel`、`sse.MsgSendService` 协作。

## 2. 核心类

- `ZntChannelPushController` — 无类级 `@RequestMapping`，路径在方法上
- `ZntChannelPushService`

## 3. API（与源码一致）

| 方法 | 路径 | 说明 |
|------|------|------|
| POST | `/api/portal/channel/znt/v1/push/proactive` | 门户侧推送 |
| POST | `/api/channel/znt/v1/push/proactive` | 通道侧推送 |

## 4. 关联

- 协议/管理端：[znt/README.md](../../znt/README.md)
- OpenClaw：[llm/openclaw/](../../llm/openclaw/)
- 运维：[2026-06-04-znt-openclaw-终版设计与运维手册.md](./2026-06-04-znt-openclaw-终版设计与运维手册.md)

## 5. 设计文档索引

| 文档 | 用途 |
|------|------|
| [2026-06-04-znt-openclaw-终版设计与运维手册.md](./2026-06-04-znt-openclaw-终版设计与运维手册.md) | **运维入口** |
| [2026-06-03-znt-openclaw-channel-detailed-design.md](./2026-06-03-znt-openclaw-channel-detailed-design.md) | 详细设计 |
| [2026-06-03-znt-openclaw-callback-api.md](./2026-06-03-znt-openclaw-callback-api.md) | 回调 API |
