# rasa — Rasa NLU 集成

| 项 | 值 |
|----|-----|
| 源码包 | `com.nxin.chatbot.rasa`（10 文件） |
| 实现状态 | 📋 `RasaChannel` @Deprecated，仍注册 |
| 最后核对 | 2026-07-06 |

## 1. 目标与边界

- 定义对话入口 DTO `WebhookVo`（全项目共用）。
- Rasa webhook 调用封装；通道实现见 `llm.service.channel.RasaChannel`。

## 2. 核心类

| 类 | 职责 |
|----|------|
| `WebhookVo` | 对话请求 DTO |
| `RasaService` | Rasa HTTP 调用 |
| `RasaChannel` | LLM 通道（llm 包，Deprecated） |

## 3. 关联

- [conversation/README.md](../conversation/README.md)
- [llm/README.md](../llm/README.md)

## 4. 规划项

- ⏸ 确认无流量后下线 `RasaChannel`
