# portal-api — 门户 HTTP 对接文档

**路径 canonical**：以 `core` 内 `@RequestMapping` 为准；包级索引见 [digital/README.md](../../digital/README.md) §4。

| 文档 | 说明 | Controller |
|------|------|------------|
| [AI大脑常用指令-门户接口.md](./AI大脑常用指令-门户接口.md) | AI 大脑技能 + 常用指令 + 附属数字人 | `FunctionAIBrainPortalController`、`CommandAiBrainPortalController`、`DigitalHumanPortalController` |
| [AI大脑门户v2分页接口.md](./AI大脑门户v2分页接口.md) | v2 分页（企业技能/推荐） | `SkillAIBrainPortalV2Controller` |
| [api-portal-ai-brain-frontend.md](./api-portal-ai-brain-frontend.md) | 前端对接摘要（v1 技能/指令） | 同上 v1 |
| [frontend-skill-save-async-generation-api.md](./frontend-skill-save-async-generation-api.md) | 门户技能创建/编辑/发布/删除 | `FunctionCreatePortalController` |
| [2026-01-21厦门多模态AI接口合规测试接口文档.md](./2026-01-21厦门多模态AI接口合规测试接口文档.md) | 合规测试用 SSE 对话样例 | `ConversationChatChannelController` |
| [apiset-fetch-batch-api.md](./apiset-fetch-batch-api.md) | ApiSet 外部服务（非 agenticorcha-console-service） | — |
| [sts-api-doc.md](./sts-api-doc.md) | STS Token 外部服务 | — |

**维护**：改 Controller 路径时同步更新上表对应文档；总览 API 不重复写入 [项目设计文档.md](../../../项目设计文档.md) §6 细节。
