# 设计文档审计记录

**日期**：2026-07-06  
**版本**：v1.3  
**用途**：记录 SDD 与源码对照结论；修订后更新本表。

---

## 1. SDD 文档驱动开发 — 完成度（2026-07-06 复查）

| 维度 | 状态 | 说明 |
|------|------|------|
| 目录与包 1:1 | ✅ | `docs/sdd/<包>/` 覆盖 30 包 + `common-module` |
| 规范与工作流 | ✅ | [sdd-spec.md](./sdd-spec.md) §6–§7 |
| 代码基线 | ✅ | [code-baseline.md](./code-baseline.md) |
| 模块索引 | ✅ | [../README.md](../README.md) v4.1 |
| API canonical | ✅ | 包 README + `api/` + `portal-api/` 已对照 Controller |
| SQL 单一源 | ✅ | `docs/sql/sqlupdate/` + [spec/数据库字段变更流程.md](../../spec/数据库字段变更流程.md) |
| 总览不重复明细 | ✅ | [项目设计文档.md](../../项目设计文档.md) §6.4–§6.8 仅链接 |
| 运维文档 | ✅ | [operations/README.md](../operations/README.md) |
| 归档隔离 | ✅ | [archive/README.md](../archive/README.md)；agent-workflow 断链已修 |

**符号约定**：✅ 已与源码对齐 | 📋 部分默认关闭或规划 | ⏸ 未启动（见各包 README §规划项）

---

## 2. 框架评估

| 维度 | 结论 |
|------|------|
| 目录结构 | ✅ `docs/sdd/<包>/` 与 Java 包 1:1；`sql/schema` + `sqlupdate/YYYY/` 已统一 |
| 模块覆盖 | ✅ 30 包 + `common-module` 均有 README |
| 单一事实源 | ✅ `code-baseline.md`、各包 README（API 以 Controller 为准） |
| 专项设计 | ✅ `design/`、`api/` 分层清晰 |

---

## 3. 已修复（2026-07-06）

| 项 | 处理 |
|----|------|
| conversation/schedule/digital API 与源码不符 | 已按 `@RequestMapping` 修正 README |
| bot/llm/channel/znt API 过时 | 已修正 |
| `doc/sqlupdate`、`功能模块/` 目录 | 已移除/迁移 |
| sqlupdate 内结构混乱 | 已统一 `YYYY/` + `archive/legacy/` |
| 根目录生产测试 txt | 已迁入 `archive/test-data/` |
| schedule 设计文档 `doc/sql/` | 已改为 `docs/sql/sqlupdate/` |
| `api/` 子文档路径 canonical 标注 | conversation / schedule / knowledge `api/` 已加 README 引用 |
| sensitiveWord / aliyun-nls API 路径 | 已改为 `sensitive-word`、`/api/v1/alibaba/nls/` |
| 薄 README 补 API | business、openplat、dophin、file、message |
| `docs/spec/数据库字段变更流程.md` | 已新建；skill 引用已修正 |
| `archive/agent-workflow` 断链 | 已指向 `sdd/integration/portal-api/` 与 archive 内 plan 路径 |
| `integration/portal-api` 路径核对 | `saveAndUpdate`、附属数字人 architecture 路径、SSE 未落地标注 |
| `项目设计文档.md` §6 | 增加 canonical 引用；§6.4–§6.8 精简为 SDD 链接 |
| `portal-api/README.md` | 新增门户 API 索引 |
| **复查第二轮** | sensitiveWord 入口描述修正；job `JobConfig` 未启用标注；engram 配置表；operations 索引；portal `POST /delete`；conversation 分组 API 索引 |

---

## 4. 已知冗余（保留原因）

| 冗余 | 处理策略 |
|------|----------|
| `SDD-文档规范.md` 跳转桩 | 保留根路径入口，正文在 `sdd-spec.md` |
| `module-index.md` | 已合并至 `sdd/README.md`，文件仅跳转 |
| `module-implementation.md` vs 各包 README | README 为 canonical；implementation 保留调用链图 |
| `integration/ai-brain` vs `archive/snapshots` | snapshots 已标 superseded |
| sensitiveWord 设计+实施总结 | 设计历史保留，README 为入口 |
| `项目设计文档.md` vs 模块 README | 总览 vs 包级；总览不重复 API 表 |

---

## 5. 持续维护规则

1. 改 `*Controller` 的 `@RequestMapping` → **同步**对应 `sdd/<包>/README.md` §API。
2. 新能力先写 README / `design/`，再改代码（见 [sdd-spec.md](./sdd-spec.md) §6）。
3. 季度对照 `code-baseline.md` 与 `build.gradle`，并跑 [sdd-spec.md](./sdd-spec.md) §7 自检表。
4. 归档文档只加 superseded 横幅，不删历史正文。

---

## 6. 待观察（非阻塞）

| 项 | 说明 |
|----|------|
| `digital` Controller 继续增加 | README 已列全表；可考虑 Swagger 导出自动化 |
| `integration/portal-api` 与 Controller 漂移 | 大文档按需抽查；改 Controller 时同步 portal-api |
| `FunctionCreatePortalController` SSE | `status/{code}/stream` 设计已写、HTTP 未暴露；落地后更新 frontend-skill 文档 |
| `job` Job Center | `JobConfig` 注释状态下线；启用时需补运维 SDD |
| 代码规划项 | Webhook Phase 2/3、SseEmitterManager、Engram 生产默认开等 — 见各包 README ⏸/📋 |

---

## 7. 修订记录

| 版本 | 日期 | 说明 |
|------|------|------|
| v1.3 | 2026-07-06 | SDD 驱动开发完成度矩阵；第二轮复查修复项 |
| v1.2 | 2026-07-06 | portal-api 核对、项目设计文档 §6.4–§6.8 精简、spec 流程 |
| v1.1 | 2026-07-06 | api/ 核对、薄 README 补全、spec 流程文档、archive 断链修复 |
| v1.0 | 2026-07-06 | 初版：框架审计 + P0 修正记录 |
