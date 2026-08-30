# dophin — Dolphin 集成

| 项 | 值 |
|----|-----|
| 源码包 | `com.nxin.chatbot.dophin`（6 文件） |
| 实现状态 | ✅ 已落地 |
| 最后核对 | 2026-07-06 |

## 1. 目标与边界

Dolphin 调度/数据平台 HTTP 客户端封装（`DolphinService`）；**无独立 REST Controller**。

脚本执行回调入口在 `digital` 包：

| 路径 | Controller |
|------|------------|
| `/api/dolphin/v1/script/execute` | `ScriptInfoDolphinController`（`digital.controller.arithmetic`） |

管理端脚本配置见 [digital/README.md](../digital/README.md)（`/api/manage/v1/script/`）。
