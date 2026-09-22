# msgInput 字段审计（Phase 1）

> 日期：2026-07-16  
> 目的：为 Phase 2 白名单化做准备；本期**不改** `putAll(msgInput)` 行为。

| 字段 / 写入点 | 写入位置 | 用途 | Phase 2 建议 |
|---------------|----------|------|--------------|
| `requestParams` | `WebhookMsgInputSupport.mergeExRequestParams` / `injectToolToken` | 透传头与参数；toolToken 写 `header.X-Tool-Token` | 保留 |
| `datasetToken` | 前端 / 调度 STS / 通道 | 数据集访问（与 toolToken 平级） | 保留 |
| `skillIds` | `WebhookMsgInputSupport.deduplicateSkillIds` | 技能裁剪 | 保留 |
| `appendSessionContentType` | webhook 入参 | 会话上下文注入开关 | 保留 |
| `OpenClawBusinessContextBuilder` `putAll(msgInput)` | OpenClaw 上下文 | 全量合并 | 白名单 + 未知字段告警不拦截 |
| `Zxh2Channel` `putAll(msgInput)` | ZXH2 question | 全量合并 | 同上 |

说明：完整写入方/读取方可后续按代码检索补全；本表满足 Phase1「先审计、不改合并」验收项。
