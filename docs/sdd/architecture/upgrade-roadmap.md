# Chatbot-Service 整体架构优化升级方案

**日期**：2026-07-06  
**版本**：v1.2（2026-07-06 二次分析修订）  
**状态**：评审稿  
**范围**：`agenticorcha-console-service`（`:common`、`:core`、`:ClawAgent`）及关联前端（`nxin-manage-back-ui`、`nxin-home`）  
**代码事实基线**：[code-baseline.md](./code-baseline.md)（文档修订须先对照）  
**模块导航**：[../README.md](../README.md) | [module-implementation.md](./module-implementation.md) | [sdd-spec.md](./sdd-spec.md)  
**关联文档**：

- [项目设计文档](../../项目设计文档.md)
- [SpringBoot 升级方案](../archive/legacy/SpringBoot-3.1.7-to-3.5.9-升级方案.md)（已完成）
- [Conversation SDD](../conversation/README.md)
- [ClawAgent README](../../../ClawAgent/README.md)

---

## 目录

1. [执行摘要](#1-执行摘要)
   - [1.4 总体判断](#14-总体判断)
   - [1.5 已落地能力清单](#15-已落地能力清单)
   - [1.6 模块成熟度矩阵](#16-模块成熟度矩阵)
   - [1.7 推荐实施顺序（Top 8）](#17-推荐实施顺序top-8)
2. [现状架构与功能全景](#2-现状架构与功能全景)
3. [技术债与痛点清单](#3-技术债与痛点清单)
4. [整体升级愿景与目标架构](#4-整体升级愿景与目标架构)
5. [分阶段路线图](#5-分阶段路线图)
6. [模块逐项升级方案](#6-模块逐项升级方案)
7. [前端生态升级方案](#7-前端生态升级方案)
8. [基础设施与依赖升级](#8-基础设施与依赖升级)
9. [风险矩阵与回滚策略](#9-风险矩阵与回滚策略)
10. [验收标准与测试矩阵](#10-验收标准与测试矩阵)
11. [附录：文档索引与 Deprecated 清理清单](#11-附录文档索引与-deprecated-清理清单)

---

## 1. 执行摘要

### 1.1 项目定位

`agenticorcha-console-service` 是农信业务的 **数字人 / 大模型对话中台**，承担：

- 数字人、技能、知识库、通道的 **配置管理**（管理端 `/api/manage/v1`）
- 用户侧 **门户能力**（`/api/portal/v1`）
- 多 LLM/Agent **通道路由与流式对话**（`/api/con/*` + SSE）
- OpenClaw、ClawAgent、Dify、Rasa、猪小慧等 **外部运行时对接**
- 定时任务、Soul/Memory、智农通推送等 **扩展能力**

### 1.2 升级核心诉求

| 维度 | 现状 | 目标 |
|------|------|------|
| **架构** | `:core` 单体巨石，ClawAgent 未纳入 Gradle | 内核收敛 + Agent 平台分层 + 模块边界清晰 |
| **代码质量** | Controller 部分已收敛；SSE 两 Server + `SsePushService` 已统一推送 | Orchestrator、`SseEmitterManager`、Listener 策略化 |
| **Agent 能力** | OpenClaw（Node）+ ClawAgent（Java）双轨 | 契约统一，长期收敛为 Java Agent Host |
| **可观测性** | 回复耗时 Phase 1 已落地，Trace 缺失 | 全链路 Trace + SLA 指标 + Token/耗时统一口径 |
| **技术债** | ES 6.5、HC4/HC5 双栈、多处 @Deprecated | 分阶段清理，安全加固 |
| **前端** | manage-back-ui Vue3；nxin-home 仍 Vue2 + Open RPC | REST 统一，门户渐进现代化 |

### 1.4 总体判断

> **能力已厚、内核待瘦**：业务侧（通道路由、多通道数字人、定时任务、ReplyTiming、Engram）已大量落地；升级重心从「补功能」转向 **内核收敛 + 清债 + 安全/可观测补全**。

```mermaid
flowchart LR
    subgraph done [已具备的生产能力]
        R[LLM 通道路由]
        M[多通道数字人]
        S[定时任务多执行人+动态Token]
        T[ReplyTiming Phase1]
        E[Engram 代码集成]
        P[SsePushService 统一推送]
    end

    subgraph gap [架构升级主战场]
        O[ConversationOrchestrator]
        M2[SseEmitterManager]
        SPI[Channel SPI]
        CI[ClawAgent Gradle/CI]
        SEC[OpenClaw IP 白名单]
    end

    done --> gap
```

**阶段定位**：P0 基线可结案；当前应聚焦 **P1 安全与债清理**，并行启动 **P2 内核收敛**（SSE Manager → Conversation 编排）。

### 1.5 已落地能力清单

以下能力 **代码已实现**（2026-07-06 核对），升级方案后续章节中的「待做项」不包含这些（仅列运维灰度或演进项）：

| 能力 | 关键实现 | 备注 |
|------|----------|------|
| Spring Boot 3.5.9 + JDK 21 | 根 `build.gradle` | P0 基线 ✅ |
| LLM 通道路由 | `LLMChannelFactory.resolveMsgInputRoute`、`SkillChannelRouteSupport` | 单测 `LLMChannelFactoryChannelRoutingTest` |
| 数字人多通道绑定 | `digital_human_channel`、`applyRouteConfig` | 2026-06-11 |
| Webhook 通道标记 Phase 1 | `ResolvedChannelSupport`、`resolvedBotId` | Phase 2/3 未启动 |
| SSE 推送统一出口 | `SsePushServiceImpl` | 2026-03-03 |
| Conversation Controller 收敛 | 双路径 con/ex，Ex Controller 已删 | 阶段 3 待排期 |
| 定时任务多执行人 | `schedule_task_executor`、`ScheduleExecutorService` | |
| 动态 dataset-token | `ScheduleDatasetTokenService`、`AgentTaskHandler` | 生产 Apollo 灰度 |
| Engram Soul/Memory | `EngramMemoryOrchestrator` 等 15 类 | 默认 `enabled=false` |
| ReplyTiming Phase 1 | `chat_message_reply_timing`、`ReplyTimingManageController` | 含管理端 |
| Token 消耗统计 | 2026-06-22 设计 | |
| OpenClaw / ClawAgent / FastChannel | 各 `*Channel` | 11 个通道实现 |

### 1.6 模块成熟度矩阵

| 模块 | 业务完成度 | 架构完成度 | 主要缺口 |
|------|-----------|-----------|----------|
| LLM 路由 | ★★★★★ | ★★★☆☆ | Factory 硬编码，无 Channel SPI |
| 数字人多通道 | ★★★★★ | ★★★★☆ | 管理端废弃 human_id 选路 UI |
| SSE 推送 | ★★★★☆ | ★★★☆☆ | 两 Server + 多套 Listener，无 Manager |
| Conversation | ★★★★☆ | ★★☆☆☆ | 无 Orchestrator，Service 逻辑分散 |
| 定时任务 | ★★★★★ | ★★★★☆ | 生产 dataset-token 灰度、监控 Dashboard |
| ReplyTiming | ★★★★☆ | ★★★★☆ | Phase 2 ZNT；孤儿 SQL 执行验证 |
| Engram | ★★★★☆ | ★★★★☆ | 生产按 humanCode 灰度开启 |
| OpenClaw | ★★★★☆ | ★★★☆☆ | **回调 IP 校验被注释** |
| ClawAgent | ★★★☆☆ | ★★☆☆☆ | 未纳入 Gradle/CI |
| nxin-home | ★★★☆☆ | ★★☆☆☆ | Open RPC / REST / SSE 三轨 |
| ES 基础设施 | ★★★☆☆ | ★★☆☆☆ | ES 6.5 + HC4/HC5 双栈 |

### 1.7 推荐实施顺序（Top 8）

> ✅ = 已落地（见 §1.5）；⏳ = 待做或部分落地。原 Top 10 中已落地项（路由、定时任务）移出本列表。

| 序 | 任务 | 阶段 | 状态 | 工期估 |
|----|------|------|------|--------|
| 1 | OpenClaw 回调 IP 白名单恢复 | P1 安全 | ⏳ | 0.5–1d |
| 2 | ClawAgent 纳入 `settings.gradle` + CI | P1 工程 | ⏳ | 1d |
| 3 | ReplyTiming 孤儿清理 SQL 执行 + `ReplyTimingTimeoutJob` 验证 | P1 质量 | ⏳ | 1d |
| 4 | Deprecated 类清理（ZSK、AsyncLLM 等） | P1 债 | ⏳ | 2d |
| 5 | `SseEmitterManager`（两 Server 收敛） | P2 内核 | ⏳ | 3–5d |
| 6 | Conversation 公共组件 + `ConversationOrchestrator` 灰度 | P2 内核 | ⏳ | 5d |
| 7 | ReplyTiming Phase 2（ZNT 同步 HTTP） | P4 可观测 | ⏳ | 3d |
| 8 | ES 6.5 升级 / 迁移 ZSK POC | P1 基础设施 | ⏳ | 调研+POC |

**P2 内核收敛推荐顺序**：`SseEmitterManager` → Conversation 阶段 3 小步抽取 → `ConversationOrchestrator` 骨架（Apollo 灰度）→ Listener 策略化。**Channel SPI 建议放到 P3**，避免与 SSE/Conversation 同时大改。

**已从 Top 列表移除（已落地）**：LLM 通道路由全面实施；定时任务多执行人 + 动态 dataset-token。

---

## 2. 现状架构与功能全景

### 2.1 生态拓扑

```mermaid
flowchart TB
    subgraph clients [客户端层]
        BMS[nxin-manage-back-ui<br/>Vue3 管理后台]
        HOME[nxin-home<br/>Vue2 用户门户]
        ZNT[智农通 APP]
        H5[H5 嵌入页]
    end

    subgraph gateway [接入层]
        CAS[CAS SSO]
        OPEN[Open 平台 RPC<br/>nxin.chatbot.*]
        SSEGW[SSE 网关 sse.*]
    end

    subgraph core [agenticorcha-console-service :core]
        CON[conversation<br/>对话入口]
        LLM[llm<br/>通道工厂 12+ 通道]
        DIG[digital<br/>数字人/技能/知识库]
        SCH[schedule<br/>Redis ZSet+Stream]
        SSE[sse<br/>流式推送 Hub]
        ENG[engram<br/>Soul/Memory]
    end

    subgraph agents [Agent 运行时]
        OC[OpenClaw Gateway]
        CA[ClawAgent 独立模块]
    end

    subgraph infra [基础设施]
        MySQL[(MySQL 8 + MyBatis)]
        Redis[(Redis/Redisson)]
        ES[(Elasticsearch 6.5.1)]
        Apollo[Apollo 配置中心]
    end

    BMS -->|VITE_APP_BASE_API<br/>/api/manage/v1| core
    HOME -->|VUE_APP_CHATAPI<br/>/api/portal/v1| core
    HOME -->|VUE_APP_OPEN<br/>Open RPC| OPEN --> core
    HOME -->|VUE_APP_SSE<br/>/api/con/*/webhook| SSEGW --> core
    ZNT --> core
    CON --> LLM
    LLM --> OC & CA
    LLM --> Dify & Rasa & Kimi & ZXH
    core --> MySQL & Redis & ES & Apollo
```

### 2.2 Gradle 模块结构

| 模块 | Gradle 纳入 | 主类 / 入口 | 职责 | 依赖关系 |
|------|-------------|-------------|------|----------|
| **`:common`** | ✅ | — | `SysResult`、`PageInfo`、HTTP 工具、枚举 | 无项目内依赖 |
| **`:core`** | ✅ | `ChatServiceApplication` | 全部业务逻辑，WAR/JAR 双形态 | `implementation project(':common')` |
| **`:ClawAgent`** | ❌ 未写入 `settings.gradle` | `ClawAgentApplication` | Java 同构 Agent 主机，多租户 | **零依赖** common/core |

**构建命令**：

```bash
./gradlew build              # common + core
./gradlew :core:bootRun      # 主应用
./gradlew :ClawAgent:bootRun # 需手动 include 或独立构建
```

**技术栈（当前实际）**：

| 组件 | 版本 |
|------|------|
| JDK | 21 |
| Gradle Wrapper | **8.5**（本地 `./gradlew`） |
| Docker 构建 Gradle | **8.10.2-jdk21**（`Dockerfile` 构建阶段） |
| Spring Boot | 3.5.9 |
| SpringDoc OpenAPI | **2.6.0** |
| MyBatis + tk.mybatis | 3.0.3 / 2.1.5 |
| Redisson | 3.30.0 |
| Elasticsearch REST Client | 6.5.1 |
| Apollo Client | 2.1.0 |
| gRPC | 1.69.0 |
| FastJSON2 | 2.0.45 |
| Log4j2 | （排除 Logback） |

### 2.3 Core 包布局与 API 前缀

| 包 | 职责 | 关键类 | API 前缀 |
|----|------|--------|----------|
| `conversation/` | Webhook、SSE、Bypass、会话分组 | `ConversationController`、`ConversationServiceImpl` | `/api/con/v1/`、`/api/con/chat/v1/` |
| `llm/` | 通道工厂、回调、各模型实现 | `LLMChannelFactory`、`AbstractChannel`、11 个 `*Channel` | 内部 |
| `llm/openclaw/` | OpenClaw Gateway、回调、技能部署 | `OpenClawCallbackController`、`OpenClawGatewayService` | `/api/openclaw/v1` |
| `clawagent/` | core 侧 ClawAgent HTTP 客户端 | `ClawAgentServiceImpl`、`ClawAgentRunClient` | 内部 |
| `digital/` | 数字人 CRUD、技能、知识库、回复耗时 | `DigitalHumanManageController`、`ReplyTimingManageController` | `/api/manage/v1/digital/*`、`/api/portal/v1/*` |
| `bot/` | LLM 模型通道配置 | `BotChannelController` | `/api/manage/v1/bot/channel/*` |
| `schedule/` | Redis ZSet 延迟 + Stream 就绪队列 | `ScheduleTaskServiceImpl`、`DelayedScanJob` | `/api/manage/v1/schedule/*` |
| `sse/` | SSE Hub、跨节点 Pub/Sub | `SseEmitterHub`、`SsePushServiceImpl` | `/api/sse/v1/` |
| `engram/` | Engram Soul/Memory 召回与 turn 同步 | `EngramMemoryOrchestrator`、`EngramClient` | 可选开关 |
| `knowledge/zsk/` | 外部 ZSK 知识库检索注入 | `ZskKnowledgeRetrieveService` | 内部 |
| `channel/znt/` | 智农通主动推送 | `ZntChannelPushController` | `/api/channel/znt/v1/` |
| `action/` | 业务线 Action 技能 | `OaController`、`ZlwController` 等 | `/api/{业务线}/v1/` |
| `sensitiveWord/` | 敏感词过滤与管理 | `SensitiveWordServiceImpl` | `/api/manage/v1/sensitive-word/*` |
| `system/` | CAS 登录、菜单、字典 | `SysLoginController` | `/api/system/v1/` |
| `rasa/`、`dify/`、`kimi/` | 第三方对话服务 | 各 Controller | `/api/rasa/v1/`、`/dify/`、`/api/kimi/v1/` |
| `es/` | Elasticsearch 文档搜索 | `SysEsController` | `/api/es/v1/` |
| `common/` | Redis、JWT、Apollo、拦截器 | `RedisConfig`、`RedissonConfig` | — |

**对话主链路**：

```
HTTP Webhook
  → Conversation*Controller（认证：CAS / Mall / Portal）
  → ConversationServiceImpl（敏感词、questionId 生成）
  → LLMChannelFactory.createLLMChannel（数字人 + 技能 + 入口路由）
  → *Channel.chatAsync
  → SsePushService.push（直连 emitter / Redis Pub/Sub）
  → ChannelReplyTimingSupport（耗时落库 + 日志）
  → 异步回调（OpenClaw / ClawAgent / LLM callback）
```

### 2.4 前端分工

| 项目 | 技术栈 | 对接 agenticorcha-console-service | 核心职责 |
|------|--------|----------------------|----------|
| **nxin-manage-back-ui** | Vue 3 + TS + Vite 4 | 直连 `chatapi.*` → `/api/manage/v1` | 数字人/通道/技能/知识库/敏感词/回复耗时统计 |
| **nxin-home** | Vue 2 + Vue CLI 3 | Open RPC + `/api/portal/v1` + SSE | AI 平台、AI 大脑、流式对话、任务中心 |

**manage-back-ui 数字人 API 域**（`src/api/digital/`）：`human.ts`、`botchannel.ts`、`skill.ts`、`knowledge.ts`、`replyTiming.ts`、`sensitiveWord.ts` 等。

**nxin-home 三通道并存**：

1. Open RPC：`nxin.chatbot.*` → `VUE_APP_OPEN`
2. REST：`/api/portal/v1/*` → `VUE_APP_CHATAPI`
3. SSE 流式：`/api/con/chat/v1/webhooks/rest/webhook` → `VUE_APP_SSE`

### 2.5 ClawAgent 模块现状

独立 Spring Boot 3.5.9 应用，设计对齐 OpenClaw Agent Host（路线 B · v2）：

- **多租户**：System / Tenant / User 三层分级宪法
- **数据**：MySQL 8 + Flyway（37+ 表）+ MyBatis-Plus
- **运行时**：虚拟线程 + Striped 锁、Redis Streams 事件总线
- **Skill**：OpenClaw 字节级 `<available_skills>` XML 对齐
- **进度**：P0–P11 骨架已实现（见 `ClawAgent/docs/2026-05-27-implementation-progress.md`）

**与 core 集成方式**：HTTP 调用（`clawagent.api.base-url`），非 Gradle 模块依赖。

---

## 3. 技术债与痛点清单

### 3.1 架构层

| # | 问题 | 影响 | 严重度 |
|---|------|------|--------|
| A1 | `:core` 单体，约 88 个 Controller | 变更影响面大，测试成本高 | 高 |
| A2 | `:common` 过薄，ClawAgent 零复用 | 契约重复定义风险 | 中 |
| A3 | ClawAgent 未纳入 `settings.gradle` | CI/CD 不统一，版本漂移 | 中 |
| A4 | OpenClaw + ClawAgent 双轨 Agent | 运维复杂、路由策略分散 | 高 |

### 3.2 代码层

| # | 问题 | 位置 | 严重度 |
|---|------|------|--------|
| C1 | SSE 两 Server 分工（CHAT_BOT+BYPASS / ASYNC）+ Listener 重复 | `SseEmitterServer`、`SseEmitterAsyncServer`（**无** `SseEmitterBypassServer`） | 中 |
| C2 | Listener 多套近似实现 | `LLMMessageListener` 等 | 高 |
| C3 | Conversation Service 公共逻辑分散 | questionId 生成、Question 构建 | 中 |
| C4 | 多处 @Deprecated 未清理 | 见 [§11.2](#112-deprecated-清理清单) | 中 |
| C5 | `AsyncLLMServiceImpl` forRemoval 方法 | `llm/service/impl/AsyncLLMServiceImpl.java` | 中 |

### 3.3 依赖与基础设施

| # | 问题 | 影响 | 严重度 |
|---|------|------|--------|
| I1 | ES 6.5.1 + HttpClient 4 与 HC5 双栈 | 安全与维护风险 | 高 |
| I2 | Guava 20.0 过旧 | 潜在 CVE | 中 |
| I3 | Zookeeper 3.4.10（Job Center） | 版本老旧 | 中 |
| I4 | Apollo 2.1.0 | 建议升级 2.3+ | 低 |
| I5 | MyBatis type-aliases 仍写 `com.nxin.search.*` | 历史命名遗留 | 低 |
| I6 | CAS 强依赖 Redis sessionStore | Docker 未配 Redis 启动失败 | 高 |

### 3.4 安全与运维

| # | 问题 | 位置 | 严重度 |
|---|------|------|--------|
| S1 | OpenClaw 回调 IP 白名单被注释 | `OpenClawCallbackController` | 高 |
| S2 | ReplyTiming 孤儿上下文可能泄漏 | Bypass 路径 | 中 |
| S3 | ~~项目设计文档版本过时~~ | — | ✅ 2026-07-06 已修订 |

### 3.5 功能覆盖缺口

| # | 问题 | 关联设计 | 严重度 |
|---|------|----------|--------|
| F1 | ReplyTiming Phase 2 未覆盖 ZNT 同步 HTTP | `2026-07-03-reply-timing-analysis-design` | 中 |
| F2 | Engram 生产未灰度开启；Report 通道 recall 不完整 | Soul/Memory 集成设计 | 中 |
| F3 | ~~定时任务多执行人 + 动态 token~~ | 代码已落地；生产灰度见 Apollo | ✅ 已实施 |
| F4 | OpenClawIntegrationIT 仍为 stub | 集成测试 | 中 |
| F5 | UniSphere 工具注册缓存清理 stub | `ToolExternalBindingServiceImpl` | 低 |

---

## 4. 整体升级愿景与目标架构

### 4.1 愿景

> **从「数字人对话中台」演进为「AI Helper Platform」**：统一 Agent 运行时接入、收敛对话/SSE 内核、完善可观测性与多租户能力，前端 API 统一 REST 化。

### 4.2 目标分层架构

**与现状对照**（2026-07-06）：

| 目标组件 | 现状代码 | 差距 / 策略 |
|----------|----------|-------------|
| `ChannelRouter` | `LLMChannelFactory.resolveMsgInputRoute` + `SkillChannelRouteSupport` | 逻辑已有；P3 渐进抽取为独立类，不必推倒重来 |
| `StreamHub` | `SsePushServiceImpl` + `SseChannelRegistry` | 推送已统一；P2 补 `SseEmitterManager` 管连接生命周期 |
| `ConversationOrchestrator` | 分散在 Controller + 多个 ServiceImpl | **完全缺失**；P2 第一优先级（在 SSE Manager 之后或并行） |
| `ChannelRegistry` / Adapter | Factory 内按 RoleType 分支 | P3 Channel SPI；新通道仍要改 Factory |
| `ObservabilityDomain` | ReplyTiming + Token + 日志 | P4 OpenTelemetry + Micrometer |

```mermaid
flowchart TB
    subgraph presentation [表现层]
        MUI[manage-back-ui Vue3]
        PUI[portal-home Vue3 目标态]
    end

    subgraph api [API 层 - 路径保持不变]
        ManageAPI["/api/manage/v1"]
        PortalAPI["/api/portal/v1"]
        ConAPI["/api/con/*"]
    end

    subgraph app [应用编排层 - 重构重点]
        ConvOrch[ConversationOrchestrator<br/>统一入口编排]
        ChannelRouter[ChannelRouter<br/>LLM 通道路由]
        StreamHub[StreamHub<br/>统一 SSE 推送]
    end

    subgraph domain [领域层]
        DigitalDomain[数字人域]
        SkillDomain[技能域]
        ScheduleDomain[定时任务域]
        MemoryDomain[Soul/Memory 域]
        ObservabilityDomain[可观测域<br/>ReplyTiming + Token]
    end

    subgraph adapter [适配器层 - 通道插件化]
        OpenClawAdapter
        ClawAgentAdapter
        DifyAdapter
        LegacyAdapter[Rasa/Kimi/ZXH/豆包等]
    end

    subgraph runtime [Agent 运行时]
        OC[OpenClaw Node]
        CA[ClawAgent Java]
    end

    presentation --> api --> app
    app --> domain
    app --> adapter --> runtime
    domain --> MySQL & Redis
```

### 4.3 跨模块升级原则

| # | 原则 | 说明 |
|---|------|------|
| P1 | **兼容优先** | 外部 API 路径与协议不变，内部重构分阶段 |
| P2 | **单一数据源** | 通道路由、耗时、Token 统计口径统一（`channel_source` / `resolvedBotId`） |
| P3 | **Adapter 模式** | 新 LLM/Agent 通道只增 Provider，不改 Conversation 核心 |
| P4 | **Sidecar 落库** | 分析类数据独立表，不污染 `chat_message_history` |
| P5 | **ClawAgent 对齐 OpenClaw** | 事件帧、Skill XML、Run 状态机 1:1 |
| P6 | **可观测内置** | 每阶段交付必须含日志/指标/灰度开关 |

---

## 5. 分阶段路线图

### 5.1 阶段总览

| 阶段 | 周期建议 | 主题 | 关键交付物 |
|------|----------|------|------------|
| **P0 基线** | ✅ 已结案 | Spring Boot 3.5.9 + JDK 21 + Redisson 3.30 + SpringDoc 2.6.0 | 后续仅版本跟进 |
| **P1 安全与债清理** | **当前聚焦**，1–2 月 | 白名单、Deprecated、ClawAgent CI、ReplyTiming/定时任务灰度 | 见 §1.7 Top 8 之 1–4 |
| **P2 内核收敛** | 2–3 月 | SSE Manager → Conversation 编排 | 见 §1.7 Top 8 之 5–6；**Channel SPI 延后至 P3** |
| **P3 Agent 平台** | 3–6 月 | ClawAgent 纳入构建、Channel SPI | settings.gradle、OpenAPI 客户端 |
| **P4 可观测治理** | 持续 | Trace、SLA、Phase 2 覆盖 | OpenTelemetry、ReplyTiming 全路径 |
| **P5 前端现代化** | 6–12 月 | nxin-home Vue3、Open RPC 退役 | REST 统一 |
| **P6 平台化** | 远期 | 多租户产品化 | ClawAgent 三层宪法落地 |

### 5.2 阶段依赖关系

```mermaid
flowchart LR
    P0[P0 基线 ✅] --> P1[P1 安全债清理]
    P1 --> P2[P2 内核收敛]
    P2 --> P3[P3 Agent 平台]
    P1 --> P4[P4 可观测]
    P2 --> P4
    P3 --> P6[P6 平台化]
    P4 --> P5[P5 前端现代化]
```

---

## 6. 模块逐项升级方案

以下每项均包含：**现状分析 → 问题 → 升级目标 → 任务清单 → 验收标准 → 关联文档**。

---

### 6.1 对话与会话模块（`conversation/`）

#### 6.1.1 现状分析

| 能力 | 实现 | 状态 |
|------|------|------|
| 标准 Webhook | `ConversationController` | 稳定 |
| SSE 流式对话 | `ConversationChatChannelController` | 稳定；已与 Ex 合并（2026-03-03） |
| Bypass 旁路 | `ConversationBypassController` | 独立链路，不入库 |
| 会话分组/置顶 | 2026-03-26 设计 | 已落地 |
| 流式 + 异步回调 | 2025-12-16 设计 | 已落地 |
| Webhook 通道标记 | 2026-06-26 设计 | **Phase 1 ✅**（`ResolvedChannelSupport`）；Phase 2/3 ⏸ 未启动 |

**已完成优化**（`2026-03-03-conversation-对话封装优化方案`）：

- ✅ 阶段 1：CAS/商城 Controller 收敛（删除 2 个重复文件，~150 行）
- ✅ 阶段 2：`SsePushService` 推送出口统一（~110 行精简）
- ⏳ 阶段 3：Service 公共组件提取 — **待排期**

#### 6.1.2 问题

1. `SseEmitterServer`（含 BYPASS）与 `SseEmitterAsyncServer` 连接管理仍分离；**不存在** `SseEmitterBypassServer`
2. `SseChannelRegistry` 已映射 channel→Server，但尚无 `SseEmitterManager` 统一生命周期
3. `questionId`/`conversationId` 生成、`getQuestion` 在多个 ServiceImpl 重复
4. 敏感词拦截后的回复编排未统一
5. `PortalChatMessageChatChannelController` 与 CAS/商城消息管理 Controller 仍有重叠

#### 6.1.3 升级目标

- 引入 `ConversationOrchestrator` 统一「认证 → 校验 → 路由 → Channel → SSE」编排
- 引入 `SseEmitterManager` 收敛 **两** Server（`SseEmitterServer` 含 BYPASS + `SseEmitterAsyncServer`）
- 提取 `ConversationIdGenerator`、`QuestionBuilder`、`SensitiveReplyOrchestrator`

#### 6.1.4 任务清单

| 优先级 | 任务 | 工作量 | 依赖 |
|--------|------|--------|------|
| P0 | 完成阶段 3：提取公共 Service 组件 | 2d | 无 |
| P0 | 引入 `SseEmitterManager`，统一 connect/get/remove | 3d | 无 |
| P1 | 合并 Listener 为策略模式（CHAT/BYPASS/ASYNC） | 2d | SseEmitterManager |
| P1 | `ConversationOrchestrator` 骨架 + 灰度开关 | 3d | 公共组件 |
| P1 | ~~Webhook resolved-channel 上下文传递全面落地~~ | — | ✅ Phase 1 已完成 |
| P2 | Webhook Phase 2/3：通道切换上下文转递与摘要 | 5d+ | 设计已有 |
| P2 | Portal 消息管理 Controller 去重 | 2d | Orchestrator |
| P2 | 会话分组查询性能优化（索引/缓存） | 2d | 无 |

#### 6.1.5 目标代码结构

```text
conversation/
├── controller/
│   ├── ConversationChatChannelController   # 双路径 /api/con + /api/ex
│   └── ConversationBypassController
├── orchestrator/
│   └── ConversationOrchestrator          # 新增：统一编排
├── support/
│   ├── ConversationIdGenerator             # 新增
│   ├── QuestionBuilder                     # 新增
│   └── SensitiveReplyOrchestrator          # 新增
└── service/
    └── ConversationServiceImpl             # 瘦身，委托 Orchestrator
```

#### 6.1.6 验收标准

- `/api/con/chat/v1/webhooks/rest/webhook` 与 `/api/ex/chat/v1/...` 行为一致
- SSE 事件顺序：start → generating → reply → end → finish
- FINISH 后 emitter 正确回收；30 分钟长连接内存稳定
- Controller 重复代码较现状再减 ≥20%

#### 6.1.7 关联文档

- [Conversation 对话封装优化](../conversation/design/2026-03-03-conversation-对话封装优化方案.md)
- [Webhook 通道路由标记](../conversation/design/2026-06-26-webhook-resolved-channel-and-context-handoff-design.md)
- [SSE 流式+异步回调](../sse/design/2025-12-16-sse-stream-async-callback-design.md)

---

### 6.2 LLM 通道与路由（`llm/`）

#### 6.2.1 现状分析

**通道清单**（`LLMChannelFactory` 分发）：

| 通道 | 类 | RoleType | 状态 |
|------|-----|----------|------|
| 解答型 | `AnswerChannel` | — | 稳定 |
| 猪小慧 1.0 | `AnalyticChannel` | — | @Deprecated |
| 猪小慧 2.0 | `Zxh2Channel` | — | 稳定，gRPC |
| Rasa | `RasaChannel` | — | @Deprecated |
| Dify | `DifyChannel` | — | 稳定 |
| Kimi | `KimiChannel` | — | 稳定 |
| Report | `ReportChannel` | — | 稳定 |
| 豆包 | `DouBaoChannel` | — | 稳定 |
| OpenClaw | `OpenClawChannel` | OPENCLAW | 稳定，持续迭代 |
| ClawAgent | `ClawAgentChannel` | — | 稳定 |
| Fast Channel | `FastChannel` | 10 | 稳定 |
| 快速问答 | `FastChannelServiceImpl` | — | AI Brain 托管 |

**路由实现**（`2026-06-12-llm-channel-routing-design`，**✅ 已实施**）：

- 入口：`LLMChannelFactory.resolveMsgInputRoute`（定时任务 → ai_brain → functionCode → …）
- 支撑：`SkillChannelRouteSupport`、`SkillRouteEnrichmentSupport`、`ResolvedChannelSupport`
- 单测：`LLMChannelFactoryChannelRoutingTest`
- 定时任务：仅用技能 `channel_id`，无则报错，不回退默认
- AI 大脑：`createSkill` / `channelId` / `atSkillId` / 默认 四级优先级

#### 6.2.2 问题

1. 路由规则在 Factory 内硬编码，新增通道需改 Factory
2. `AnalyticChannel`、`RasaChannel` 已 Deprecated 但未移除
3. `AsyncLLMServiceImpl` 存在 `forRemoval` 方法
4. 通道健康检查缺失，管理端无法感知上游状态

#### 6.2.3 升级目标

- **Channel SPI 插件化**（后续）：`LLMChannelProvider` + `ChannelRegistry`
- 路由规则引擎独立为 `ChannelRouter`（可选，当前逻辑已在 Factory 内）
- 清理 Deprecated 通道；管理端 UI 与路由规则对齐

#### 6.2.4 任务清单

| 优先级 | 任务 | 工作量 | 依赖 | 状态 |
|--------|------|--------|------|------|
| ~~P0~~ | ~~通道路由规则全面实施与回归~~ | — | — | ✅ 已落地 |
| P0 | 管理端废弃「技能绑数字人选路」UI 提示 | 1d | 前端 | ⏳ |
| P1 | 定义 `LLMChannelProvider` SPI + `ChannelRegistry` | 3d | 无 |
| P1 | 迁移 OpenClaw/ClawAgent/Dify 为 Provider 实现 | 5d | SPI |
| P1 | 移除 `AsyncLLMServiceImpl` forRemoval 方法及调用方 | 2d | 回归 |
| P2 | 各 Channel 实现 `healthCheck()` | 3d | 无 |
| P2 | 管理端通道健康 Dashboard | 3d | healthCheck |
| P3 | 下线 `AnalyticChannel`、`RasaChannel`（确认无流量后） | 2d | 流量监控 |

#### 6.2.5 目标架构

```text
LLMChannelFactory（门面，向后兼容）
  └── ChannelRouter（规则引擎）
        ├── AiBrainRouteStrategy
        ├── ScheduleRouteStrategy
        └── DefaultRouteStrategy
  └── ChannelRegistry
        ├── OpenClawChannelProvider
        ├── ClawAgentChannelProvider
        ├── DifyChannelProvider
        ├── Zxh2ChannelProvider
        └── ...
```

#### 6.2.6 验收标准

- AI 大脑 / 定时任务 / 普通对话三路选路单测覆盖
- 定时任务无 `channel_id` 时报错，不回退默认通道
- 新增 Mock Provider 无需修改 Factory 源码

#### 6.2.7 关联文档

- [LLM 通道路由设计](../llm/design/2026-06-12-llm-channel-routing-design.md)
- [数字人多通道绑定](../digital/design/2026-06-11-digital-human-multi-channel-design.md)

---

### 6.3 SSE 流式推送（`sse/`）

#### 6.3.1 现状分析

| 组件 | 职责 | 备注 |
|------|------|------|
| `SseEmitterHub` | 连接注册/查询辅助 | 与 Server 并存 |
| `SseEmitterServer` | **CHAT_BOT + BYPASS** 连接池 | 无独立 Bypass Server |
| `SseEmitterAsyncServer` | ASYNC 连接池 | |
| `SseChannelRegistry` | channel → emitter 容器 / topic 前缀 | ✅ 已存在 |
| `SsePushServiceImpl` | 统一推送出口 | ✅ 2026-03-03 |
| `LLMMessage*Listener` | Redis 订阅回调 | 多套逻辑相似 |

**推送策略**（已统一）：优先直连本实例 emitter → 失败降级 Redis Pub/Sub。

#### 6.3.2 升级目标

引入 `SseEmitterManager` 统一管理连接生命周期；Listener 策略化。

#### 6.3.3 任务清单

| 优先级 | 任务 | 工作量 | 依赖 |
|--------|------|--------|------|
| P0 | 新建 `SseEmitterManager`（connect/get/remove/publish） | 3d | 无 |
| P0 | 迁移 **两** Server + `SseChannelRegistry` 至 Manager | 2d | Manager |
| P1 | 统一 onCompletion/onTimeout/onError 清理 | 1d | Manager |
| P1 | Listener 合并为 `SseMessageDispatcher` + 策略 | 2d | Manager |
| P2 | 连接数上限与告警（Micrometer gauge） | 1d | Manager |
| P2 | 评估 SSE 独立网关 vs 内嵌 Hub 边界 | 调研 2d | 无 |

#### 6.3.4 统一抽象维度

```java
enum SSEChannel { CHAT_BOT, BYPASS, ASYNC }

interface SseEmitterManager {
    SseEmitter connect(SSEChannel channel, String targetId, WebhookVo vo);
    SseEmitter getEmitter(SSEChannel channel, String targetId);
    void removeEmitter(SSEChannel channel, String targetId);
}
```

#### 6.3.5 验收标准

- 两 Server 类职责收拢至 Manager 或标记 @Deprecated
- 在线 emitter 数可监控；FINISH 后 5 分钟内回落
- Redis 故障注入下推送降级行为符合预期

---

### 6.4 数字人管理（`digital/`）

#### 6.4.1 现状分析

| 能力 | 状态 | 说明 |
|------|------|------|
| 数字人 CRUD | ✅ | 管理端 + 门户 |
| 多通道绑定 | ✅ 2026-06-11 | `digital_human_channel` 表 |
| 技能/功能/知识库 | ✅ | 完整管理链路 |
| 回复耗时分析 | ✅ Phase 1 | 2026-07-03 全栈落地 |
| UniSphere 工具注册 | ⚠️ | 缓存清理 stub |
| 多语言 | 📋 方案已有 | 待实施 |
| 技能创建稳定性 | 📋 2026-07-01 方案 | 待实施 |

#### 6.4.2 任务清单

| 优先级 | 任务 | 工作量 | 依赖 |
|--------|------|--------|------|
| P1 | 技能创建稳定性优化（参数校验、异步生成） | 5d | 前后端 |
| P1 | process_desc 草稿与发布分离 | 3d | 无 |
| P1 | UniSphere 工具注册缓存清理实现 | 2d | 无 |
| P2 | 数字人多语言支持落地 | 5d | 方案评审 |
| P2 | function_detail 废弃 human_id 选路的数据清理 | 2d | LLM 路由 |
| P2 | 管理端通道 Tab 与路由规则联动校验增强 | 2d | 前端 |

#### 6.4.3 验收标准

- 技能创建失败率下降；异步生成有进度反馈
- 多通道绑定的数字人，AI 大脑选路符合四级优先级
- reply-timing 管理端可按通道/数字人/用户/入口多维分析

#### 6.4.4 关联文档

- [回复耗时分析设计](../统计/2026-07-03-reply-timing-analysis-design.md)
- [标准技能创建稳定性方案](../技能/技能创建/2026-07-01-标准技能创建稳定性与参数规范优化方案.md)
- [技能保存异步生成](../digital/function/2026-plan-skill-save-async-generation.md)

---

### 6.5 OpenClaw 通道（`llm/openclaw/`）

#### 6.5.1 现状分析

| 能力 | 实现 | 状态 |
|------|------|------|
| Gateway 流式对接 | `OpenClawChannel` + `OpenClawService` | ✅ |
| 异步回调 | `OpenClawCallbackController` | ✅；**IP 白名单被注释** |
| 用户 binding | Redis | ✅ |
| 技能 deploy | `OpenClawSkillDeployService` | ✅ 2026-06-23 |
| Tool Call Result 分析 | 设计已有 | ⏳ 待实施 |
| K8s 网关开关 | Apollo `openclaw.k8s-gateway.enabled` | ✅ 默认 false |
| ZNT 插件通道 | 终版设计 + 运维手册 | ✅ 2026-06-04 |

#### 6.5.2 任务清单

| 优先级 | 任务 | 工作量 | 依赖 |
|--------|------|--------|------|
| **P0** | **恢复回调 IP 白名单**：取消 `OpenClawCallbackController` L28–31 注释 + Apollo `openclaw.callback.ip-whitelist.*` | 1d | 运维提供 IP 段 |
| P1 | Tool Call Result 分析落地 | 5d | 设计评审 |
| P1 | Pending 队列超时 reclaim + 孤儿 cleanup | 2d | reply-timing cleanup SQL |
| P1 | `OpenClawIntegrationIT` 从 stub 到联调环境测试 | 3d | 测试环境 |
| P2 | Skill Deploy CI/CD 与数字人发布联动 | 5d | DevOps |
| P2 | V2 历史消息摘要（conversationId 最近 N 轮） | 3d | 无 |

#### 6.5.3 安全加固细节

```yaml
# Apollo 键名与 OpenClawCallbackSecurityConfig 一致
openclaw.callback.ip-whitelist.enabled: true
openclaw.callback.ip-whitelist.cidrs: "10.0.0.0/8,x.x.x.x/32"
```

#### 6.5.4 关联文档

- [OpenClaw 通道对接设计方案](../openclaw通道/2026-04-16-openclaw-通道对接设计方案.md)
- [OpenClaw Skill Deploy](../openclaw通道/2026-06-23-openclaw-skill-deploy-design.md)
- [ZNT OpenClaw 终版设计](../消息通道/2026-06-04-znt-openclaw-终版设计与运维手册.md)

---

### 6.6 ClawAgent 模块（`:ClawAgent`）

#### 6.6.1 现状分析

- 独立 Spring Boot 应用，P0–P11 骨架完成
- 37+ Flyway 表、12 条 ArchUnit 规则、OpenAPI 3.1 骨架
- core 通过 `ClawAgentChannel` + HTTP 调用
- **未纳入** `settings.gradle`，CI 不构建

#### 6.6.2 战略决策点

| 选项 | 短期（6 月内） | 长期（12 月+） |
|------|----------------|----------------|
| **双轨并行** | OpenClaw 负责 ZNT/即时消息；ClawAgent 负责 AI 大脑/企业多租户 | 维持分工 |
| **Java 统一** | HTTP 契约固化 | ClawAgent 为唯一 Agent Host，OpenClaw 降为 Channel Adapter |

**建议**：短期双轨 + 契约统一；P3 再决策是否合并。

#### 6.6.3 任务清单

| 优先级 | 任务 | 工作量 | 依赖 |
|--------|------|--------|------|
| P0 | `settings.gradle` 增加 `include 'ClawAgent'` | 0.5d | 验证 subprojects 跳过逻辑 |
| P0 | 根 CI 增加 `:ClawAgent:build` + `:ClawAgent:test` | 1d | settings.gradle |
| P1 | 基于 OpenAPI 骨架生成 core 侧 HTTP Client | 3d | 无 |
| P1 | K8s 独立 Deployment + Service | 2d | DevOps |
| P1 | Apollo namespace 分离（`clawagent`） | 1d | 无 |
| P2 | Channel 第五件套（Web Widget / Telegram） | 按 ClawAgent 路线图 | 产品 |
| P3 | 与 OpenClaw 能力收敛评估 | 调研 | 产品决策 |

#### 6.6.4 settings.gradle 变更

```gradle
rootProject.name = 'agenticorcha-console-service'
include 'common'
include 'core'
include 'ClawAgent'
```

#### 6.6.5 关联文档

- [ClawAgent README](../../../ClawAgent/README.md)
- [OpenClaw Parity Agent Host Design](../../../ClawAgent/docs/2026-05-18-openclaw-parity-agent-host-design.md)

---

### 6.7 定时任务（`schedule/`）

#### 6.7.1 现状分析

**架构**：Redis ZSet（delayed）+ Lua 原子 ZREM + XADD/RPUSH（ready）+ Stream Worker。

| 能力 | 状态 |
|------|------|
| 任务 CRUD | ✅ |
| Cron 调度 | ✅ |
| Webhook 组装走对话链路 | ✅ |
| 多执行人 | ✅ `schedule_task_executor` + `ScheduleExecutorService` |
| 动态 dataset-token | ✅ `ScheduleDatasetTokenService` + `AgentTaskHandler` |
| 错位执行（削峰） | ✅ 方案 v1.4（Apollo 配置） |

#### 6.7.2 核心变更（多执行人 + 动态 token）

1. 新增 `schedule_task_executor` 关联表
2. `route_strategy=ALL` 时为每个执行人生成独立实例
3. Worker 执行时调用 `ScheduleDatasetTokenService.resolveForInstance(instance)`（非文档旧名 `DatasetTokenService`）
4. STS 缓存键 `(userId, enterpriseId, groupId, menuId)`，TTL 对齐 token 有效期
5. 错位执行：`plan = base + sortOrder × interval`，避免 N 人同秒入队

#### 6.7.3 后续任务（代码已落地，运维与产品收尾）

| 优先级 | 任务 | 说明 |
|--------|------|------|
| P1 | 生产 Apollo 开启 `chatbot.schedule.dataset-token.enabled` | 灰度验证 STS |
| P1 | 门户/管理端多执行人 UI 联调 | 若前端未全量对接 |
| P2 | 任务监控 Dashboard | 队列深度、失败率 |
| P2 | OutboxReplayJob 告警阈值 | 运维 |

#### 6.7.4 关联文档

- [定时任务多执行人升级方案](../定时任务/2026-06-18-定时任务多执行人与dataset-token升级方案.md)
- [定时任务核心方案](../定时任务/2026-04-15%20定时任务方案.md)

---

### 6.8 Soul / Memory（`engram/`）

#### 6.8.1 现状分析

| 项 | 说明 |
|----|------|
| 默认状态 | `chatbot.engram.enabled=false` |
| 覆盖通道 | ZXH2、OpenClaw（Fast Channel 由 AI Brain 托管，不在范围） |
| 读路径 | AI 大脑 → Engram 实时；非 AI 大脑 → Redis 缓存 30 天 |
| 写路径 | **仅 AI 大脑**：turns + close + 刷新 Redis |
| 包结构 | `engram` 包 **15 个类**已实现（2026-07-06） |
| 代码集成 | `Zxh2Channel`/`OpenClawServiceImpl` `prepareTurn`；`ChatMessageServiceImpl` `completeTurn` |

#### 6.8.2 任务清单

| 优先级 | 任务 | 工作量 | 依赖 |
|--------|------|--------|------|
| P1 | 按 `humanCode` Apollo 灰度开启 Engram | 1d | 生产 Engram 环境 |
| P1 | Report 通道 recall 补齐（Fast Channel 记忆问答） | 3d | 无 |
| P2 | 非 AI 大脑写路径评估（方案 B → 可选方案 A） | 调研 | 产品 |
| P3 | 与 ClawAgent ContextCompactor 五层压缩对齐 | 5d | ClawAgent P3+ |

#### 6.8.3 关联文档

- [Soul/Memory 集成设计](../SoulAndMemary/2026-06-29-soul-memory-integration-design.md)
- [快速通道记忆问答集成](../快速问答通道/记忆问答集成文档.md)

---

### 6.9 知识库 ZSK（`knowledge/zsk/`）

#### 6.9.1 现状分析

- 新模块 `knowledge/zsk/` 已替代 `@Deprecated` 的 `ZskKnowledgeUtils`、`ZskKnowledgeMsgInputSupport`
- 管理端 `KnowledgeManageController.zsk/candidates` 仍 @Deprecated，前端应直连 ZSK
- OpenClaw 知识流已有测试记录

#### 6.9.2 任务清单

| 优先级 | 任务 | 工作量 | 依赖 |
|--------|------|--------|------|
| P0 | 移除 Deprecated 类及所有引用 | 2d | 全局搜索 |
| P1 | 管理端前端改直连 ZSK（`VITE_APP_ZSK_API`） | 2d | 前端 |
| P1 | 删除 `KnowledgeManageController.zsk/candidates` 接口 | 1d | 前端完成 |
| P2 | OpenClaw + ZSK 联调测试常态化 | 持续 | 测试环境 |

#### 6.9.3 关联文档

- [ZSK 知识库设计](../知识库/2026-06-23-zsk-knowledge-base-design.md)
- [Knowledge ZSK 模块设计](../知识库/2026-06-24-knowledge-zsk-module-design.md)

---

### 6.10 智农通消息通道（`channel/znt/`）

#### 6.10.1 现状分析

| 能力 | 状态 |
|------|------|
| 主动推送 API | ✅ `/api/channel/znt/v1/push/proactive` |
| OpenClaw 插件通道 | ✅ 终版设计 + 运维手册 |
| ReplyTiming 覆盖 | ❌ Phase 2 待做（同步 HTTP AnswerChannel） |
| `ZntPushConversationService` 部分方法 | @Deprecated |

#### 6.10.2 任务清单

| 优先级 | 任务 | 工作量 | 依赖 |
|--------|------|--------|------|
| P1 | ReplyTiming Phase 2：ZNT 同步 HTTP 耗时落库 | 3d | ReplyTiming 框架 |
| P1 | 清理 `ZntPushConversationService` Deprecated 方法 | 1d | 流量确认 |
| P2 | 消息格式与 SSE 事件帧对齐 | 3d | 前端 |
| P2 | 运维 SOP 文档纳入 On-call 手册 | 1d | 运维 |

#### 6.10.3 关联文档

- [ZNT OpenClaw 终版设计与运维手册](../消息通道/2026-06-04-znt-openclaw-终版设计与运维手册.md)

---

### 6.11 统计与可观测性

#### 6.11.1 现状分析

| 能力 | 设计文档 | 落地状态 |
|------|----------|----------|
| Token 消耗统计 | 2026-06-22 | ✅ |
| 回复耗时 Phase 1 | 2026-07-03 | ✅ 全栈（含 manage-back-ui） |
| 回复耗时 Phase 2 | 同上 D6 | ⏳ ZNT 同步 HTTP |
| 孤儿上下文清理 | 2026-07-04 SQL | ⏳ 待执行/验证 |
| OpenTelemetry Trace | — | ❌ 未接入 |
| 统一 Metrics | — | 部分日志 |

**ReplyTiming 耗时模型**：

```
controller_entry_ms（questionId 确定后）
  → channel_start_ms（Channel 调用前）
  → first_response_ms（首条有效 SSE）
  → finish_ms（finish/async_finish）

pre_channel_ms = channel_start - controller_entry
first_wait_ms = first_response - channel_start（模型 TTFT）
total_ms = finish - controller_entry（SLA 口径）
```

#### 6.11.2 任务清单

| 优先级 | 任务 | 工作量 | 依赖 |
|--------|------|--------|------|
| P0 | 执行 `2026-07-04-reply-timing-bypass-orphan-cleanup.sql` 并验证 | 1d | DBA |
| P1 | ReplyTiming Phase 2 开发与回归 | 3d | ZNT 通道 |
| P2 | OpenTelemetry SDK 接入（traceId 贯穿 Webhook→Channel→回调） | 5d | 基础设施 |
| P2 | Micrometer 指标：`first_wait_ms`/`total_ms` 分 channel 维度 | 2d | 无 |
| P3 | 管理端 SLA 告警（慢请求阈值、通道异常率） | 3d | Metrics |

#### 6.11.3 关联文档

- [回复耗时分析设计](../统计/2026-07-03-reply-timing-analysis-design.md)
- [Token 消耗统计设计](../统计/2026-06-22-token-usage-statistics-design.md)

---

### 6.12 敏感词（`sensitiveWord/`）

#### 6.12.1 任务清单

| 优先级 | 任务 | 工作量 |
|--------|------|--------|
| P1 | 大文本分片异步审核 | 3d |
| P1 | 与 `SensitiveReplyOrchestrator` 集成（Conversation 收敛） | 2d |
| P2 | 管理端命中统计与趋势 | 2d |

#### 6.12.2 关联文档

- [敏感词过滤系统设计方案](../敏感词/敏感词过滤系统设计方案.md)

---

### 6.13 业务 Action（`action/`）

#### 6.13.1 现状

按业务线拆分：OA、猪联网(Zlw)、MC、大数据(Dsj)、智信猪(Zxz)、搜索、ECharts、Gateway 技能等。`DsjController` 部分接口 @Deprecated。

#### 6.13.2 任务清单

| 优先级 | 任务 | 工作量 |
|--------|------|--------|
| P2 | 梳理各 Action 流量，下线 Deprecated 接口 | 3d |
| P2 | Gateway 技能与 OpenClaw Tool 语义对齐 | 5d |
| P3 | Action 统一 `ActionSkillProvider` 接口（可选） | 5d |

---

### 6.14 系统与权限（`system/`、`mall/`）

#### 6.14.1 任务清单

| 优先级 | 任务 | 工作量 |
|--------|------|--------|
| P1 | Docker/K8s 模板强制 Redis（CAS sessionStore 文档化） | 1d |
| P2 | 商城独立认证（`mall/`）与 Orchestrator 认证上下文统一 | 2d |
| P2 | 权限码与 reply-timing 等新功能菜单同步 | 1d |

---

### 6.15 `:common` 模块演进

#### 6.15.1 选项对比

| 选项 | 内容 | 适用阶段 |
|------|------|----------|
| **A. 保持轻量** | 仅 DTO、错误码、HTTP 工具 | 当前 |
| **B. 抽取对话契约** | `WebhookVo` 扩展、SSE 事件枚举下沉 | P2 内核收敛 |
| **C. 独立 api-contract 模块** | core + ClawAgent 共用，打破零依赖 | P3 ClawAgent 成熟后 |

**建议路径**：A → B（P2）→ 评估 C（P3）。

---

## 7. 前端生态升级方案

### 7.1 nxin-manage-back-ui（Vue 3）

#### 7.1.1 现状

- 技术栈现代；数字人域 API 在 `src/api/digital/` 基本完整
- 动态路由权限；直连 `chatapi.*`
- reply-timing 组件路径 `digital/reply-timing/index` 已配置

#### 7.1.2 任务清单

| 优先级 | 任务 | 工作量 | 后端依赖 |
|--------|------|--------|----------|
| P1 | `src/api/digital/*` 全面 TS 类型化 | 3d | 无 |
| P1 | 通道 Tab 与多通道路由规则联动 UI | 2d | LLM 路由 |
| P1 | 技能创建异步生成进度 UX | 3d | 异步生成 API |
| P2 | 废弃「技能绑数字人选路」表单项 | 1d | 路由落地 |
| P2 | 通道健康状态展示 | 2d | healthCheck API |
| P2 | Open RPC 零依赖确认（已纯 REST） | — | — |

### 7.2 nxin-home（Vue 2 → 3）

#### 7.2.1 现状问题

- Vue 2.6 + Vue CLI 3，技术栈老旧
- 三通道 API 并存（Open RPC / REST / SSE），调用复杂
- 无 AGENTS.md，架构文档缺失

#### 7.2.2 迁移策略（渐进式）

**阶段 A：Open RPC 退役（不改框架）**

| Open RPC | 目标 REST | 优先级 |
|----------|-----------|--------|
| `nxin.chatbot.digital.human.portal.list/1.0` | `GET /api/portal/v1/digital/human/list` | P1 |
| `nxin.chatbot.digital.human.code.get/1.0` | `GET /api/portal/v1/digital/human/{code}` | P1 |
| `nxin.chatbot.command.list/1.0` | `GET /api/portal/v1/command/list` | P1 |
| `nxin.chatbot.user.feedback.add/1.0` | `POST /api/portal/v1/feedback/add` | P2 |
| 其他 `nxin.chatbot.*` | 逐项映射 | P2 |

**阶段 B：核心模块 Vue 3 重写**

1. 优先 `/brain/chat` SSE 链路（最高频）
2. 其次 `/chatbot/default` AI 平台
3. 最后 Electron/Tauri 构建链

**阶段 C：构建工具链**

- Vue CLI 3 → Vite 5
- Vuex 3 → Pinia
- Element UI → Element Plus

#### 7.2.3 任务清单

| 优先级 | 任务 | 工作量 |
|--------|------|--------|
| P1 | 梳理 Open RPC 完整清单与 REST 映射表 | 2d |
| P1 | 高频 5 个 Open RPC 迁移至 REST | 5d |
| P2 | 编写 nxin-home AGENTS.md | 1d |
| P3 | `/brain/chat` Vue 3 重写 POC | 10d |
| P4 | 全量 Vue 3 迁移 | 3–6 月 |

---

## 8. 基础设施与依赖升级

### 8.1 依赖升级矩阵

| 依赖 | 当前 | 目标 | 优先级 | 风险 | 动作 |
|------|------|------|--------|------|------|
| Spring Boot | 3.5.9 | 保持跟进 LTS | — | 低 | 已达标 |
| Redisson | 3.30.0 | 保持 | — | 低 | 已升级 |
| Apollo Client | 2.1.0 | 2.3.0+ | P2 | 低 | 测试后升级 |
| SpringDoc OpenAPI | 2.6.0 | 保持跟进 | — | 低 | **已 2.6.0** |
| javax.xml.bind:jaxb-api | 2.3.1 | 移除 | P1 | 低 | `core/build.gradle` 仍保留，待删 |
| ES REST Client | 6.5.1 | 7.x 或迁移 ZSK | P1 | **高** | 评估报告 + POC |
| HttpClient 4 | 4.5.13 | 移除（随 ES 迁移） | P1 | 高 | 依赖 ES 方案 |
| HttpClient 5 | 5.3.1 | 保持 | — | 低 | 主 HTTP 栈 |
| Guava | 20.0 | 33.x | P2 | 中 | 兼容性测试 |
| gRPC | 1.69.0 | 保持/小版本 | P3 | 低 | ZXH 通道 |
| Zookeeper | 3.4.10 | 评估替换 | P3 | 中 | Job Center 绑定 |
| FastJSON 1.x 注释 | 残留 | 清理 | P1 | 低 | 删 build.gradle 注释 |
| MyBatis | tk.mybatis | 评估 MyBatis-Plus | P3 | 中 | 与 ClawAgent 对齐 |

### 8.2 Elasticsearch 升级专项

**选项对比**：

| 选项 | 优点 | 缺点 | 建议 |
|------|------|------|------|
| A. 升级 ES 7.x/8.x | 保留搜索能力 | 需改客户端、重建索引 | 有 ES 搜索强需求时 |
| B. 迁移至 ZSK | 统一知识检索 | 需改造 `SysEsServiceImpl` | 知识检索为主时 |
| C. 维持 6.5 + 隔离 | 零改动 | 安全风险持续 | **不推荐长期** |

**POC 步骤**：

1. 梳理 `SysEsServiceImpl`、`ElasticSearchUtil` 调用点
2. 评估索引结构与查询 DSL 兼容性
3. 双集群并行验证期（2 周）
4. 切换 + 下线 HC4 依赖

### 8.3 数据库迁移统一

| 现状 | 目标 |
|------|------|
| core：手工 SQL 在 `docs/sql/sqlupdate/` | 引入 Flyway（与 ClawAgent 对齐） |
| 命名：`snake_case` DB / `camelCase` JSON | 保持 |
| 流程：`.cursor/skills/db-schema-field-change/SKILL.md` | 保持并扩展 Flyway 步骤 |

### 8.4 部署与 K8s

| 项 | 现状 | 升级 |
|----|------|------|
| Docker | `:core:bootJar` + Redis 7 | compose 强制 Redis 依赖说明 |
| K8s | 2 副本，4Gi/2CPU request | HPA 基于 SSE 连接数 + CPU |
| 探针 | `/actuator/health` | 增加 Redis/MySQL readiness |
| ClawAgent | 未 K8s 化 | 独立 Deployment |
| 时区 | core 默认 Asia/Shanghai | ClawAgent 强制 UTC（已有规范） |

---

## 9. 风险矩阵与回滚策略

### 9.1 风险矩阵

| 风险 | 概率 | 影响 | 缓解措施 | 回滚 |
|------|------|------|----------|------|
| Conversation 收敛引入认证差异 | 中 | 高 | 双路径冒烟；记录 authSource | 回滚 Controller |
| SSE Manager 迁移断流 | 中 | 高 | Apollo 灰度；保留旧 Server 切换 | 开关切回旧 Server |
| LLM 路由规则误配 | **低** | 高 | 单测 + 预发回归；**路由已落地，风险下降** | Apollo 路由开关（若后续 SPI 抽取） |
| OpenClaw 未鉴权回调 | **高** | 高 | **P1 最高优先级**：恢复 IP 白名单 | 临时注释校验（现状，不推荐） |
| ES 升级索引不兼容 | 中 | 中 | 双写验证期 | 回切旧集群 |
| ClawAgent 纳入构建失败 | 低 | 低 | subprojects 跳过逻辑已存在 | 移出 settings.gradle |
| Open RPC 迁移遗漏 | 中 | 中 | 完整映射表 + 流量监控 | 保留 RPC 并行期 |
| STS 动态 token 换票失败 | 中 | 高 | Redis 缓存 + 重试 + 告警 | 回退静态 token（临时） |

### 9.2 灰度开关建议（Apollo）

```yaml
# Apollo 键名与 OpenClawCallbackSecurityConfig 一致；另须取消 OpenClawCallbackController 内校验注释
openclaw.callback.ip-whitelist.enabled: true
openclaw.callback.ip-whitelist.cidrs: "10.0.0.0/8,x.x.x.x/32"

chatbot.upgrade.conversation-orchestrator-enabled: false
chatbot.upgrade.sse-emitter-manager-enabled: false
chatbot.upgrade.channel-spi-enabled: false
chatbot.engram.enabled: false
```

### 9.3 回滚原则

1. 每阶段仅改一个层面（Controller / Service / SSE / 路由）
2. 保留旧实现 ≥2 周，Apollo 开关可切换
3. 数据库变更只做增量 ADD，不做破坏性 DROP（遵循 db-schema-field-change 流程）

---

## 10. 验收标准与测试矩阵

### 10.1 阶段验收标准

| 阶段 | 验收条件 |
|------|----------|
| P1 | OpenClaw 白名单生效；Deprecated 类清零；ClawAgent CI 绿；文档 v1.2 同步 |
| P2 | SseEmitterManager 上线；Orchestrator 灰度 10% 流量无异常 |
| P3 | ClawAgent CI 绿；Channel SPI 新增 Mock 通道零改 Factory |
| P4 | ReplyTiming 全路径覆盖；Trace 可串联 questionId |
| P5 | nxin-home 高频 Open RPC 清零 |

### 10.2 功能回归矩阵

| 场景 | CAS 用户 | 商城用户 | Portal | ZNT |
|------|----------|----------|--------|-----|
| SSE 对话 webhook | ✅ | ✅ | ✅ | Phase 2 |
| 消息列表/会话 CRUD | ✅ | ✅ | ✅ | — |
| AI 大脑选路 | ✅ | — | ✅ | — |
| 定时任务触发 | ✅ | — | ✅ | — |
| OpenClaw 回调 | ✅ | — | ✅ | ✅ |
| 回复耗时落库 | ✅ | ✅ | ✅ | Phase 2 |

### 10.3 性能基线

| 指标 | 基线 | 告警阈值 |
|------|------|----------|
| SSE 建连成功率 | ≥99.5% | <99% |
| FINISH 完成率 | ≥99% | <98% |
| P99 total_ms（Fast Channel） | 按通道统计 | 较基线 +50% |
| 在线 emitter 数 | 按实例 | 持续增长 30min 不回落 |
| Redis publish 失败率 | <0.1% | >1% |

### 10.4 提测必含项

- [ ] `/api/con/*` 与 `/api/ex/*` 认证隔离验证
- [ ] SSE 事件顺序与 FINISH 连接释放
- [ ] 通道路由三路（AI 大脑 / 定时任务 / 普通）单测 + 集成
- [ ] ReplyTiming sidecar 与 history JOIN 正确
- [ ] 灰度开关切换前后行为一致

---

## 11. 附录

### 11.1 设计文档索引（按域）

| 域 | SDD 路径 |
|----|----------|
| **模块总索引** | [docs/sdd/README.md](../README.md) |
| 会话管理 | [sdd/conversation/](../conversation/) |
| SSE 流式 | [sdd/sse/](../sse/) |
| LLM / OpenClaw / FastChannel | [sdd/llm/](../llm/) |
| 数字人 / 技能 / 统计 | [sdd/digital/](../digital/) |
| 定时任务 | [sdd/schedule/](../schedule/) |
| Engram 记忆 | [sdd/engram/](../engram/) |
| 知识库 ZSK | [sdd/knowledge/](../knowledge/) |
| ZNT 消息通道 | [sdd/channel/znt/](../channel/znt/) |
| 敏感词 | [sdd/sensitiveWord/](../sensitiveWord/) |
| 架构与基线 | [sdd/architecture/](./) |
| ClawAgent | `ClawAgent/docs/` |
| 归档 | [sdd/archive/](../archive/) |

### 11.2 Deprecated 清理清单

| 类 / 方法 | 包路径 | 建议动作 | 优先级 |
|-----------|--------|----------|--------|
| `ZskKnowledgeUtils` | `common.utils` | 删除 | P0 |
| `ZskKnowledgeMsgInputSupport` | `digital.support` | 删除 | P0 |
| `AsyncLLMServiceImpl` forRemoval 方法 | `llm.service.impl` | 删除 | P1 |
| `AnalyticChannel` | `llm.service.channel` | 确认无流量后删除 | P2 |
| `RasaChannel` | `llm.service.channel` | 确认无流量后删除 | P2 |
| `KnowledgeManageController.zsk/candidates` | `digital.controller` | 删除 | P1 |
| `DigitalHumanKnowledgeService` @Deprecated 方法 | `digital.service` | 迁移后删除 | P1 |
| `ArchitecturePrivilegesClient` @Deprecated | `common.client` | 迁移至新 STS 客户端 | P1 |
| `ZntPushConversationService` @Deprecated | `channel.znt.service` | 确认后删除 | P2 |
| `DsjController` @Deprecated 接口 | `action.controller` | 确认后删除 | P2 |
| `ChannelReplyTimingSupport` @Deprecated 方法 | `llm.support` | 迁移后删除 | P1 |

### 11.3 SQL 增量索引（2026）

| 脚本 | 用途 |
|------|------|
| `docs/sql/sqlupdate/2026/2026-06-11-digital-human-channel*.sql` | 多通道绑定 |
| `docs/sql/sqlupdate/2026/2026-07-03-reply-timing-*.sql` | 回复耗时 sidecar 表 |
| `docs/sql/sqlupdate/2026/2026-06-18-schedule-multi-executor-dataset-token.sql` | 定时任务多执行人 |
| `docs/sql/sqlupdate/2026/2026-07-04-reply-timing-bypass-orphan-cleanup.sql` | 回复耗时 bypass 孤儿清理 |

### 11.4 版本历史

| 版本 | 日期 | 作者 | 说明 |
|------|------|------|------|
| v1.0 | 2026-07-06 | — | 初版：全景分析 + 分模块逐项方案 |
| v1.1 | 2026-07-06 | — | 按源码修订：已落地项、SSE 两 Server、移除 BypassServer 误述 |
| v1.2 | 2026-07-06 | — | 二次分析：§1.4–1.7 总体判断/已落地清单/成熟度/Top 8；§4.2 目标与现状对照；P0 结案；依赖与风险修正；Channel SPI 延后 P3 |

---

**文档维护**：各模块实施完成后，请回写对应章节「状态」并追加版本记录。
