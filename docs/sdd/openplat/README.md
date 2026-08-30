# openplat — 开放平台

| 项 | 值 |
|----|-----|
| 源码包 | `com.nxin.chatbot.openplat`（6 文件） |
| 实现状态 | ✅ 已落地 |
| 最后核对 | 2026-07-06 |

## 1. 目标与边界

ChatGLM、开放平台 API 代理与对接。

## 2. API

| 路径 | Controller | 说明 |
|------|------------|------|
| `/api/openplat/v1/` | OpenPlatController | 前缀 |
| `GET/POST .../auth/token` | 同上 | 开放平台 auth token |

## 3. 核心类

- `OpenPlatController`、`OpenPlatService`
