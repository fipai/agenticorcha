# digital — 数字人、技能与统计

| 项 | 值 |
|----|-----|
| 源码包 | `com.nxin.chatbot.digital`（约 355 文件） |
| 实现状态 | ✅ 核心已落地 |
| 最后核对 | 2026-07-06 |

## 1. 目标与边界

- 数字人 CRUD、门户、多通道绑定、技能/功能、命令、知识、AI Brain、统计。
- 知识库运行时检索在 `knowledge` 包；管理端知识 API 在本包 `KnowledgeManageController`。

## 2. 子域

| 子包 | 职责 |
|------|------|
| `controller/` | 数字人、命令、统计、历史 |
| `controller/function/` | 技能广场、创建、分类、订阅 |
| `design/`、`function/`、`statistics/` | 专项 SDD |

## 3. API（管理端）

| 路径前缀 | Controller |
|----------|------------|
| `/api/manage/v1/digital/` | DigitalHumanManageController |
| `/api/manage/v1/digital/skills/` | DigitalHumanSkillsManageController |
| `/api/manage/v1/digital/function/` | DigitalFunctionManageController 等 |
| `/api/manage/v1/digital/affiliate/` | DigitalHumanAffiliateManageController |
| `/api/manage/v1/digital/expertMindset/` | DigitalExpertMindsetManageController |
| `/api/manage/v1/digital/knowledge/` | KnowledgeManageController |
| `/api/manage/v1/skill/detail` | SkillDetailManageController |
| `/api/manage/v1/function/detail` | FunctionDetailManageController |
| `/api/manage/v1/homepage/function` | HomepageFunctionManageController |
| `/api/manage/v1/reply-timing` | ReplyTimingManageController |
| `/api/manage/v1/statistic/` | StatisticManageController |
| `/api/manage/v1/history` | ChatHistoryManageController |
| `/api/manage/v1/command` | CommandManageController |
| `/api/manage/v1/specification` | SpecificationManageController |
| `/api/manage/v1/script/` | ScriptInfoManageController |
| `/api/manage/v1/dataSource/config` | DataSourceConfigManageController |
| `/api/manage/v1/expertMindset/detail` | ExpertMindsetDetailManageController |
| `/api/manage/v1/expertMindset/type` | ExpertMindsetTypeManageController |

## 4. API（门户 / 对外）

| 路径前缀 | Controller |
|----------|------------|
| `/api/portal/v1/digital/` | DigitalHumanPortalController |
| `/api/portal/v1/function/square` | FunctionSquarePortalController |
| `/api/portal/v1/function/category` | FunctionCategoryPortalController |
| `/api/portal/v1/skill/create` | FunctionCreatePortalController（含 `saveAndUpdate`、`publish`、`delete`；明细见 [portal-api](../integration/portal-api/frontend-skill-save-async-generation-api.md)） |
| `/api/portal/v1/skill/ai-brain` | FunctionAIBrainPortalController |
| `/api/portal/v2/skill/ai-brain` | SkillAIBrainPortalV2Controller |
| `/api/portal/v1/skill/subscribe` | SkillSubscribePortalController |
| `/api/portal/v1/skill/general-skills` | GeneralSkillsPortalController |
| `/api/portal/v1/command` | CommandPortalController |
| `/api/portal/v1/command/ai-brain` | CommandAiBrainPortalController |
| `/api/portal/v1/activation-record` | ActivationRecordPortalController |
| `/api/portal/v1/external/` | ApiPortalController、FillingPortalController |
| `/api/portal/v1/script/` | ScriptInfoPortalController |
| `/api/fdrn/` | FdrnAlgorithmController |
| `/api/dolphin/v1/script/` | ScriptInfoDolphinController |

门户对接明细见 [integration/portal-api/README.md](../integration/portal-api/README.md)。

## 5. 关联模块

- 知识库 ZSK 运行时：[knowledge/README.md](../knowledge/README.md)
- LLM 通道路由：[llm/design/2026-06-12-llm-channel-routing-design.md](../llm/design/2026-06-12-llm-channel-routing-design.md)

## 6. 专项设计

| 目录 | 内容 |
|------|------|
| [design/](./design/) | 多通道、多语言、owner-english-name |
| [function/](./function/) | 技能创建、process_desc、同步 |
| [statistics/](./statistics/) | Token、ReplyTiming |

## 7. 规划项

- ⏸ ReplyTiming Phase 2、多语言全量落地
