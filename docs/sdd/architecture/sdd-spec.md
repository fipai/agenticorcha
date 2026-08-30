# SDD 文档规范

**版本**：v1.2  
**日期**：2026-07-06  
**适用范围**：`agenticorcha-console-service` 仓库 `docs/sdd/` 下全部设计文档

---

## 1. 原则

1. **Spec-Driven**：先写规格（SDD），再改代码；文档描述**当前已实现**行为，规划项单独标注。
2. **包名 1:1**：目录名与 `core/src/main/java/com/nxin/chatbot/<包名>` 一致（小写）。
3. **单一事实源**：技术版本、通道列表、SSE 类名等以 [code-baseline.md](./code-baseline.md) 为准，其它文档只引用不重复。
4. **可核对**：每篇文档头部含 `源码包`、`最后核对日期`、`实现状态`。

---

## 2. 目录结构

```
docs/
├── README.md                      # 文档总导航
├── SDD-文档规范.md                 # → 本文件（重定向）
├── 项目设计文档.md
├── sdd/
│   ├── README.md                  # 模块索引
│   ├── architecture/
│   │   ├── sdd-spec.md            # 本文件（规范正文）
│   │   ├── code-baseline.md
│   │   ├── module-implementation.md
│   │   └── upgrade-roadmap.md
│   ├── <package>/                 # 与 Java 包 1:1
│   │   ├── README.md              # 【必选】模块 SDD 主文档
│   │   ├── design/
│   │   └── api/
│   ├── integration/
│   ├── operations/
│   └── archive/
└── sql/
    ├── schema/                    # 库表全量快照
    └── sqlupdate/
        ├── README.md
        ├── YYYY/                  # YYYY-MM-DD-<topic>.sql
        └── archive/legacy/        # 历史脚本
```

---

## 3. 命名规则

| 类型 | 规则 | 示例 |
|------|------|------|
| 目录 | 英文小写 = Java 包名 | `conversation`、`sensitiveWord` |
| 主文档 | 固定 `README.md` | `sdd/conversation/README.md` |
| 专项设计 | `YYYY-MM-DD-<kebab-topic>-design.md` | `2026-06-26-webhook-channel-handoff-design.md` |
| API 文档 | `YYYY-MM-DD-<kebab-topic>-api.md` | `2026-04-27-schedule-task-api.md` |

**禁止**：目录/文件名空格、`(1)` 后缀、中英混排目录名。

---

## 4. 模块 README 模板

```markdown
# <模块名>

| 项 | 值 |
|----|-----|
| 源码包 | `com.nxin.chatbot.<package>` |
| 实现状态 | ✅ / 📋 / ⏸ |
| 最后核对 | YYYY-MM-DD |

## 1. 目标与边界
## 2. 核心类与职责
## 3. 主要流程 / 调用链
## 4. API（路径表）
## 5. 配置项
## 6. 数据模型 / SQL
## 7. 关联文档
## 8. 规划项
```

---

## 5. 文档生命周期

| 状态 | 处理 |
|------|------|
| 已实施且准确 | 保留在 `design/`，README 引用 |
| 已被合并 | 移入 `archive/`，加 superseded 横幅 |
| 纯历史 | `archive/legacy/` |

---

## 6. SDD 工作流（开发顺序）

```
SPECIFY（README / design）→ PLAN（upgrade-roadmap）→ IMPLEMENT（代码）→ 回写 README 状态
```

改代码前：读对应 `sdd/<package>/README.md` + `code-baseline.md`。  
改表结构：先写 `docs/sql/sqlupdate/<年>/YYYY-MM-DD-<topic>.sql`（见 [sql/sqlupdate/README.md](../../sql/sqlupdate/README.md) 与 [spec/数据库字段变更流程.md](../../spec/数据库字段变更流程.md)），再改 Entity/XML。  
**改 `*Controller` 路径后**：必须同步更新该包 `README.md` §API（见 [doc-audit.md](./doc-audit.md)）。

---

## 7. 完成度自检（发布前 / 季度复查）

| 检查项 | 通过标准 |
|--------|----------|
| 包 README | 30 包 + `common-module` 均存在；含源码包、状态、核对日期 |
| API 表 | 有 `*Controller` 的包，§API 与 `@RequestMapping` 一致 |
| 专项 `api/` | 子文档头部含 canonical 指向包 README |
| SQL | 增量仅在 `docs/sql/sqlupdate/<年>/`；快照在 `schema/` |
| 规划项 | ⏸/📋 与 `upgrade-roadmap.md`、设计文档 Phase 标注一致 |
| 归档 | `archive/` 内断链已修或标 superseded；不当作现行 SDD |
| 总览 | `项目设计文档.md` 不重复包级 API 明细 |

复查记录：[doc-audit.md](./doc-audit.md)。

---

## 8. 修订记录

| 版本 | 日期 | 说明 |
|------|------|------|
| v1.2 | 2026-07-06 | §7 完成度自检清单 |
| v1.1 | 2026-07-06 | 迁入 `sdd/architecture/sdd-spec.md`，修正导航链接 |
| v1.0 | 2026-07-06 | 初版 |
