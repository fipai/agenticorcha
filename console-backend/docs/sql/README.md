# 数据库 SQL

**唯一事实源**：`docs/sql/`  
**增量脚本规范**：[sqlupdate/README.md](./sqlupdate/README.md)

---

## 目录结构

```
docs/sql/
├── README.md                 # 本文件
├── schema/                   # 库表全量快照（非增量）
│   └── YYYY-MM-DD-agenticorcha-console-service-schema.sql
└── sqlupdate/
    ├── README.md             # 命名规范与索引
    ├── YYYY/                 # 按年：2026、2027 …
    │   └── YYYY-MM-DD-<topic>.sql
    └── archive/
        └── legacy/           # 2025 及以前历史脚本（只读归档）
```

---

## 快速规则

| 类型 | 路径 |
|------|------|
| 新增量脚本 | `sqlupdate/<年>/YYYY-MM-DD-<kebab-topic>.sql` |
| 库表快照 | `schema/YYYY-MM-DD-agenticorcha-console-service-schema.sql` |
| 历史脚本 | 已在 `sqlupdate/archive/legacy/`，勿再新增 |

字段变更流程：[spec/数据库字段变更流程.md](../spec/数据库字段变更流程.md)（Cursor Skill：`.cursor/skills/db-schema-field-change/SKILL.md`）

---

## 修订记录

| 日期 | 说明 |
|------|------|
| 2026-07-06 | 统一路径为 `docs/sql/sqlupdate/` |
| 2026-07-06 | 内结构：`schema/` + `sqlupdate/YYYY/` + `archive/legacy/` |
