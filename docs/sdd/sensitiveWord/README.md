# sensitiveWord — 敏感词

| 项 | 值 |
|----|-----|
| 源码包 | `com.nxin.chatbot.sensitiveWord`（11 文件） |
| 实现状态 | ✅ 已落地 |
| 最后核对 | 2026-07-06 |

## 1. 目标与边界

- 敏感词库 CRUD、DFA 匹配、对话前/后过滤。
- 入口：`ConversationServiceImpl` / `ConversationChatChannelServiceImpl` / `ChatMessageServiceImpl` 内调用 `SensitiveWordService`（**无**独立 AOP Aspect）。

## 2. 核心类

- `SensitiveWordManageController`
- `SensitiveWordService` + DFA 工具

## 3. API

| 路径 | Controller | 说明 |
|------|------------|------|
| `/api/manage/v1/sensitive-word/` | SensitiveWordManageController | 前缀（kebab-case） |
| `POST .../statistic/day` | 同上 | 按日统计 |
| `POST .../statistic/total` | 同上 | 汇总统计 |
| `GET .../req-url/list` | 同上 | 请求 URL 列表 |

## 4. 专项设计

- [敏感词过滤系统设计方案](./敏感词过滤系统设计方案.md) — 设计
- [敏感词过滤系统实施总结](./敏感词过滤系统实施总结.md) — 实施记录

## 5. SQL

- 建表：`docs/sql/sqlupdate/archive/legacy/2026-early/sensitive_word_tables.sql`
- 增量：`docs/sql/sqlupdate/2026/2026-04-09-homepage-function-sensitive-word-patch.sql`
