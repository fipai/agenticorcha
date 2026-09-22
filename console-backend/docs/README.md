# Chatbot-Service 设计文档（SDD）

**规范**：[sdd/architecture/sdd-spec.md](./sdd/architecture/sdd-spec.md)  
**代码基线**：[sdd/architecture/code-baseline.md](./sdd/architecture/code-baseline.md)  
**最后整理**：2026-07-06

---

## 快速导航

| 文档 | 说明 |
|------|------|
| [sdd/architecture/sdd-spec.md](./sdd/architecture/sdd-spec.md) | **SDD 文档规范**（命名、模板、工作流） |
| [项目设计文档](./项目设计文档.md) | 项目总览、技术栈、部署 |
| [INTEGRATION_WITH_FIP.md](./INTEGRATION_WITH_FIP.md) | Console ↔ AgenticOrcha(fip)集成契约:接口、对接方式、数据结构与存储 |
| [sdd/README.md](./sdd/README.md) | **30 个源码包**模块索引 |
| [module-implementation.md](./sdd/architecture/module-implementation.md) | 职责、核心类、API、调用链 |
| [doc-audit.md](./sdd/architecture/doc-audit.md) | 文档审计（缺口/冗余） |
| [upgrade-roadmap.md](./sdd/architecture/upgrade-roadmap.md) | 架构升级 v1.2 |
| [sql/README.md](./sql/README.md) | 数据库增量 SQL |
| [spec/数据库字段变更流程.md](./spec/数据库字段变更流程.md) | 表字段变更检查清单 |

---

## 目录结构

```
docs/
├── README.md                    ← 本文件
├── SDD-文档规范.md               ← 指向 sdd/architecture/sdd-spec.md
├── 项目设计文档.md
├── sdd/                         ← 与 Java 包 1:1，每包 README.md
│   ├── architecture/            ← sdd-spec、基线、升级路线
│   ├── conversation/ … llm/ … digital/ …
│   ├── integration/             ← AI Brain、门户 API
│   ├── operations/              ← 部署、多项目协作
│   └── archive/
├── sql/
│   ├── schema/                  ← 库表快照
│   └── sqlupdate/               ← 增量 SQL（见 sqlupdate/README.md）
└── spec/
    └── 数据库字段变更流程.md      ← 库表字段变更流程
```

---

## 修订记录

| 版本 | 日期 | 说明 |
|------|------|------|
| v1.1 | 2026-07-06 | 30 包 README 全覆盖；规范迁入 sdd/architecture |
| v1.2 | 2026-07-06 | 移除 `docs/功能模块/`；图片迁入 `sdd/*/assets/` |
| v1.3 | 2026-07-06 | `sqlupdate` 内结构：`schema/` + `YYYY/` + `archive/legacy/` |
| v1.4 | 2026-07-06 | API 与源码对齐审计；[doc-audit.md](./sdd/architecture/doc-audit.md) |
| v1.5 | 2026-07-06 | 新增 [spec/数据库字段变更流程.md](./spec/数据库字段变更流程.md) |
| v1.6 | 2026-07-06 | [项目设计文档](./项目设计文档.md) §6.4–§6.8 精简为 SDD 链接 |
| v1.7 | 2026-07-06 | SDD 复查完成；[doc-audit.md](./sdd/architecture/doc-audit.md) v1.3 |
