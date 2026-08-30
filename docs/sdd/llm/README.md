# llm — LLM 通道与回调

| 项 | 值 |
|----|-----|
| 源码包 | `com.nxin.chatbot.llm`（约 150 文件） |
| 实现状态 | ✅ 11 通道 + 路由已落地 |
| 最后核对 | 2026-07-06 |

## 1. 目标与边界

- `LLMChannel` 接口与各 `*Channel` 实现；`LLMChannelFactory` 路由。
- 子包：`openclaw/`、`kimi/`、`fastchannel/` 等。

## 2. RoleType ↔ Channel

| RoleType | id | Channel |
|----------|-----|---------|
| ANSWER | 0 | AnswerChannel |
| ANALYTIC | 1 | AnalyticChannel (@Deprecated) |
| RASA | 2 | RasaChannel (@Deprecated) |
| DIFY | 3 | DifyChannel |
| KIMI | 4 | KimiChannel |
| REPORT | 5 | ReportChannel |
| ZXH2 | 6 | Zxh2Channel (gRPC) |
| DOUBAO | 7 | DouBaoChannel |
| OPENCLAW | 8 | OpenClawChannel |
| CLAWAGENT | 9 | ClawAgentChannel |
| FAST_CHANNEL | 10 | FastChannel |

## 3. 通道路由

`LLMChannelFactory.resolveMsgInputRoute()`：定时任务 → ai_brain → functionCode → humanCode → channelId → 默认。

## 4. API（与 Controller 一致）

| 路径 | Controller |
|------|------------|
| `/api/portal/v1/llm/qa/` | LLMController |
| `/api/openclaw/v1/gateway/callback` | OpenClawCallbackController |
| `/api/portal/v1/gateway/callback` | OpenClawCallbackController |
| `/api/kimi/v1/` | KimiClientController |

## 5. 子目录

| 路径 | 内容 |
|------|------|
| [design/](./design/) | 通道路由、gRPC |
| [openclaw/](./openclaw/) | OpenClaw 对接 |
| [fastchannel/](./fastchannel/) | 快速问答 |

## 6. 安全

- `OpenClawCallbackSecurityConfig` Filter ✅；Controller 内 IP 校验 **已注释** ⚠️

## 7. 规划项

- ⏸ Channel SPI（P3）；Deprecated Channel 下线
