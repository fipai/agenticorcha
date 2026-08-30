# es — Elasticsearch

| 项 | 值 |
|----|-----|
| 源码包 | `com.nxin.chatbot.es`（6 文件） |
| 实现状态 | ✅ 已落地（ES 6.5.1） |
| 最后核对 | 2026-07-06 |

## 1. 目标与边界

对话/内容检索索引读写；底层客户端封装在 `common.elasticsearch`。

## 2. API

| 路径 | Controller |
|------|------------|
| `/api/es/v1/` | SysEsController |

## 3. 配置

- ES REST Client 6.5.1，HttpClient 4 兼容栈（见 [code-baseline.md](../architecture/code-baseline.md)）
