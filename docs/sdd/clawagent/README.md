# clawagent — ClawAgent 客户端

| 项 | 值 |
|----|-----|
| 源码包 | `com.nxin.chatbot.clawagent`（2 文件） |
| 实现状态 | ✅ core HTTP 客户端已落地 |
| 最后核对 | 2026-07-06 |

## 1. 目标与边界

`ClawAgentChannel` 通过 HTTP 调用独立 **ClawAgent** 服务（仓库并列模块，**未**纳入 `settings.gradle`）。

## 2. 核心类

- `ClawAgentChannel`（`llm.service.channel`）
- `clawagent` 包内 HTTP 客户端

## 3. 关联文档

- [ClawAgent README](../../../ClawAgent/README.md)
- [Agent Host 设计](../../../ClawAgent/docs/2026-05-18-openclaw-parity-agent-host-design.md)
- [llm/README.md](../llm/README.md)
