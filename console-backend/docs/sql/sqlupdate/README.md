# sqlupdate — 增量 SQL

**上级目录**：[../README.md](../README.md)  
**命名对齐**：[SDD 规范](../../sdd/architecture/sdd-spec.md)

---

## 1. 目录约定

| 路径 | 用途 |
|------|------|
| `YYYY/` | **当前规范**：仅按**四位年**分目录 |
| `YYYY/YYYY-MM-DD-<topic>.sql` | 增量脚本文件名（kebab-case） |
| `archive/legacy/` | 2025 及以前历史脚本（YYYYMM 子目录、旧命名），**只读** |

**禁止**在 `sqlupdate/` 根下新建 `202308/`、`label/` 等非 `YYYY/` 目录。

---

## 2. 脚本头部模板

```sql
-- YYYY-MM-DD <简短说明>
-- 设计：docs/sdd/<package>/design/...
-- 表：table_a, table_b

ALTER TABLE ...
```

同一需求默认**一个文件**；多段用 `-- [YYYY-MM-DD] 说明` 分区。

---

## 3. 2026 增量索引（规范命名）

| 文件 | 说明 |
|------|------|
| `2026-04-09-homepage-function-sensitive-word-patch.sql` | 首页功能分类、敏感词字段补丁 |
| `2026-04-23-schedule-core-tables.sql` | 定时任务核心表 |
| `2026-05-07-digital-human-cover-url.sql` | 数字人封面 URL |
| `2026-05-09-human-external-binding.sql` | 数字人外部绑定 |
| `2026-06-09-function-detail-owner-english-name.sql` | 技能 owner 英文名 |
| `2026-06-10-bot-channel-auth-header.sql` | Bot 通道 auth header |
| `2026-06-11-digital-human-channel*.sql` | 数字人多通道（多文件同需求） |
| `2026-06-15-function-detail-create-state.sql` | 技能创建状态 |
| `2026-06-16-function-skill-sync-mapping.sql` | 技能同步映射 |
| `2026-06-18-schedule-multi-executor-dataset-token.sql` | 定时任务多执行人 |
| `2026-06-19-schedule-executor-user-name.sql` | 执行人姓名 |
| `2026-06-22-chat-message-token-usage-detail.sql` | Token 统计 |
| `2026-06-22-function-property-skill-md-description.sql` | 技能 MD 描述 |
| `2026-06-23-tool-external-binding.sql` | 工具外部绑定 |
| `2026-06-23-user-openclaw-skill-deploy.sql` | OpenClaw 技能部署 |
| `2026-06-26-skill-subscribe.sql` | 技能订阅 |
| `2026-06-30-function-detail-create-mode.sql` | 技能创建模式 |
| `2026-07-03-chat-message-reply-timing.sql` | 回复耗时 sidecar |
| `2026-07-04-reply-timing-bypass-orphan-cleanup.sql` | bypass 孤儿清理 |
| `2026-07-04-schedule-task-instance-result-msg-text.sql` | 定时任务结果消息 |
| `2026-07-31-mcp-server-config-and-human-binding.sql` | MCP 企业/平台注册与数字人绑定 |
| `2026-07-31-mcp-manage-menu.sql` | 管理端菜单「MCP服务」及按钮权限 |
| `2026-07-31-mcp-sample-web-search.sql` | 平台样例 MCP web_search（来自 ClawAgent） |

---

## 4. 历史归档（archive/legacy）

| 子路径 | 说明 |
|--------|------|
| `202308/` … `202405/` | 旧 YYYYMM 目录结构 |
| `2025/` | 2025 年脚本 |
| `label/` | 标签模块历史 |
| `2026-early/sensitive_word_tables.sql` | 敏感词建表（旧命名，见 [sensitiveWord SDD](../../sdd/sensitiveWord/README.md)） |

---

## 5. 修订记录

| 日期 | 说明 |
|------|------|
| 2026-07-06 | 内结构统一：YYYY/ + archive/legacy/ |
