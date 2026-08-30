# 代码与文档一致性基线

**日期**：2026-07-06  
**用途**：以当前仓库 **源码与配置** 为准，校正各设计/分析文档中的过时表述。后续文档修订须先对照本文。  
**核对方式**：静态阅读 `build.gradle`、`settings.gradle`、`core/src/main/java/**` 及 `application.yml`（非运行时 Apollo 覆盖值）。

---

## 1. 构建与模块

| 项 | 代码事实 | 常见文档误写 |
|----|----------|--------------|
| `settings.gradle` | 仅 `include 'common'`、`include 'core'` | 写 ClawAgent 已纳入 Gradle |
| ClawAgent | 仓库并列目录，**未**写入 settings；core 经 HTTP 调用 | 写为多模块 Gradle 子工程 |
| Spring Boot | **3.5.9**（根 `build.gradle` plugins） | 3.1.7 |
| JDK | **21** | — |
| Gradle Wrapper | **8.5**（`gradle/wrapper/gradle-wrapper.properties`） | 与 Docker 镜像版本混淆 |
| Docker 构建镜像 | **gradle:8.10.2-jdk21**（`Dockerfile`） | 写 wrapper 即 8.10.2 |
| 主应用打包 | `:core` 使用 `war` 插件 + `bootJar` | 仅 WAR 或仅 JAR |
| 主类 | `com.nxin.chatbot.ChatServiceApplication` | — |

---

## 2. 核心依赖版本（`:core`）

| 依赖 | 版本 | 备注 |
|------|------|------|
| MyBatis Spring Boot | 3.0.3 | |
| tk.mybatis | 2.1.5 | |
| Redisson | **3.30.0** | 已升级 |
| SpringDoc OpenAPI | **2.6.0** | 非 2.3.0 |
| Elasticsearch REST Client | 6.5.1 | 仍保留 HttpClient 4 |
| HttpClient 4 | 4.5.13 | ES 专用 |
| HttpClient 5 | 5.3.1 | 主 HTTP 栈 |
| gRPC | 1.69.0 | 猪小慧 ZXH2 |
| FastJSON2 | 2.0.45 | FastJSON 1.x 已移除 |
| Apollo Client | 2.1.0 | |
| Guava | 20.0 | 仍较旧 |
| Zookeeper | 3.4.10 | Job Center |
| Hutool | 5.8.25 | |
| RxJava | **3.1.8** | 非 RxJava2 |
| javax.xml.bind:jaxb-api | **2.3.1 仍存在**（`core/build.gradle:146`） | 文档写已完全移除 |

---

## 3. LLM 通道（`llm/service/channel/`）

| 类 | RoleType | 代码状态 | Factory 注册 |
|----|----------|----------|--------------|
| `AnswerChannel` | ANSWER | 活跃 | ✅ |
| `AnalyticChannel` | ANALYTIC | 类级 `@Deprecated` | ✅ 仍注册 |
| `RasaChannel` | RASA | 类级 `@Deprecated` | ✅ 仍注册 |
| `DifyChannel` | DIFY | 活跃 | ✅ |
| `KimiChannel` | KIMI | 活跃 | ✅ |
| `ReportChannel` | REPORT | 活跃 | ✅ |
| `Zxh2Channel` | ZXH2 | 活跃 | ✅ |
| `DouBaoChannel` | DOUBAO | 活跃 | ✅ |
| `OpenClawChannel` | OPENCLAW | 活跃 | ✅ |
| `ClawAgentChannel` | CLAWAGENT | 活跃 | ✅ |
| `FastChannel` | FAST_CHANNEL (10) | 活跃 | ✅ |

**通道路由**（`LLMChannelFactory.resolveMsgInputRoute`）：**已落地**。

- 主链：定时任务 → ai_brain → functionCode → humanCode → channelId → 默认
- 支撑类：`SkillChannelRouteSupport`、`SkillRouteEnrichmentSupport`、`ResolvedChannelSupport`
- 单测：`LLMChannelFactoryChannelRoutingTest`
- 数字人多通道：`DigitalHumanChannelService.resolveDefaultBotId` + `applyRouteConfig`

设计文档 `2026-06-12-llm-channel-routing-design.md` 状态应为 **已实施**，非「待研发」。

---

## 4. 对话与 SSE

### 4.1 Controller 收敛（2026-03-03）

| 项 | 代码事实 |
|----|----------|
| `ExConversationChatChannelController` | **已删除** |
| `ExChatMessageChatChannelController` | **已删除** |
| `ConversationChatChannelController` | 双路径 `/api/con/chat/v1/` + `/api/ex/chat/v1/` |
| `ChatMessageChatChannelController` | 双路径 `/api/con/v1/message/channel/` + `/api/ex/v1/message/channel/` |
| `PortalChatMessageChatChannelController` | **仍存在**（与 CAS/商城消息管理部分重叠，未合并） |

### 4.2 SSE 组件

| 类 | 职责 | 是否存在 |
|----|------|----------|
| `SseEmitterServer` | CHAT_BOT + **BYPASS** 连接池 | ✅ |
| `SseEmitterAsyncServer` | ASYNC 连接池 | ✅ |
| `SseEmitterBypassServer` | — | **❌ 不存在**（文档误写） |
| `SsePushService` / `SsePushServiceImpl` | 统一推送出口 | ✅ 2026-03-03 |
| `SseChannelRegistry` | 按 `SSEChannel` 映射 emitter 与 topic | ✅ |
| `SseMessageDispatchSupport` | 消息分派支撑 | ✅ |
| `SseEmitterManager` | — | **❌ 未实现**（升级方案中为规划项） |

**BYPASS 通道**：使用 `SSEChannel.BYPASS`，emitter 存于 `SseEmitterServer.onlineUserEmitters`（经 `SseChannelRegistry` 与 CHAT_BOT 共用 Server）。

### 4.3 待排期项（Conversation 优化方案阶段 3）

- `ConversationIdGenerator`、`QuestionBuilder`、`SensitiveReplyOrchestrator`、`ConversationOrchestrator` — **均未实现**

---

## 5. 定时任务（`schedule/`）

| 能力 | 代码事实 |
|------|----------|
| 多执行人表 `schedule_task_executor` | ✅ DAO/Service/Impl 已实现 |
| `ScheduleExecutorService` | ✅ |
| 动态 dataset-token | ✅ `ScheduleDatasetTokenService` + `ScheduleDatasetTokenServiceImpl` |
| Worker 注入 token | ✅ `AgentTaskHandler` 调用 `resolveForInstance` |
| 单测 | ✅ `AgentTaskHandlerTest` |

设计文档 `2026-06-18-定时任务多执行人与dataset-token升级方案.md` v1.4 修订记录含开发落地说明，状态应为 **已实施（Apollo 开关灰度）**。

---

## 6. Engram Soul/Memory（`engram/`）

| 项 | 代码事实 |
|----|----------|
| 包结构 | `config/client/service/support/domain` 共 15 个 Java 文件 |
| 默认开关 | `application.yml` → `chatbot.engram.enabled: false` |
| ZXH2 集成 | ✅ `Zxh2Channel` 调用 `prepareTurn` |
| OpenClaw 集成 | ✅ `OpenClawServiceImpl` 调用 `prepareTurn` |
| 写侧 | ✅ `ChatMessageServiceImpl` 入库后 `completeTurn`（AI 大脑路径） |
| 单测 | ✅ `EngramMemoryOrchestratorTest` 等 |

设计文档状态：**已落地（默认 disabled，生产 Apollo 开启）**。

---

## 7. 回复耗时（Reply Timing）

| 项 | 代码事实 |
|----|----------|
| 表 | `chat_message_reply_timing`（SQL：`docs/sql/sqlupdate/2026/2026-07-03-chat-message-reply-timing.sql`） |
| 落库 | `ReplyTimingRecorderImpl` |
| SSE 统计 | `ChannelReplyTimingSupport`（经 `SsePushServiceImpl` 回调） |
| 入口打点 | `ReplyTimingIngressSupport` |
| 管理端 API | `ReplyTimingManageController` |
| 超时清理 Job | `ReplyTimingTimeoutJob` |
| Phase 2 | ZNT 同步 HTTP（AnswerChannel 等）— **未覆盖** |

---

## 8. OpenClaw

| 项 | 代码事实 |
|----|----------|
| 回调路径 | `POST /api/openclaw/v1/gateway/callback` 与 `/api/portal/v1/gateway/callback` |
| IP 白名单 | `OpenClawCallbackSecurityConfig` **已实现**；Controller 内校验 **被注释**（L28-31） |
| 配置键 | `openclaw.callback.ip-whitelist.enabled` / `.cidrs` |

---

## 9. Webhook 通道标记

| Phase | 代码事实 |
|-------|----------|
| Phase 1 | ✅ `ResolvedChannelSupport`、`WebhookVo.resolvedBotId/channelRouteReason` |
| Phase 2/3 | ⏸ 上下文转递、摘要压缩 — **未启动** |

文档 `2026-06-26-webhook-resolved-channel-and-context-handoff-design.md` 状态表述 **正确**。

---

## 10. Controller 数量

`core/src/main/java/**/*Controller.java`：**约 88 个**（含 `test` 包内 `TestController`）。文档写「约 90 个」可接受。

---

## 11. 文档修订索引

| 文档 | 修订动作 |
|------|----------|
| `docs/README.md` | **新增** SDD 总导航 |
| `docs/sdd/architecture/sdd-spec.md` | SDD 规范（正文） |
| `docs/sdd/` | 30 包 README 全覆盖 |
| `docs/sql/sqlupdate/` | 增量 SQL（`YYYY/YYYY-MM-DD-topic.sql`） |
| `docs/sdd/architecture/doc-audit.md` | 文档审计 v1.0 |
| `docs/sql/schema/` | 库表快照 |
| `docs/项目设计文档.md` | v1.3：链接更新至 sdd/ |
| `docs/sdd/architecture/upgrade-roadmap.md` | v1.2 升级方案 |
| `docs/sdd/architecture/module-implementation.md` | 各包实现说明 |
| `docs/sdd/archive/` | 历史、快照、agent-workflow |

**SDD 策略**：每包 `README.md` 为 canonical 主文档；`design/` 存专项设计；过时文档入 `archive/`。

---

## 12. 修订记录

| 版本 | 日期 | 说明 |
|------|------|------|
| v1.0 | 2026-07-06 | 初版：对照源码建立基线 |
| v1.1 | 2026-07-06 | 同步升级方案 v1.2 索引 |
| v1.2 | 2026-07-06 | 新增模块索引与源码实现说明 |
| v1.3 | 2026-07-06 | SDD 目录重组：docs/sdd/ 与 Java 包 1:1 |
| v1.4 | 2026-07-06 | 30 包 README 全覆盖；sdd-spec；SQL 统一 |
