# dify — Dify 集成

| 项 | 值 |
|----|-----|
| 源码包 | `com.nxin.chatbot.dify`（6 文件） |
| 实现状态 | ✅ 已落地 |
| 最后核对 | 2026-07-06 |

## 1. 目标与边界

Dify 应用 API 客户端；统一入口为 `llm.service.channel.DifyChannel`（RoleType.DIFY）。

## 2. 核心类

- `DifyService` / Dify HTTP 客户端封装
- `DifyChannel` — LLM 通道

## 3. 关联

- [llm/README.md](../llm/README.md)
