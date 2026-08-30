# Webhook 实际通道路由标记与会话上下文转递设计方案

**日期**：2026-06-26  
**状态**：Phase 1 已落地（2026-06-26 核对）；**Phase 2 / Phase 3 未启动**  
**范围**：`/api/con/v1/webhooks/rest/webhook`、`/api/con/chat/v1/webhooks/rest/webhook`、`/api/ex/chat/v1/webhooks/rest/webhook`、Bypass、定时任务等经 `LLMChannelFactory` 的问答链路  
**关联**：[数字人多通道绑定](../数字人管理/2026-06-11-digital-human-multi-channel-design.md)、[Token 消耗统计](../统计/2026-06-22-token-usage-statistics-design.md)

---

## 1. 背景与目标

### 1.1 问题

同一会话 `conversationId` 内，用户可能在不同轮次：

- 使用不同技能（`functionCode` / `atSkillId`），技能绑定不同 `bot_channel`
- 前端显式切换通道（`msgInput.channelId`）
- 从 ZXH2 切到 OpenClaw / FastChannel 等

当前各上游通道**各自维护会话态**（ZXH2 `conversation_id`、OpenClaw Gateway session、Fast `brain_conversation_id`），agenticorcha-console-service 侧 `chat_message_history` 有完整问答，但**下发模型时多数通道只传当前问题**（如 ZXH2 `user_chats` 仅 1 条、OpenClaw `input` 仅当前 user message）。通道切换后上游无法自动继承上文，导致上下文断裂。

### 1.2 目标

| 编号 | 目标 |
|------|------|
| G1 | 每次 webhook 请求标记**实际选用**的通道 id（`bot_channel.bot_id`）及路由原因 | **Phase 1 ✅** |
| G2 | 每次请求判断**相对上一轮是否切换通道**，决定上下文转递策略 | **Phase 2 ⏸ 未启动** |
| G3 | 建立会话级**摘要 + 压缩上文**产物，支持通道间转递 | **Phase 3 ⏸ 未启动** |
| G4 | 与 token 统计 `channel_source`、历史 `roleType` 口径一致 | **Phase 1 ✅** |

---

## 2. 概念澄清

| 字段 / 概念 | 含义 | 写入方 |
|-------------|------|--------|
| `messageChannel` | 消息投递：`znt` / `chat_bot` | Controller |
| `msgInput.channelId` | 前端**请求**的通道 id | 调用方 |
| `function_detail.channelId` | 技能**配置**的通道 id | 技能管理 |
| **`resolvedBotId`** | **实际运行**的 `bot_channel.bot_id` | `LLMChannelFactory` |
| `channelSource` | 统计口径：`zxh2` / `fast` / `openclaw` 等 | 由 `roleType` 派生 |
| `channelRouteReason` | 路由原因 code | `LLMChannelFactory` |
| `resolvedSkillId` | 命中的 `function_detail.id` | 技能分支 |
| **`channelSwitched`**（Phase 2） | 相对上一轮是否换通道 | `ChannelSwitchSupport` |
| **`contextHandoff`**（Phase 3） | 摘要 + 压缩上文包 | `ConversationContextService` |

**原则**：`resolvedBotId` 是权威「跑了谁」，不等于 `function_detail.channelId`（技能同时绑 channel + human 时，human 默认通道可能覆盖 channel 绑定）。

---

## 3. Phase 1：实际通道路由标记（已实施）

> **核对日期**：2026-06-26  
> **结论**：主链路已落地；核对中补全 `AgentTaskHandler` roleType、`OpenClawServiceImpl` token `channelSource` 两处遗漏。

### 3.0 Phase 1 核对清单

| 核对项 | 结论 | 说明 |
|--------|------|------|
| 单点写入 `LLMChannelFactory` | ✅ | `applyRouteConfig` 之后、`return` 之前调用 `ResolvedChannelSupport.apply(webhookVo, botChannel, routeReason, resolvedSkill)` |
| `resolvedBotId` / `channelSource` / `channelRouteReason` | ✅ | 成功选路后均写入 `WebhookVo` |
| `resolvedSkillId` / `resolvedFunctionCode` | ✅ | `functionCode`、`atSkillId` 分支设置 `resolvedSkill` |
| 各 `channelRouteReason` 分支 | ✅ | 默认 / 技能 / channelId / fallback / botId / humanCode 均已赋值 |
| 落入 `chat_message_history.params` | ✅ | `ConversationChatChannelServiceImpl`、`ConversationServiceImpl` 在 `createLLMChannel` **之后** `getQuestion` → `JSONObject.toJSONString(webhookVo)` |
| 定时任务 `params` | ✅ | `AgentTaskHandler` 在 `createLLMChannel` 之后 `JSONObject.toJSONString(vo)`，含 `resolvedBotId` 等 |
| 历史 `roleType` 列 | ✅ | `resolveHistoryRoleType(webhookVo, digitalHuman.getRoleType())`：Chat 通道、ZNT 通道、会话创建、`AgentTaskHandler` |
| Token `channel_source` | ✅ | ZXH2 / Fast `effectiveChannelSource`；OpenClaw `token_usage` 与 `usage` 路径均已对齐 |
| 单测 | ✅ | `ResolvedChannelSupportTest`、`LLMChannelFactoryChannelRoutingTest`（含 `resolvedBotId`、`channelRouteReason`） |

**已知边界（不阻塞 Phase 1）：**

| 场景 | 行为 |
|------|------|
| 选路失败提前 `return`（无 `botChannel`） | **不写**运行时标记（无实际通道） |
| 敏感词拦截提前返回 | `createLLMChannel` 已打标，但 **不落** `chat_message_history`（未走 `getQuestion`） |
| Bypass 仅建 SSE | 不经 `createLLMChannel`，**无**通道标记（符合预期） |
| ZXH2 gRPC `CumStreamObserver` | 未接 `token_usage` 新链路，与 Phase 1 无关 |

### 3.1 单点写入

在 `LLMChannelFactory.createLLMChannel()` 完成选路、`applyRouteConfig` 之后，调用 `ResolvedChannelSupport.apply()` 写入 `WebhookVo`。

```mermaid
flowchart LR
    WH[webhooks/rest/webhook] --> SVC[Conversation*ServiceImpl]
    SVC --> FACTORY[LLMChannelFactory.createLLMChannel]
    FACTORY --> APPLY[ResolvedChannelSupport.apply]
    APPLY --> VO[WebhookVo 运行时字段]
    VO --> HIST[chat_message_history.params]
    VO --> TOKEN[channelSource → token 统计]
```

**不在 Controller 打标**：Controller 仅有 `messageChannel`，尚未完成技能路由。

### 3.2 WebhookVo 字段

| 字段 | 类型 | 说明 |
|------|------|------|
| `resolvedBotId` | Long | 实际 `bot_channel.bot_id` |
| `resolvedRoleType` | Integer | `bot_channel.role_type` |
| `channelSource` | String | 与 `chat_message_token.channel_source` 一致 |
| `resolvedChannelName` | String | `bot_channel.name` |
| `channelRouteReason` | String | 见 `ChannelRouteReason` 枚举 |
| `resolvedSkillId` | Long | 技能 id（技能触发时） |
| `resolvedFunctionCode` | String | 技能 code |

### 3.3 ChannelRouteReason

| code | 场景 |
|------|------|
| `skill_function_code` | `msgInput.functionCode` |
| `skill_at_skill_id` | AI 大脑 `atSkillId` / `createSkill` |
| `msg_channel_id` | 显式 `channelId` 且已绑定 |
| `msg_channel_id_fallback` | `channelId` 未绑定，降级默认 |
| `msg_bot_id` | 显式 `botId` |
| `msg_human_code` | `@数字人 humanCode` |
| `human_default` | 数字人默认通道 |

### 3.4 代码位置

| 类 | 职责 |
|----|------|
| `ResolvedChannelSupport` | 打标、`channelSource` 映射、历史 `roleType` 解析 |
| `ChannelRouteReason` | 路由原因枚举 |
| `LLMChannelFactory` | 各分支设置 reason/skill，出口 `apply()` |
| `ConversationChatChannelServiceImpl` / `ConversationServiceImpl` | 历史入库用 `resolveHistoryRoleType()` |
| `ZXH2ServiceImpl` / `FastChannelServiceImpl` | token 回调读 `effectiveChannelSource(webhookVo, fallback)` |

### 3.5 落库（Phase 1）

- **零表变更**：`chat_message_history.params` 序列化 `WebhookVo`，已含上述字段
- `roleType` 列改为实际路由通道类型，不再仅用数字人默认 `roleType`

---

## 4. Phase 2：通道切换判定 ⏸ 未启动

> **状态**：仅方案设计，**未写代码、未建表、未接 Redis**。以下为实现参考，实施前需单独立项。

### 4.1 判定时机

`LLMChannelFactory` 在 `ResolvedChannelSupport.apply()` **之前**：

1. 读取会话**上一轮**已解析通道（见 4.2）
2. 完成本轮选路得到 `candidateBotId`
3. 计算 `channelSwitched = !Objects.equals(lastResolvedBotId, candidateBotId)`
4. 写入 `WebhookVo.channelSwitched`、`WebhookVo.previousResolvedBotId`（可选）

首轮会话（无历史或新 `conversationId`）：`channelSwitched = false`。

### 4.2 上一轮通道来源（推荐优先级）

| 优先级 | 来源 | 说明 |
|--------|------|------|
| P1 | Redis `conversation:resolved_channel:{conversationId}` | 上一轮 webhook 完成后写入，TTL 与会话活跃期一致（如 24h） |
| P2 | 最近一条 `chat_message_history.params` 解析 `resolvedBotId` | DB 兜底，异步场景略滞后 |
| P3 | `chat_message_conversation` 扩展列 `last_resolved_bot_id` | Phase 2 表变更后首选 |

**推荐 P1 + P3**：Redis 热读，会话表持久化便于排查与冷启动。

### 4.3 切换维度

| 维度 | 字段 | 用途 |
|------|------|------|
| 通道配置 id | `resolvedBotId` | **主判定**；同 roleType 不同 bot 配置也算切换 |
| 通道实现族 | `channelSource` | 辅助；`zxh2`→`openclaw` 必转递上下文 |
| 上游会话 id | 各通道 Redis key | 切换后**不复用**上游 `conversation_id`，改走 handoff |

判定伪代码：

```java
boolean switched = lastBotId != null && !lastBotId.equals(candidateBotId);
boolean crossFamily = lastSource != null && !lastSource.equals(candidateSource);
boolean needHandoff = switched || crossFamily;
webhookVo.setChannelSwitched(needHandoff);
```

### 4.4 与上下文转递联动

| channelSwitched | 行为 |
|-----------------|------|
| `false` | 通道照旧使用自有上游会话 id（ZXH2 round conversation_id、OpenClaw 等同会话续聊） |
| `true` | **不**把旧上游 session 传给新通道；改为注入 `contextHandoff`（Phase 3） |

### 4.5 WebhookVo 扩展字段（Phase 2）

| 字段 | 类型 | 说明 |
|------|------|------|
| `channelSwitched` | Boolean | 是否相对上一轮切换 |
| `previousResolvedBotId` | Long | 上一轮 `resolvedBotId` |
| `previousChannelSource` | String | 上一轮 `channelSource` |

### 4.6 建议类

```
conversation/support/ChannelSwitchSupport.java
  - Long resolveLastBotId(conversationId)
  - void persistCurrent(WebhookVo webhookVo)
  - boolean detectSwitch(WebhookVo webhookVo, Long candidateBotId, String candidateSource)
```

---

## 5. Phase 3：会话摘要与压缩上文（通道间转递）⏸ 未启动

> **状态**：仅方案设计，**未写代码、未建表**。依赖 Phase 2 的 `channelSwitched` 判定，实施顺序：P2 → P3a 压缩轮次 → P3b 滚动摘要。

### 5.1 设计原则

- **会话归属在 agenticorcha-console-service**：`conversationId` + `chat_message_history` 为唯一事实源
- **上游 session 可丢弃**：切换通道时不强行映射 ZXH2/OpenClaw 内部 id
- **分层上下文**：控制 token 体积，优先摘要，其次压缩对话，最后少量原文
- **异步生成**：摘要在**回复完成后**增量更新，不阻塞首 token

### 5.2 上下文三层模型

```mermaid
flowchart TB
    subgraph L1 [L1 会话摘要 summary]
        S[滚动摘要 500~1500 字]
    end
    subgraph L2 [L2 压缩上文 compressed_turns]
        C[最近 K 轮 Q/A 截断 + 结构化]
    end
    subgraph L3 [L3 当前轮]
        Q[本轮用户问题 + msgInput]
    end
    L1 --> PACK[contextHandoff]
    L2 --> PACK
    L3 --> PACK
    PACK --> ADAPTER[通道适配器注入]
```

| 层级 | 内容 | 典型体积 | 更新时机 |
|------|------|----------|----------|
| L1 `summary` | 会话主题、已确认事实、用户目标、约束 | 500~1500 汉字或 ~2k tokens | 每轮 REPLY 完成后异步 |
| L2 `compressed_turns` | 最近 K 轮 `{role, content_preview, question_id, channel_source}` | K=5~10，每段 content ≤300 字 | 每轮同步拼装 |
| L3 | 当前 `messages.title` + 必要 `msgInput` | 当轮 | 请求时 |

### 5.3 存储方案

#### 方案 A（推荐）：会话表扩展 + Redis 缓存

表：`chat_message_conversation` 增加列（增量 SQL 独立文件）：

```sql
ALTER TABLE chat_message_conversation
  ADD COLUMN last_resolved_bot_id     BIGINT       NOT NULL DEFAULT 0  COMMENT '上一轮实际通道 bot_id' AFTER role_type,
  ADD COLUMN context_summary          MEDIUMTEXT   NULL                COMMENT '滚动会话摘要',
  ADD COLUMN context_summary_version  INT          NOT NULL DEFAULT 0  COMMENT '摘要版本号',
  ADD COLUMN context_summary_at       DATETIME     NULL                COMMENT '摘要更新时间',
  ADD COLUMN compressed_turns_json  JSON         NULL                COMMENT '压缩上文 JSON 数组';
```

Redis：

| Key | 值 | TTL |
|-----|-----|-----|
| `conversation:resolved_channel:{conversationId}` | `{botId, channelSource, questionId}` | 24h |
| `conversation:context_handoff:{conversationId}` | L1+L2 序列化 | 24h，与 DB 双写 |

#### 方案 B（备选）：独立表 `chat_message_context`

适用于摘要迭代频繁、需保留历史版本；首期不建议，除非有审计需求。

### 5.4 contextHandoff 结构

```json
{
  "version": 1,
  "conversationId": "conv-xxx",
  "channelSwitched": true,
  "fromBotId": 101,
  "toBotId": 205,
  "fromChannelSource": "zxh2",
  "toChannelSource": "openclaw",
  "summary": "用户正在咨询华北生猪价格走势，已确认关注区域为河北…",
  "compressedTurns": [
    {
      "questionId": "q-001",
      "role": "user",
      "contentPreview": "今日生猪价格",
      "channelSource": "zxh2"
    },
    {
      "questionId": "q-001",
      "role": "assistant",
      "contentPreview": "今日华北外三元均价…",
      "channelSource": "zxh2"
    }
  ],
  "tokenBudget": {
    "summaryMaxChars": 1500,
    "turnMaxChars": 300,
    "maxTurns": 8
  }
}
```

写入 `WebhookVo` 字段 `contextHandoffJson`（String），或运行时 `ConversationContextHandoff` DTO 挂 Request 上下文（不落客户端入参）。

### 5.5 摘要生成策略

| 策略 | 说明 | 适用 |
|------|------|------|
| S1 规则拼接 | 截取最近 N 轮首句 + 标题 | MVP / 降级 |
| S2 LLM 滚动摘要 | 用轻量模型将「旧摘要 + 新轮 Q/A」合并 | 推荐生产 |
| S3 按通道复用 | ZXH2 若返回 session 级 summary 则采纳 | 与上游对齐时 |

**触发**：`ChatMessageServiceImpl.asyncUpdateReplyToChatMessageHistory` 成功后的异步任务 `ConversationSummaryService.refreshAsync(conversationId, questionId)`。

**幂等**：`context_summary_version` 单调递增；旧版本任务丢弃。

### 5.6 压缩上文拼装

从 `chat_message_history` 按 `conversation_id` 倒序取最近 K 条：

1. 解析 `content` JSON 中 user/assistant 文本
2. `contentPreview` = 去 markdown / 截断 300 字
3. 附带该条 `params.resolvedBotId` / `channelSource`（Phase 1 已有）

类：`ConversationCompressedTurnsBuilder.build(conversationId, K, maxChars)`。

### 5.7 何时注入 handoff

```
createLLMChannel 完成
  → channelSwitched == true ?
       → ConversationContextService.buildHandoff(conversationId)
       → 挂到 WebhookVo / ThreadLocal
  → 各 *Channel 构建上游请求时读取
```

| 条件 | 注入 |
|------|------|
| `channelSwitched == false` | 不注入；沿用通道自有会话续聊 |
| `channelSwitched == true` | 注入 L1+L2；**新建**上游 session |
| 新会话首轮 | 不注入 |
| 敏感词拦截 / 无通道 | 不注入 |

---

## 6. 各通道适配（注入点）

| 通道 | 现状 | handoff 注入建议 |
|------|------|------------------|
| **ZXH2** | `user_chats` 通常仅当前问；`conversation_id` 存 Redis | `channelSwitched` 时：`user_chats` 前置 system 块写入 summary；压缩轮次追加为 user/assistant 对；**不传**旧 ZXH2 `conversation_id` |
| **OpenClaw** | `input` 单条 user message | 在 `input_text` 前拼接 `[会话摘要]…[近期对话]…`；或增加 `input` 多条 message（user/assistant 交替） |
| **FastChannel** | 类似 brain chat | `message` 前缀或独立 `context` 字段（与 Fast 团队约定） |
| **Kimi/Dify 等** | 各有 history 参数 | 统一经 `ChannelContextAdapter` 接口转换 |

### 6.1 适配器接口（建议）

```java
public interface ChannelContextAdapter {
    /** 是否支持 handoff */
    boolean supports(String channelSource);
    /** 将 handoff 合并进通道请求体 */
    void applyHandoff(Object channelRequest, ConversationContextHandoff handoff, WebhookVo webhookVo);
}
```

实现类：`Zxh2ChannelContextAdapter`、`OpenClawChannelContextAdapter`、`FastChannelContextAdapter`。

---

## 7. 端到端时序

```mermaid
sequenceDiagram
    participant C as Client
    participant WH as webhook
    participant F as LLMChannelFactory
    participant SW as ChannelSwitchSupport
    participant CTX as ConversationContextService
    participant CH as *Channel
    participant UP as 上游 LLM

    C->>WH: POST webhook (skill/channel 可能变化)
    WH->>F: createLLMChannel
    F->>SW: resolveLastBotId(conversationId)
    F->>F: 选路 → candidateBotId
    F->>SW: detectSwitch
    alt channelSwitched
        F->>CTX: buildHandoff
        CTX-->>F: summary + compressedTurns
    end
    F->>F: ResolvedChannelSupport.apply
    F->>SW: persistCurrent
    F-->>WH: LLMChannelAndData
    WH->>CH: webhookChatChannel
    CH->>CH: ChannelContextAdapter.applyHandoff (if switched)
    CH->>UP: 请求（新 session + handoff）
    UP-->>CH: 流式回复
    CH-->>WH: SSE
    Note over WH,CTX: 回复完成后异步刷新 summary
```

---

## 8. 实施分期

| 阶段 | 内容 | 表变更 | 状态 |
|------|------|--------|------|
| **P1** | `resolvedBotId` / `channelRouteReason` / `channelSource` / 技能 id | 无 | **✅ 已落地**（见 §3.0 核对） |
| **P2** | `ChannelSwitchSupport` + Redis + `channelSwitched` 字段 | 可选 `last_resolved_bot_id` | **⏸ 未启动** |
| **P3a** | `compressed_turns` 拼装 + 切换时注入 ZXH2/OpenClaw | `compressed_turns_json` 或仅 Redis | **⏸ 未启动** |
| **P3b** | 滚动摘要异步生成 | `context_summary*` 列 | **⏸ 未启动** |
| **P4** | 管理端展示会话摘要 / 通道切换轨迹 | 无 | **⏸ 未启动** |

---

## 9. 测试要点

| 场景 | 断言 |
|------|------|
| 同会话连续两轮同 `resolvedBotId` | `channelSwitched=false`，不走 handoff |
| 同会话 `functionCode` 切到不同技能通道 | `channelSwitched=true`，handoff 含 L2 |
| `channelId` 显式切换 | `routeReason=msg_channel_id`，handoff 注入 |
| 新 `conversationId` | `channelSwitched=false` |
| ZXH2→OpenClaw | 新 OpenClaw 请求无旧 gateway session，input 含摘要 |
| 摘要异步 | 第 N 轮完成后 summary_version +1 |

单测：`ResolvedChannelSupportTest`、`ChannelSwitchSupportTest`（P2）、`ConversationCompressedTurnsBuilderTest`（P3）。

---

## 10. 与现有文档关系

| 文档 | 关系 |
|------|------|
| [2026-06-11 数字人多通道](2026-06-11-digital-human-multi-channel-design.md) | 选路优先级、`channelId` 语义 |
| [2026-06-22 Token 统计](2026-06-22-token-usage-statistics-design.md) | `channelSource` 口径一致 |
| [2026-04-16 OpenClaw 通道](2026-04-16-openclaw-通道对接设计方案.md) | OpenClaw `input` 结构、runtime 下发 |
| [记忆问答集成](../快速问答通道/记忆问答集成文档.md) | Fast/Brain 侧长期记忆，与本方案 L1 摘要可互补 |

---

## 11. 附录：已实现文件清单（P1）

| 路径 | 核对 |
|------|------|
| `core/.../llm/support/ResolvedChannelSupport.java` | ✅ |
| `core/.../llm/enums/ChannelRouteReason.java` | ✅ |
| `core/.../rasa/vo/WebhookVo.java`（运行时字段） | ✅ |
| `core/.../llm/LLMChannelFactory.java` | ✅ |
| `core/.../conversation/service/impl/ConversationChatChannelServiceImpl.java` | ✅ params + roleType |
| `core/.../conversation/service/impl/ConversationServiceImpl.java` | ✅ params + roleType |
| `core/.../conversation/domain/ChatMessageConversation.java` | ✅ roleType |
| `core/.../schedule/service/handler/AgentTaskHandler.java` | ✅ params；roleType 核对后已对齐 |
| `core/.../llm/service/channel/zxh/impl/ZXH2ServiceImpl.java` | ✅ token channelSource |
| `core/.../llm/fastchannel/service/impl/FastChannelServiceImpl.java` | ✅ token channelSource |
| `core/.../llm/openclaw/service/impl/OpenClawServiceImpl.java` | ✅ token channelSource（核对后补全） |
| `core/src/test/.../ResolvedChannelSupportTest.java` | ✅ |
| `core/src/test/.../LLMChannelFactoryChannelRoutingTest.java` | ✅ |
