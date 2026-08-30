# 各模块源码实现说明

**日期**：2026-07-06  
**版本**：v1.0  
**用途**：按 `core/src/main/java/com/nxin/chatbot/**` 源码梳理各包职责、核心类、API 与实现状态；与专项设计文档互补。  
**导航**：[../README.md](../README.md) | [code-baseline.md](./code-baseline.md) | [sdd-spec.md](./sdd-spec.md)

> **说明**：各包 canonical 主文档为 `sdd/<package>/README.md`（30 包已全覆盖）；本节保留补充细节与调用链图。

---

## 1. 文档说明

- **核对基准**：2026-07-06 静态阅读源码；配置以 `application.yml` 与 Apollo 键名为准，运行时值以环境为准。
- **实现状态**：✅ 已落地 | 📋 部分落地/有规划项 | ⏸ 未启动
- **专项设计**：已有历史设计文档的模块，本节侧重**代码结构与调用链**；业务规则以专项文档为准。

---

## 2. 模块总览

```
用户/门户请求
    → conversation（会话入口）
    → LLMChannelFactory（通道路由）
    → llm/*Channel（模型调用）
    → sse（流式推送）/ channel/znt（智农通）/ llm callback
    → digital（数字人/技能/知识/统计）
    → action（业务技能 HTTP）
```

| 域 | 包 | 规模 | 状态 |
|----|-----|------|------|
| 对话 | conversation, sse | 57 | ✅ |
| LLM | llm, bot, rasa, dify | 169+ | ✅ |
| 数字人 | digital, knowledge | 365+ | ✅ |
| 任务/记忆 | schedule, engram | 74 | ✅ / 📋 |
| 集成 | openclaw, clawagent, znt, channel | 25+ | ✅ |
| 业务 | action, echarts, dophin | 69 | ✅ |
| 平台 | common, system, label, user, mall, es, file, job | 200+ | ✅ |

---

## §3.1 conversation — 会话管理

**包路径**：`com.nxin.chatbot.conversation`（39 个 Java 文件）  
**实现状态**：✅ 已落地（Controller 收敛、SsePush 注入已完成）

### 职责

- 聊天会话 CRUD、消息收发、旁路（Bypass）通道、门户/直连双入口。
- 将用户消息组装为 `WebhookVo`，委托 `LLMChannelFactory` 选通道并触发 LLM。

### 核心类

| 类 | 职责 |
|----|------|
| `ConversationController` | 管理端/通用会话 API |
| `ConversationChatChannelController` | 直连 SSE 聊天入口 |
| `ConversationBypassController` | 旁路通道 |
| `ChatMessageChatChannelController` | 消息列表与历史 |
| `PortalChatMessageChatChannelController` | 门户消息 |
| `ConversationService` / `ChatMessageService` | 会话与消息业务 |
| `MessageChannel`（enum） | 消息来源通道枚举 |

### 主要 API

> **Canonical 表**：[conversation/README.md](../conversation/README.md) §4。

| 路径 | Controller |
|------|------------|
| `/api/con/v1/` | ConversationController |
| `/api/con/chat/v1/`、`/api/ex/chat/v1/` | ConversationChatChannelController |
| `/api/con/bypass/v1/` | ConversationBypassController |
| `/api/manage/v1/message/channel/`、`/api/ex/v1/message/channel/` | ChatMessageChatChannelController |
| `/api/portal/v1/message/channel/` | PortalChatMessageChatChannelController |

### 调用链（直连聊天）

```
ConversationChatChannelController.chat()
  → WebhookVo 组装
  → LLMChannelFactory.createLLMChannel() / resolveMsgInputRoute()
  → SseEmitterServer.connect() 或异步路径
  → *Channel.chat()
  → SsePushService / LLM callback
```

### 关联文档

- [Channel-Design](../conversation/design/2024-09-03Channel-Design.md)
- [对话封装优化](../conversation/design/2026-03-03-conversation-对话封装优化方案.md)
- [Webhook 通道路由标记](../conversation/design/2026-06-26-webhook-resolved-channel-and-context-handoff-design.md)

### 规划项

- ⏸ `SseEmitterManager` 统一 Hub（升级方案 P2）
- ⏸ Conversation Orchestrator 编排层

---

## §3.2 sse — 流式推送

**包路径**：`com.nxin.chatbot.sse`（18 个 Java 文件）  
**实现状态**：✅ 已落地

### 职责

- 维护 SSE 长连接（直连、旁路、异步三类 Hub）。
- 订阅 Redis Topic，将 LLM 流式/回调消息推送到前端或下游。

### 核心类

| 类 | SSEChannel | 说明 |
|----|------------|------|
| `SseEmitterServer` | CHAT_BOT + BYPASS | 直连与旁路共用 Hub 逻辑 |
| `SseEmitterAsyncServer` | ASYNC | 异步回调专用 |
| `SseEmitterHub` | — | 连接建立、Redis 订阅、心跳 |
| `SsePushServiceImpl` | — | 统一推送门面（conversation 注入） |
| `SseChannelRegistry` | — | 通道注册与查找 |
| `SseMessageDispatchSupport` | — | 消息分发 |
| `LLMMessageListener` / `LLMMessageAsyncListener` | — | Redis 监听器 |
| `MsgSendServiceImpl` | — | 智农通等外部发送 |
| `SseWebController` | — | SSE 通道管理 API |

### SSEChannel 枚举

| id | 枚举 | 用途 |
|----|------|------|
| 0 | ZNT | 智农通消息通道 |
| 1 | CHAT_BOT | 直连 |
| 2 | BYPASS | 旁路 |
| 3 | ASYNC | 异步 |

### 主要 API

| 方法 | 路径 |
|------|------|
| GET | `/api/sse/v1/channels` |

### 代码事实

- **不存在** `SseEmitterBypassServer` 类；旁路由 `SseEmitterServer` + `SSEChannel.BYPASS` 区分。
- Redis Topic 前缀示例：`chat_bot_llm_sse_channel:`

### 关联文档

- [SSE 流式+异步回调](../sse/design/2025-12-16-sse-stream-async-callback-design.md)

---

## §3.3 llm — LLM 通道与回调

**包路径**：`com.nxin.chatbot.llm`（约 150 个 Java 文件，含子包）  
**实现状态**：✅ 通道路由与 11 通道均已落地

### 职责

- 定义 `LLMChannel` 接口与各 `*Channel` 实现。
- `LLMChannelFactory`：数字人解析、Bot 绑定、技能路由、通道实例化。
- OpenClaw / Kimi / FastChannel 等子包独立实现。
- LLM 异步回调处理（`LLMCallback`、各 Channel 的 callback 方法）。

### RoleType 与 Channel 映射

| RoleType | id | Channel 类 | 备注 |
|----------|-----|------------|------|
| ANSWER | 0 | AnswerChannel | |
| ANALYTIC | 1 | AnalyticChannel | @Deprecated |
| RASA | 2 | RasaChannel | @Deprecated |
| DIFY | 3 | DifyChannel | |
| KIMI | 4 | KimiChannel | |
| REPORT | 5 | ReportChannel | |
| ZXH2 | 6 | Zxh2Channel | gRPC |
| DOUBAO | 7 | DouBaoChannel | |
| OPENCLAW | 8 | OpenClawChannel | |
| CLAWAGENT | 9 | ClawAgentChannel | HTTP → ClawAgent |
| FAST_CHANNEL | 10 | FastChannel | |

### 路由（已落地）

`LLMChannelFactory.resolveMsgInputRoute()` 优先级：

1. 定时任务上下文  
2. ai_brain 绑定  
3. functionCode → 技能默认通道  
4. humanCode → 数字人默认通道  
5. channelId 显式指定  
6. 系统默认  

支撑类：`SkillChannelRouteSupport`、`SkillRouteEnrichmentSupport`、`ResolvedChannelSupport`、`ChannelReplyTimingSupport`

### 主要 API

| 路径 | Controller |
|------|------------|
| `/api/llm/v1/` | LLMController |
| `/api/openclaw/v1/gateway/callback` | OpenClawCallbackController |
| `/api/portal/v1/gateway/callback` | OpenClawCallbackController |
| `/api/kimi/v1/` | KimiClientController |

### OpenClaw 安全

- `OpenClawCallbackSecurityConfig`：IP CIDR 白名单 Filter ✅  
- `OpenClawCallbackController` L28–31：Controller 内 IP 校验 **已注释** ⚠️

### 关联文档

- [LLM 通道路由](../llm/design/2026-06-12-llm-channel-routing-design.md) — **已实施**
- [OpenClaw 对接](../llm/openclaw/2026-04-16-openclaw-通道对接设计方案.md)
- [快速问答通道](../llm/fastchannel/)

---

## §3.4 bot — Bot 通道配置

**包路径**：`com.nxin.chatbot.bot`（7 个 Java 文件）  
**实现状态**：✅ 已落地

### 职责

- 管理 LLM Bot 通道配置（`bot_channel` 表）：模型 endpoint、密钥引用、RoleType 绑定。
- 为 `LLMChannelFactory` 与数字人多通道提供 `BotChannel` 解析。

### 核心类

| 类 | 职责 |
|----|------|
| `BotChannel` | 实体 |
| `BotChannelService` / `BotChannelServiceImpl` | CRUD 与缓存 |
| `BotChannelController` | 管理端 API |

### 主要 API

| 路径 | 说明 |
|------|------|
| `/api/manage/v1/bot/channel/` | BotChannelController |

### 关联文档

- [多通道绑定](../digital/design/2026-06-11-digital-human-multi-channel-design.md)

---

## §3.5 digital — 数字人与技能

**包路径**：`com.nxin.chatbot.digital`（约 355 个 Java 文件）  
**实现状态**：✅ 核心能力已落地

### 职责

- 数字人 CRUD、门户展示、多通道绑定（`DigitalHumanChannelService`）。
- 技能/功能（function）、命令、知识关联、AI Brain、订阅、统计。
- Token 用量、回复耗时（ReplyTiming）采集与管理端查询。

### 子域结构

| 子包 | 内容 |
|------|------|
| `controller/` | 管理端 + 门户 Controller（20+） |
| `controller/function/` | 技能广场、创建、分类、绑定 |
| `controller/filing/` | 备案相关 |
| `service/` | DigitalHuman、Skill、Statistic 等 |
| `service/function/` | FunctionDetail、AIBrain、PortalCreate |
| `domain/` | 实体与 Param/VO |
| `dao/` + `resources/mapper/` | MyBatis |

### 主要 API

> **Canonical 表**：[digital/README.md](../digital/README.md) §3–§4（30+ Controller）。

| 路径前缀 | 说明 |
|----------|------|
| `/api/manage/v1/digital/` | 数字人管理 |
| `/api/manage/v1/reply-timing` | 回复耗时 |
| `/api/manage/v1/statistic/` | 统计 |
| `/api/manage/v1/digital/knowledge/` | 知识库管理 |
| `/api/portal/v1/digital/` | 门户数字人 |
| `/api/portal/v1/function/`、`/api/portal/v1/skill/` | 门户技能 |

### 关联文档

- [digital/](../digital/)
- [技能 function/](../digital/function/)
- [Token 统计](../digital/statistics/2026-06-22-token-usage-statistics-design.md)
- [ReplyTiming](../digital/statistics/2026-07-03-reply-timing-analysis-design.md)

---

## §3.6 schedule — 定时任务

**包路径**：`com.nxin.chatbot.schedule`（64 个 Java 文件）  
**实现状态**：✅ Redis ZSet 延迟队列 + Stream 就绪队列已落地

### 职责

- 定时任务定义、多执行人、数据集 Token（`ScheduleDatasetTokenService`）。
- 任务触发后通过会话/LLM 链路执行；与 `LLMChannelFactory` 路由集成。

### 核心类

| 类 | 职责 |
|----|------|
| `ScheduleTaskController` | 管理端任务 CRUD |
| `ScheduleTaskPortalController` | 门户任务 |
| `ScheduleTaskRecordController` | 执行记录 |
| `ScheduleTaskExecutor` | 执行器 |
| `ScheduleDelayQueueService` | ZSet 延迟 |
| `ScheduleReadyQueueService` | Stream/List 就绪队列 |

### 主要 API

> **Canonical 表**：[schedule/README.md](../schedule/README.md) §3；明细见 [schedule/api/](../schedule/api/)。

| 路径 | Controller |
|------|------------|
| `/api/manage/v1/schedule/task` | ScheduleTaskController |
| `/api/portal/v1/schedule/task` | ScheduleTaskPortalController |
| `/api/manage/v1/schedule/task-record` | ScheduleTaskRecordController |

### 关联文档

- [定时任务方案](../schedule/design/2026-04-15-schedule-task-design.md)
- [多执行人与 DatasetToken](../schedule/design/2026-06-18-定时任务多执行人与dataset-token升级方案.md)

---

## §3.7 engram — 记忆（Soul & Memory）

**包路径**：`com.nxin.chatbot.engram`（10 个 Java 文件）  
**实现状态**：📋 代码已存在，默认 **disabled**

### 职责

- Engram 记忆读写、与对话上下文集成（配置开关控制）。

### 核心类

- `EngramService` / `EngramServiceImpl`
- `EngramProperties`（enabled 默认 false）

### 关联文档

- [engram/](../engram/design/2026-06-29-soul-memory-integration-design.md)

---

## §3.8 knowledge/zsk — 知识库

**包路径**：`com.nxin.chatbot.knowledge`（约 10 个 Java 文件）  
**实现状态**：✅ 已落地

### 职责

- 知识库文档管理，与数字人 `KnowledgeManageController` 联动。
- 检索接口供 LLM/技能引用。

### 主要 API

| 路径 | Controller |
|------|------------|
| `/api/manage/v1/knowledge/` | KnowledgeManageController（digital 包） |

### 关联文档

- [knowledge/](../knowledge/)

---

## §3.9 channel/znt — 智农通通道推送

**包路径**：`com.nxin.chatbot.channel.znt`（10 个 Java 文件）  
**实现状态**：✅ 已落地

### 职责

- 智农通消息推送、OpenClaw 通道对接的 HTTP 出站。
- 与 `znt` 包、`MsgSendService` 协作。

### 核心类

- `ZntChannelPushController`
- `ZntChannelPushService`

### 主要 API

| 路径 | 说明 |
|------|------|
| `/api/znt/v1/` | 推送相关 |

### 关联文档

- [ZNT 终版设计](../channel/znt/2026-06-04-znt-openclaw-终版设计与运维手册.md)

---

## §3.10 sensitiveWord — 敏感词

**包路径**：`com.nxin.chatbot.sensitiveWord`（11 个 Java 文件）  
**实现状态**：✅ 已落地

### 职责

- 敏感词库 CRUD、DFA 匹配、对话前/后过滤。

### 核心类

- `SensitiveWordManageController`
- `SensitiveWordService` + DFA 工具类

### 主要 API

| 路径 | Controller |
|------|------------|
| `/api/manage/v1/sensitive-word/` | SensitiveWordManageController |

### 关联文档

- [sensitiveWord/](../sensitiveWord/)

---

## §3.11 clawagent — ClawAgent 客户端

**包路径**：`com.nxin.chatbot.clawagent`（2 个 Java 文件）  
**实现状态**：✅ core 侧 HTTP 客户端已落地；ClawAgent 模块独立部署

### 职责

- `ClawAgentChannel` 通过 HTTP 调用独立 `ClawAgent` 服务（未纳入 `settings.gradle`）。

### 关联文档

- [ClawAgent README](../../../ClawAgent/README.md)
- [Agent Host 设计](../../../ClawAgent/docs/2026-05-18-openclaw-parity-agent-host-design.md)

---

## §3.12 action — 业务 Action 技能

**主文档**：[action/README.md](../action/README.md)  
**包路径**：`com.nxin.chatbot.action`（49 个 Java 文件）  
**实现状态**：✅ 已落地

### 职责

- 对外暴露各领域业务 HTTP 技能，供数字人 function 或 LLM tool 调用。
- 领域：OA、猪联网(Zlw)、明厨(Mc)、猪小智(Zxz)、大数据(Dsj)、搜索、网关技能、异步 Action。

### Controller 与 API 前缀

| Controller | 路径前缀 |
|------------|----------|
| OaController | `/api/oa/v1/` |
| ZlwController | `/api/zlw/v1/` |
| McController | `/api/mc/v1/` |
| ZxzController | `/api/zxz/v1/` |
| DsjController | `/api/dsj/v1/` |
| SearchController | `/api/search/v1/` |
| GatewaySkillController | `/api/gatewaySkill/v1/` |
| EchartsController | `/api/echarts/v1/` |
| AsyncActionController | `/api/portal/action/v1/` |

### 调用链

```
数字人 function / LLM tool
  → HTTP 调用 action Controller
  → 领域 Service → 外部系统 API
  → 结果回写会话或 SSE
```

---

## §3.13 echarts — 图表生成

**包路径**：`com.nxin.chatbot.echarts`（14 个 Java 文件）  
**实现状态**：✅ 已落地（与 action 包 EchartsController 配合）

### 职责

- 根据数据生成 ECharts 配置 JSON，供前端渲染。

### 核心类

- `EchartsService` / 模板与数据组装

### API

- `/api/echarts/v1/generate/chart` 等（见 `EchartsController`）

---

## §3.14 rasa — Rasa NLU 集成

**包路径**：`com.nxin.chatbot.rasa`（10 个 Java 文件）  
**实现状态**：📋 `RasaChannel` 仍注册但类级 @Deprecated

### 职责

- `WebhookVo` 定义（对话入口 DTO）。
- Rasa webhook 调用封装。

### 核心类

- `RasaChannel`（llm 包）
- `WebhookVo`、`RasaService`

---

## §3.15 dify — Dify 集成

**包路径**：`com.nxin.chatbot.dify`（6 个 Java 文件）  
**实现状态**：✅ 已落地

### 职责

- Dify 应用 API 调用，由 `DifyChannel` 统一入口。

---

## §3.16 mall — 商城独立认证

**包路径**：`com.nxin.chatbot.mall`（5 个 Java 文件）  
**实现状态**：✅ 已落地

### 职责

- 商城用户（ExUser）独立登录与鉴权，与会话主 CAS 链路分离。

### 主要 API

- `ExUserController` — `/api/mall/v1/` 或门户路径（见源码）

### 关联文档

- [mall/](../mall/)

---

## §3.17 common — 公共基础设施

**包路径**：`com.nxin.chatbot.common`（约 126 个 Java 文件）  
**实现状态**：✅ 已落地

### 子包职责

| 子包 | 职责 |
|------|------|
| `redis/` | RedisCache、Redisson、FastJSON2 序列化 |
| `config/` | MyBatis、线程池、Apollo、安全等 Spring 配置 |
| `constants/` | Redis key、业务常量 |
| `utils/` | 字符串、日期、HTTP、JWT 等 |
| `security/` | 鉴权、过滤器 |
| `elasticsearch/` | ES 6.5.1 REST 客户端封装 |
| `upload/` | 文件上传 OSS/本地 |
| `base/` | BaseController、统一响应 |
| `job/` | Job Center 客户端封装（见 job 包） |

### 关键配置类

- `RedisConfig`、`MyBatisConfig`、`ThreadPoolConfig`
- `OpenClawCallbackSecurityConfig`

---

## §3.18 system — 系统管理

**包路径**：`com.nxin.chatbot.system`（33 个 Java 文件）  
**实现状态**：✅ 已落地（若依衍生）

### 职责

- 登录（CAS）、用户/角色/菜单/字典、缓存管理、操作日志。

### 主要 API

| Controller | 路径 |
|------------|------|
| SysLoginController | `/api/manage/v1/login` 等 |
| SysUserController | 用户管理 |
| SysMenuController | 菜单 |
| SysDictController | 字典 |
| SysCacheController | 缓存 |

---

## §3.19 label — 反馈标签

**包路径**：`com.nxin.chatbot.label`（15 个 Java 文件）  
**实现状态**：✅ 已落地

### 职责

- 用户反馈标签、分类，供对话质量分析。

### 主要 API

- `/api/manage/v1/label/` — LabelManageController

---

## §3.20 business — 业务对象

**包路径**：`com.nxin.chatbot.business`（10 个 Java 文件）  
**实现状态**：✅ 已落地

### 职责

- 通用业务对象（Business）配置，供数字人或技能引用。

---

## §3.21 user — 用户配置

**包路径**：`com.nxin.chatbot.user`（10 个 Java 文件）  
**实现状态**：✅ 已落地

### 职责

- 用户级配置、管理端用户扩展。

### 主要 API

- `UserManageController`、`UserConfigPortalController`

---

## §3.22 es — Elasticsearch

**包路径**：`com.nxin.chatbot.es`（6 个 Java 文件）  
**实现状态**：✅ 已落地（ES 6.5.1）

### 职责

- 对话/内容检索索引读写，封装于 `common/elasticsearch`。

---

## §3.23 openplat — 开放平台

**包路径**：`com.nxin.chatbot.openplat`（6 个 Java 文件）  
**实现状态**：✅ 已落地

### 职责

- ChatGLM、开放平台 API 代理。

---

## §3.24 message — 消息发送

**包路径**：`com.nxin.chatbot.message`（2 个 Java 文件）  
**实现状态**：✅ 已落地

### 职责

- 通用消息发送抽象，与 SSE/ZNT 配合。

---

## §3.25 file / upload — 文件

**包路径**：`com.nxin.chatbot.file` + `common/upload`  
**实现状态**：✅ 已落地

### 职责

- 上传文件元数据、OSS 存储。

### 主要 API

- `UploadFileInfoController` — `/api/manage/v1/file/` 等

---

## §3.26 aliyun/nls — 语音

**包路径**：`com.nxin.chatbot.aliyun.nls`（3 个 Java 文件）  
**实现状态**：✅ 已落地

### 职责

- 阿里云 NLS Token 签发，供多模态语音客户端使用。

### 主要 API

- `TokenController` — `/api/v1/alibaba/nls/{accessKeyID}/access/token`

---

## §3.27 znt — 智农通集成

**包路径**：`com.nxin.chatbot.znt`（3 个 Java 文件）  
**实现状态**：✅ 已落地

### 职责

- 智农通消息协议、与 `channel.znt` 协作。

---

## §3.28 job — 分布式任务

**包路径**：`com.nxin.chatbot.job`（2 个 Java 文件）  
**实现状态**：✅ 已落地

### 职责

- nxin job-center-client 接入，与 `schedule` 包业务任务互补。

---

## §3.29 dophin — Dolphin 集成

**包路径**：`com.nxin.chatbot.dophin`（6 个 Java 文件）  
**实现状态**：✅ 已落地

### 职责

- Dolphin 调度/数据平台相关 HTTP 集成（具体业务见 Service 实现）。

---

## §3.30 :common Gradle 模块

**路径**：`common/src/main/java/com/nxin/common/`  
**实现状态**：✅ 已落地

### 职责

- 跨模块共享常量与枚举：`HttpStatus`、`BusinessType`、`DataSourceType` 等。
- **无** Spring 业务逻辑；被 `:core` 依赖。

---

## 4. 跨模块关键链路

### 4.1 用户发消息（直连 SSE）

```mermaid
sequenceDiagram
    participant C as ConversationChatChannelController
    participant F as LLMChannelFactory
    participant S as SseEmitterServer
    participant L as *Channel
    participant P as SsePushService

    C->>F: createLLMChannel(WebhookVo)
    F->>F: resolveMsgInputRoute()
    C->>S: connect(WebhookVo)
    S->>L: chat(stream)
    L-->>P: Redis topic / callback
    P-->>S: push events
    S-->>C: SSE to client
```

### 4.2 定时任务触发

```
ScheduleTaskExecutor
  → 构造 WebhookVo（含 schedule 上下文）
  → LLMChannelFactory（路由 reason = SCHEDULE）
  → 对应 Channel
  → 结果写入 ScheduleTaskRecord
```

---

## 5. 规划项汇总（源码中尚未实现）

| 项 | 来源 | 状态 |
|----|------|------|
| SseEmitterManager 统一 Hub | 升级方案 P2 | ⏸ |
| Conversation Orchestrator | 升级方案 P2 | ⏸ |
| Webhook Phase 2/3 上下文转递 | 2026-06-26 设计 | ⏸ |
| ReplyTiming Phase 2 | 统计设计 | ⏸ |
| Channel SPI 插件化 | 升级方案 P3 | ⏸ |
| Engram 生产默认开启 | 配置项 | 📋 disabled |
| OpenClaw Controller IP 校验 | 安全 | ⚠️ 注释待恢复 |
| Deprecated Channel 下线 | Analytic/Rasa | 📋 |

---

## 6. 修订记录

| 版本 | 日期 | 说明 |
|------|------|------|
| v1.0 | 2026-07-06 | 初版：30 包源码梳理 |
