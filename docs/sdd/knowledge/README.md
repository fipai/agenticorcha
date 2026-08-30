# knowledge — 知识库（ZSK 运行时）

| 项 | 值 |
|----|-----|
| 源码包 | `com.nxin.chatbot.knowledge`（约 10 文件） |
| 实现状态 | ✅ 已落地 |
| 最后核对 | 2026-07-06 |

## 1. 目标与边界

- **运行时**知识检索与 ZSK 模块逻辑（`knowledge/zsk/`）。
- **管理端**知识 CRUD 在 `digital` 包：`KnowledgeManageController` → `/api/manage/v1/digital/knowledge/`。

## 2. 职责划分

| 层 | 包/路径 | 说明 |
|----|---------|------|
| 管理端导入/配置 | `digital` + [digital/README.md](../digital/README.md) | 知识库绑定数字人 |
| 运行时检索 | `knowledge` 本包 | LLM/技能引用 |

## 3. API

管理端见 [digital/README.md §3](../digital/README.md)；门户/检索 API 见 [api/knowledge-api.md](./api/knowledge-api.md)。

## 4. 专项设计

| 文档 | 说明 |
|------|------|
| [2026-06-23-zsk-knowledge-base-design.md](./design/2026-06-23-zsk-knowledge-base-design.md) | 管理端导入 |
| [2026-06-24-knowledge-zsk-module-design.md](./design/2026-06-24-knowledge-zsk-module-design.md) | 运行时模块 |
| [2026-07-22-enterprise-knowledge-isolation-design.md](./design/2026-07-22-enterprise-knowledge-isolation-design.md) | 企业隔离：多企业绑定 + 运行时按有效企业裁剪 |
