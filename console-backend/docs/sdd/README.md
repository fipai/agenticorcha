# 模块设计文档索引（SDD）

**版本**：v4.0  
**日期**：2026-07-06  
**规范**：[architecture/sdd-spec.md](./architecture/sdd-spec.md)  
**代码基线**：[architecture/code-baseline.md](./architecture/code-baseline.md)  
**实现总览**：[architecture/module-implementation.md](./architecture/module-implementation.md)

---

## 1. 阅读约定

| 符号 | 含义 |
|------|------|
| ✅ | `README.md` 已与源码对齐 |
| 📋 | 部分能力为规划/默认关闭 |
| ⏸ | 未启动 |

**开发顺序**：读 `sdd/<包>/README.md` → 改代码 → 回写状态（见 [sdd-spec.md](./architecture/sdd-spec.md) §6）。

---

## 2. 模块一览（30 包 + common-module）

| 源码包 | SDD | 状态 |
|--------|-----|------|
| `conversation/` | [conversation/](./conversation/) | ✅ |
| `sse/` | [sse/](./sse/) | ✅ |
| `llm/` | [llm/](./llm/) | ✅ |
| `bot/` | [bot/](./bot/) | ✅ |
| `digital/` | [digital/](./digital/) | ✅ |
| `schedule/` | [schedule/](./schedule/) | ✅ |
| `engram/` | [engram/](./engram/) | 📋 |
| `knowledge/` | [knowledge/](./knowledge/) | ✅ |
| `channel/znt/` | [channel/znt/](./channel/znt/) | ✅ |
| `sensitiveWord/` | [sensitiveWord/](./sensitiveWord/) | ✅ |
| `clawagent/` | [clawagent/](./clawagent/) | ✅ |
| `action/` | [action/](./action/) | ✅ |
| `echarts/` | [echarts/](./echarts/) | ✅ |
| `rasa/` | [rasa/](./rasa/) | 📋 |
| `dify/` | [dify/](./dify/) | ✅ |
| `mall/` | [mall/](./mall/) | ✅ |
| `common/` | [common/](./common/) | ✅ |
| `:common` Gradle | [common-module/](./common-module/) | ✅ |
| `system/` | [system/](./system/) | ✅ |
| `label/` | [label/](./label/) | ✅ |
| `business/` | [business/](./business/) | ✅ |
| `user/` | [user/](./user/) | ✅ |
| `es/` | [es/](./es/) | ✅ |
| `openplat/` | [openplat/](./openplat/) | ✅ |
| `message/` | [message/](./message/) | ✅ |
| `file/` | [file/](./file/) | ✅ |
| `aliyun/nls/` | [aliyun/nls/](./aliyun/nls/) | ✅ |
| `znt/` | [znt/](./znt/) | ✅ |
| `job/` | [job/](./job/) | 📋 |
| `dophin/` | [dophin/](./dophin/) | ✅ |

---

## 3. 跨模块

| 文档 | 路径 |
|------|------|
| SDD 规范 | [architecture/sdd-spec.md](./architecture/sdd-spec.md) |
| 代码基线 | [architecture/code-baseline.md](./architecture/code-baseline.md) |
| 文档审计 | [architecture/doc-audit.md](./architecture/doc-audit.md) |
| 升级路线 | [architecture/upgrade-roadmap.md](./architecture/upgrade-roadmap.md) |
| 项目总览 | [../项目设计文档.md](../项目设计文档.md) |
| AI Brain（Rust） | [integration/ai-brain/](./integration/ai-brain/) |
| 门户 API | [integration/portal-api/](./integration/portal-api/) |
| 运维协作 | [operations/](./operations/) |
| SQL 增量 | [../sql/sqlupdate/README.md](../sql/sqlupdate/README.md) |
| SQL 快照 | [../sql/schema/](../sql/schema/) |
| 归档 | [archive/](./archive/) |
| ClawAgent 独立模块 | [ClawAgent/README.md](../../ClawAgent/README.md) |

---

## 4. 修订记录

| 版本 | 日期 | 说明 |
|------|------|------|
| v1.0 | 2026-07-06 | 初版 |
| v2.0 | 2026-07-06 | 迁移至 docs/sdd/ |
| v3.0 | 2026-07-06 | 30 包 README 全覆盖；sdd-spec 迁入 architecture |
| v3.1 | 2026-07-06 | 移除 `docs/功能模块/` 目录 |
| v4.0 | 2026-07-06 | API 与源码对齐；新增 doc-audit |
| v4.1 | 2026-07-06 | SDD 复查：job/engram/sensitiveWord 修正；operations 索引；portal delete API |
