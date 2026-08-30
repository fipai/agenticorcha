---
name: db-schema-field-change
description: >-
  Guides MySQL/MyBatis/Java field additions for agenticorcha-console-service: incremental SQL under docs/sql/sqlupdate,
  entity and mapper updates, business SQL filters, and optional nxin-manage-back-ui changes only when
  the user requires frontend work. Use when adding or altering table columns, ALTER TABLE, 数据库新增字段,
  表加字段, MyBatis resultMap, or full-stack schema changes in this repository.
---

# 数据库字段变更（agenticorcha-console-service）

## 何时使用

用户要在 **本仓库** 给 MySQL 表 **新增/修改列**，并贯通 **Java + MyBatis**；若同时提管理端 UI，再动 **nxin-manage-back-ui**。

## 必须先读

用 Read 工具打开完整检查清单（逐项执行，勿凭记忆省略）：

- [docs/spec/数据库字段变更流程.md](../../../docs/spec/数据库字段变更流程.md)

## 执行要点（摘要）

0. **计划与方案**：凡含库表结构变更，在输出实施计划（Plan）或技术方案时 **必须写出完整可执行的 SQL**（`CREATE`/`ALTER`/订正 `UPDATE` 等），勿仅文字描述；与下条增量脚本一致或为其草稿。详见 [`docs/spec/数据库字段变更流程.md`](../../../docs/spec/数据库字段变更流程.md)「方案与计划输出」及规则 `.cursor/rules/db-schema-plan-include-sql.mdc`。
1. **增量 SQL**：写入 [`docs/sql/sqlupdate/<年>/`](../../../docs/sql/sqlupdate/)，文件名 `YYYY-MM-DD-<topic>.sql`。规范见 [`docs/sql/sqlupdate/README.md`](../../../docs/sql/sqlupdate/README.md)。**默认同一需求一个 SQL 文件**，多表/多段变更用 `-- [YYYY-MM-DD] 说明` 分区标注添加时间；勿拆成多个易被漏执行的小文件（仅当过长或必须分窗口上线时才拆分，并列出完整执行顺序）。`COMMENT`、默认值、`NOT NULL` 与纠偏脚本按文档要求。**行尾**：须单次 CRLF，勿对已是 CRLF 的脚本再跑 `\n`→`\r\n` 归一（见 `.cursor/rules/java-expert-quality.mdc`「行尾」）。**可空约束**：能 `NOT NULL` 就不要 `NULL`，用 `DEFAULT ''` / `0` 等与业务一致的默认值表达「未配置」；确需三态再在注释中说明并用 `NULL`。
2. **后端**：实体/Param/VO/Service（默认值与校验）→ 对应 `sqlmap/**/*.xml`（resultMap、列清单、insert/insertSelective、update、动态 WHERE）。
3. **业务过滤**：用表名全局搜索 `*.xml` / `*.java`，广场、下拉、关联查询等是否需 `WHERE` 条件。
4. **前端**：**仅当用户明确要求** 时修改 `nxin-manage-back-ui`（类型、`api`、页面、hooks）；否则不改。
5. **命名**：库表 `snake_case`，JSON/Java `camelCase`，与现有表一致。

## 完成前自检

- [ ] 已阅读并覆盖 `docs/spec/数据库字段变更流程.md` 中的清单项（含易漏的业务 SQL）。
- [ ] 未提前端则确认未改 `nxin-manage-back-ui`。
- [ ] 构建或至少编译相关模块通过（如 `./gradlew :core:compileJava`）。

## 参考示例

文档末节：`homepage_function.classification_type` 全链路改动。
