# Soul / Memory（Engram）对接设计方案

**日期**：2026-06-29  
**状态**：**已落地**（2026-07-06 代码核对：`engram` 包 15 个类；`Zxh2Channel`/`OpenClawServiceImpl` 读侧；`ChatMessageServiceImpl` 写侧；默认 `chatbot.engram.enabled=false`）  
**范围**：`agenticorcha-console-service` 在 **猪小慧 2.0（`Zxh2Channel`）** 与 **OpenClaw（`OpenClawChannel`）** 通道接入 Engram Soul / 长期记忆；**快速通道（`FastChannel`）不在本次范围**  
**参考文档**：

- [Soul 相关调用全流程与接口文档](./Soul相关调用全流程与接口文档.md)
- [记忆相关调用全流程与接口文档](./记忆相关调用全流程与接口文档.md)
- [快速通道对接设计](../快速问答通道/2026-06-18-fast-channel-design.md)（Engram 由 AI Brain 侧托管，本服务不重复对接）

---

## 0. 核对要点（实施前必读）

| # | 要点 | 结论 |
|---|------|------|
| 1 | **为什么要做** | ZXH2 / OpenClaw **直连模型**，不经 AI Brain，现网 **无** Engram；快速通道已由 AI Brain 托管，**本方案不重复** |
| 2 | **两件事** | **读**：每轮请求前拉 Soul + recall → 注入上游；**写**：每轮回答后 `turns` + `close` 上报 |
| 3 | **ZXH2 契约** | 仅改 `agent_data`：新增 `user_soul`（`/v1/soul`）、`user_memory`（`/v1/recall`）；**不动** `role_settings` |
| 4 | **OpenClaw 契约** | 无 `agent_data`，同结构 JSON 写入 `instructions` 前缀 |
| 5 | **Token 与读路径** | **AI 大脑**（有 `datasetToken`）→ 直调 Engram 读接口；**非 AI 大脑** → **仅 Redis 个人缓存**（先缓存、无 token 不调 Engram） |
| 6 | **写路径** | **仅 AI 大脑**：Engram `sessions`+`turns`+`close` + 刷新 Redis；**非 AI 大脑：只读不写**（方案 B） |
| 7 | **`/v1/sessions` 时机** | **prepareTurn 不调**；**AI 大脑 completeTurn 写侧才调**（见 §3.3） |
| 8 | **Redis 关联键** | 轮次上下文 `engram:turn:{feedback_id}`（30min）；个人 Soul/Memory `chatbot:engram:soul|memory:{boId}`（**30 天**） |
| 9 | **写侧挂载点** | 入库后 **`completeTurn`（仅 AI 大脑）**；非 AI **不挂载** |
| 10 | **部署** | Engram **仅生产**；测试/预发默认 `enabled=false`，联调用 Mock 或生产 JWT（§7.2） |

---

## 1. 背景与目标

### 1.1 背景

AI Brain（`/brain/chat`）已对接 Engram：生成前 `recall` 注入 Soul，生成后 `turns` + `close` 沉淀记忆。  
**2026-06-29 起**，`agenticorcha-console-service` 在 **ZXH2**、**OpenClaw** 通道侧也已实现 Engram 读/写编排（`EngramMemoryOrchestrator`），生产由 Apollo `chatbot.engram.enabled` 控制（本地默认 `false`）。  
快速通道（`role_type=10`）仍由 AI Brain 托管 Engram，本服务不重复对接。

### 1.2 目标

| 编号 | 目标 | 说明 |
|------|------|------|
| G1 | **每轮对话上报** | **仅 AI 大脑**：Engram `turns` + `close` + 刷新 Redis；非 AI 大脑 **不写** |
| G2 | **每轮请求召回 Soul / 记忆** | **AI 大脑**：Engram 实时读；**非 AI 大脑**：只读 Redis 缓存（30 天） |
| G3 | **不影响主链路可用性** | Engram 超时、5xx、token 缺失等场景 **best-effort 降级**，不阻断问答 |
| G4 | **与 AI Brain 行为对齐** | 短会话模式、`recall` 默认不传 `session_id`、写侧异步等策略与参考文档一致 |

### 1.3 非目标

- 不改造 `FastChannel`、`ClawAgentChannel`、Rasa/Dify 等其它通道
- 不在本阶段实现 Soul 管理台 API 代理（`/v1/soul` 管理读接口可由前端直连 Engram）
- 不修改 `chat_message_history` 等聊天表结构
- 不实现 Engram 内部 fallback（`memory_kv`）；Engram 不可用时本轮不注入记忆

---

## 2. 总体架构

### 2.1 模块划分

```
Webhook 入口
  → LLMChannelFactory 选路 → Zxh2Channel / OpenClawChannel
       ├─【生成前】prepareTurn()
       │     ├─ AI 大脑（有 datasetToken）→ Engram recall ∥ GET /v1/soul（不调 sessions）
       │     └─ 非 AI 大脑 → 只读 Redis 个人 soul/memory（30d），未命中则不注入
       ├─ 调用上游模型
       └─【生成后】completeTurn() [@Async，仅 AI 大脑]
             └─ open_session → turns → close → 刷新 Redis soul/memory（30d）
```

| 层级 | 类 | 职责 |
|------|-----|------|
| 配置 | `engram.config.EngramProperties` | `chatbot.engram.*`，Apollo 覆盖 |
| 客户端 | `engram.client.EngramClient` | Engram REST（**仅 AI 大脑路径、且生产环境**） |
| 编排 | `engram.service.EngramMemoryOrchestrator` | prepare / complete；AI vs 非 AI 分支 |
| 缓存 | `engram.service.EngramUserCacheService` | 个人 `soul` / `memory` Redis，TTL **30 天** |
| 注入 | `engram.support.EngramPromptInjector` | `agent_data.user_soul` / `user_memory` |
| 轮次上下文 | Redis | `engram:turn:{feedback_id}`，TTL 30min（写侧关联） |

### 2.2 通道范围

| 通道 | `role_type` | 是否接入 | 原因 |
|------|-------------|----------|------|
| `Zxh2Channel` | 6 | **是** | 直连猪小慧模型，需本服务注入 + 上报 |
| `OpenClawChannel` | 8 | **是** | 直连 OpenClaw `/v1/responses`，需本服务注入 + 上报 |
| `FastChannel` | 10 | **否** | 已走 AI Brain `/brain/chat`，Engram 由上游托管 |
| 其它 | — | 否 | 不在本期范围 |

### 2.3 流程图

```mermaid
sequenceDiagram
    participant U as 用户
    participant CS as agenticorcha-console-service
    participant R as Redis 个人缓存
    participant E as Engram 生产

    U->>CS: webhook
    alt AI 大脑 有 datasetToken
        par 读侧 prepareTurn
            CS->>E: POST /v1/recall
            CS->>E: GET /v1/soul
        end
        E-->>CS: injected_text + soul
    else 非 AI 大脑 无 token
        CS->>R: GET soul:{boId} memory:{boId}
        R-->>CS: 命中则注入 / 未命中则空
    end
    CS->>CS: 注入 agent_data → 调上游模型
    U->>CS: 收到回答
    alt AI 大脑 completeTurn
        CS->>E: POST /v1/sessions
        CS->>E: POST turns + close
        CS->>E: GET /v1/soul 刷新
        CS->>R: SET soul + memory TTL 30d
    else 非 AI 大脑
        Note over CS: completeTurn 跳过（只读不写）
    end
```

---

## 3. Engram 接口映射（对齐参考文档）

### 3.1 生成前（读侧）— prepareTurn

| 步骤 | 接口 / 数据源 | AI 大脑 | 非 AI 大脑 |
|------|---------------|---------|------------|
| 1 | `POST /v1/recall` | ✅ `query`=用户问题，**不传 session_id** → `user_memory.injected_text` | ❌ 不调 |
| 2 | `GET /v1/soul` | ✅（`fetch-soul-snapshot=true`）→ `user_soul` | ❌ 不调 |
| 3 | Redis `chatbot:engram:soul:{boId}` | 可选读（默认 **不读**，以实时接口为准） | ✅ **先读** |
| 4 | Redis `chatbot:engram:memory:{boId}` | 可选读 | ✅ **先读**；未命中则 `user_memory` 为空 |

> **prepareTurn 不调用 `POST /v1/sessions`**。读侧 recall / soul 均不依赖 `session_id`（与 AI Brain 参考文档一致）。

### 3.2 生成后（写侧）— completeTurn

| 步骤 | 接口 / 动作 | AI 大脑 | 非 AI 大脑 |
|------|-------------|---------|------------|
| 1 | `POST /v1/sessions` | ✅ `host_ref`=conversationId | ❌ |
| 2 | `POST /v1/sessions/{sid}/turns` | ✅ `turn_idx=1` | ❌ |
| 3 | `POST .../close?wait=false` | ✅ | ❌ |
| 4 | `GET /v1/soul`（刷新） | ✅ 成功后写 Redis | ❌ |
| 5 | 更新 Redis 个人缓存 | ✅ soul + memory，**TTL 30 天** | ❌ **不写**（方案 B：只读） |

> **方案 B（已确认）**：个人 soul/memory 缓存 **仅 AI 大脑 completeTurn** 刷新；非 AI 大脑整条写链路（Engram + Redis）均不执行。

### 3.3 关于 `POST /v1/sessions` 是否必调

| 阶段 | 是否调用 | 说明 |
|------|----------|------|
| **prepareTurn（读）** | **否** | recall、soul 均不需要 `session_id` |
| **completeTurn（写，AI 大脑）** | **是** | 必须先 `open_session` 拿到 `session_id`，再 `turns` → `close` |
| **非 AI 大脑** | **否** | 无 token；**不写 Engram、不刷新 Redis**（只读缓存） |

短会话语义不变：每轮 AI 大脑写侧 **独立** `open_session` → 单轮 `turns` → `close`，不在 prepareTurn 预创建 session。

**assistant_msg 来源**：

| 通道 | 完成回调位置 |
|------|--------------|
| ZXH2 流式 | `ZXH2ServiceImpl` 流结束 + `asyncUpdateReplyToChatMessageHistory` 前/后 |
| ZXH2 非流式 | `AsyncLLMServiceImpl#handleCallBackReplyToZNT` 等回调聚合后 |
| OpenClaw | `OpenClawServiceImpl` 流结束 + `asyncUpdateReplyToChatMessageHistory` 前/后 |
| 定时任务 | 同上（经 `AgentTaskHandler` → 通道异步链路） |

写侧统一 `@Async("asyncServiceExecutor")`，失败只打日志。

---

## 4. 关键设计细节

### 4.1 Token 来源与双路径（已确认）

入口判定：`EngramTokenSupport.hasDatasetToken(msgInput)`（与 `FastChannelRequestBuilder#resolveUserToken` 同源）。

| 路径 | 条件 | prepareTurn | completeTurn |
|------|------|-------------|--------------|
| **AI 大脑** | `datasetToken` 非空 + `engram.enabled` + **生产**可连 Engram | 直调 `recall` ∥ `GET /v1/soul` | `sessions` → `turns` → `close` → **刷新 Redis 个人缓存（30d）** |
| **非 AI 大脑** | 无 `datasetToken`（智农通 / Bypass 等） | **只读** Redis 个人 soul / memory；未命中 → 不注入 | **跳过**（不调用 `completeTurn`） |

**跨入口共享（方案 B）**：同一 `boId` 须先在 **AI 大脑** 产生对话并完成 `completeTurn`，Redis 才有 soul/memory；智农通等非 AI 入口 **只读** 该缓存，**不会**因非 AI 对话更新缓存。

非 AI 大脑 **prepareTurn** 逻辑：

1. 读 `soul:{boId}` → 有则填 `user_soul`
2. 读 `memory:{boId}` → 有则填 `user_memory`（缓存快照，非按 query 实时 recall）
3. 均未命中 → 不下发 `user_soul` / `user_memory` 键

非 AI 大脑 **completeTurn**：**直接 return**，不打 Redis、不调 Engram。

AI 大脑 **completeTurn** 刷新缓存：Engram 写成功后 `GET /v1/soul` → `soul:{boId}`；本轮 `recall.injected_text`（或写后重 recall）→ `memory:{boId}`。

| Redis Key | 内容 | 写入方 | TTL |
|-----------|------|--------|-----|
| `chatbot:engram:soul:{boId}` | `user_soul` JSON | **仅 AI 大脑** completeTurn | 30 天 |
| `chatbot:engram:memory:{boId}` | `user_memory` JSON | **仅 AI 大脑** completeTurn | 30 天 |
| `chatbot:engram:turn:{feedbackId}` | 写侧轮次上下文 | **仅 AI 大脑** prepareTurn | 30 分钟 |

### 4.2 配置：`EngramProperties`（`chatbot.engram`）

与 `ScheduleProperties` / `ScheduleDatasetTokenProperties` 一致：`@ConfigurationProperties(prefix = "chatbot.engram")`，Apollo `application` 命名空间 **kebab-case** 覆盖。

**Java 类**（`core/.../engram/config/EngramProperties.java`）：

```java
@Data
@Component
@ConfigurationProperties(prefix = "chatbot.engram")
public class EngramProperties {
    /** 总开关；非生产默认 false */
    private boolean enabled = false;
    /** 生产 Engram API：https://engram.nxin.com（勿用 ace.nxin.com） */
    private String baseUrl = "";
    private int connectTimeoutMs = 2000;
    private int readTimeoutMs = 3000;
    private int writeTimeoutMs = 5000;
    private Recall recall = new Recall();
    private Cache cache = new Cache();
    private Channel channel = new Channel();

    @Data
    public static class Recall {
        private int k = 8;
        /** 是否 GET /v1/soul（AI 大脑读侧） */
        private boolean fetchSoulSnapshot = true;
    }

    @Data
    public static class Cache {
        /** 个人 soul / memory Redis TTL（天） */
        private int userTtlDays = 30;
    }

    @Data
    public static class Channel {
        private boolean zxh2Enabled = true;
        private boolean openclawEnabled = true;
    }
}
```

**`application.yml` 示例**（本地默认关闭；**生产由 Apollo 覆盖**）：

```yaml
# 前缀 chatbot.engram；Engram 服务仅生产部署，测试/预发保持 enabled: false
chatbot:
  engram:
    enabled: false
    base-url: ""                    # 生产 Apollo： https://engram.nxin.com
    connect-timeout-ms: 2000
    read-timeout-ms: 3000
    write-timeout-ms: 5000
    recall:
      k: 8
      fetch-soul-snapshot: true
    cache:
      user-ttl-days: 30             # 个人 soul / memory Redis TTL
    channel:
      zxh2-enabled: true
      openclaw-enabled: true
```

**Apollo 生产示例**：

```properties
chatbot.engram.enabled=true
chatbot.engram.base-url=https://engram.nxin.com
chatbot.engram.cache.user-ttl-days=30
```

| YAML（kebab-case） | Java 字段 | 默认 | 说明 |
|--------------------|-----------|------|------|
| `enabled` | `enabled` | `false` | 总开关 |
| `base-url` | `baseUrl` | `""` | 仅生产配置 |
| `connect-timeout-ms` | `connectTimeoutMs` | `2000` | 连接超时 |
| `read-timeout-ms` | `readTimeoutMs` | `3000` | recall / soul |
| `write-timeout-ms` | `writeTimeoutMs` | `5000` | sessions / turns / close |
| `recall.k` | `recall.k` | `8` | recall 条数 |
| `recall.fetch-soul-snapshot` | `recall.fetchSoulSnapshot` | `true` | AI 大脑读侧是否 GET soul |
| `cache.user-ttl-days` | `cache.userTtlDays` | `30` | 个人缓存 TTL |
| `channel.zxh2-enabled` | `channel.zxh2Enabled` | `true` | ZXH2 子开关 |
| `channel.openclaw-enabled` | `channel.openclawEnabled` | `true` | OpenClaw 子开关 |

### 4.3 注入 ZXH2（`Zxh2Channel`）— 已确认字段方案

在 `handleParams` / `handleParamsChatChannel` 组装完 `agent_data` 基础字段后，调用 `EngramMemoryOrchestrator.prepareTurn()`，再由 `EngramPromptInjector.applyToZxh2AgentData(agentData, context)` 写入 **`agent_data` 内** 的两个子对象。

**不修改** `role_name`、`role_settings`、`model_name`、`temperature` 等既有字段；**不**向顶层 `params` 追加 `user_soul` / `user_memory`。

#### 4.3.1 请求体结构（`llmParams2.json` / 猪小慧 2.0）

```json
{
  "agent_data": {
    "role_name": "pig_farm_assistant",
    "role_settings": "你的名字叫小慧慧。你的职责是回复我猪场相关问题。",
    "model_name": "gpt-3.5-turbo-16k-0613",
    "temperature": "0",
    "user_soul": {
      "narrative": "用户是一位经营管理者，关注存栏、成本和异常归因，偏好先给结论再给数据口径。",
      "guardrails": "涉及排行榜时必须按真实数值严格排序；证据不足时明确说明。",
      "engrams": [
        {
          "id": "mem_1",
          "category": "preference",
          "content": "回答经营问题时优先给结论，再给依据。",
          "tier": "core",
          "trust": 0.91,
          "salience": 0.86,
          "status": "active"
        }
      ]
    },
    "user_memory": {
      "injected_text": "【关于该用户的长期记忆，请在作答时遵循】：\n- 用户偏好先给结论，再补充数据口径\n- 用户关注存栏、成本和异常预警"
    }
  }
}
```

#### 4.3.2 字段定义

| 字段 | 类型 | Engram 来源 | 说明 |
|------|------|-------------|------|
| `agent_data.user_soul` | object | `GET /v1/soul` | 用户 Soul 聚合视图；猪小慧侧用于画像、护栏与结构化长期记忆 |
| `agent_data.user_soul.narrative` | string | `/v1/soul` | 用户画像叙述；无数据时为 `""` |
| `agent_data.user_soul.guardrails` | string | `/v1/soul` | 行为护栏；无数据时为 `""` |
| `agent_data.user_soul.engrams` | array | `/v1/soul` | 长期记忆条目列表；无数据时为 `[]` |
| `agent_data.user_memory` | object | `POST /v1/recall` | 与当前问题相关的召回记忆 |
| `agent_data.user_memory.injected_text` | string | `/v1/recall` | 可直接注入 prompt 的召回文本；无相关记忆时为 `""` |

`engrams` 单条字段与 [Soul 接口文档](./Soul相关调用全流程与接口文档.md) §6.2 一致：`id`、`category`、`content`、`tier`、`trust`、`salience`、`status`。

#### 4.3.3 写入规则

| 场景 | 是否下发 `user_soul` / `user_memory` | 内容 |
|------|--------------------------------------|------|
| `engram.enabled=false` | **不下发** | 与现网一致 |
| **非 AI 大脑**，缓存未命中 | **不下发** | 主问答照常 |
| **非 AI 大脑**，缓存命中 | **下发** | 来自 Redis 30d 缓存 |
| **AI 大脑**，已进入 Engram 流程 | **下发** | 来自实时接口；失败时空对象/空串 |
| `fetch-soul-snapshot=false`（AI 大脑） | 下发 | `user_soul` 为 `{}` |

#### 4.3.4 代码位置

```text
Zxh2Channel#handleParams / handleParamsChatChannel
  → agentData 组装 role_name / role_settings / model_name / temperature
  → engramMemoryOrchestrator.prepareTurn(webhookVo)
  → engramPromptInjector.applyToZxh2AgentData(agentData, context)
  → params.put("agent_data", agentData)
```

`Redis` 轮次 key：`chatbot:engram:turn:{feedback_id}`（写侧用，TTL 30min）。

#### 4.3.5 `feedback_id` 与 Redis 键（实现注意）

ZXH2 两条链路 `feedback_id` **口径不同**，`prepareTurn` / `completeTurn` 必须使用**当轮** `params.feedback_id`：

| 入口 | 方法 | `feedback_id` 组成 |
|------|------|-------------------|
| Bypass / 智农通 `webhook` | `handleParams` | `concatFeedbackId(messageRound, questionId)` |
| ChatChannel `webhookChatChannel` | `handleParamsChatChannel` | `concatFeedbackId(conversationId, questionId)` |

OpenClaw 无 `feedback_id` 字段，Redis 键建议用 `concatFeedbackId(conversationId, questionId)`，与 ChatChannel 对齐。

### 4.4 注入 OpenClaw（`OpenClawServiceImpl`）

OpenClaw `/v1/responses` 无 `agent_data` 字段，语义与 ZXH2 **对齐**：使用同一套 `user_soul` / `user_memory` 结构，序列化后写入 `instructions`（不污染 `role_settings` 类字段）。

在 `buildInstructions` 中，**知识库上下文之前**插入：

```
【用户 Soul 与记忆（agent_data 语义，仅供模型遵循）】
{"user_soul":{...},"user_memory":{...}}

{zsk_knowledge_context}

【业务环境参数：{...}】
```

JSON 由 `EngramPromptInjector.buildOpenClawSoulMemoryJson(context)` 生成，字段含义与 §4.3.2 完全一致。若 Engram 未参与本轮，**不插入**该块。

> 若后续 OpenClaw Gateway 支持独立 metadata 字段，可再迁移为结构化字段；当前阶段与 ZXH2 共用 `EngramTurnContext`，仅载体不同（`instructions` 文本 vs `agent_data` 对象）。

### 4.5 与快速通道的边界

| 项目 | FastChannel | ZXH2 / OpenClaw（本方案） |
|------|-------------|---------------------------|
| Engram 调用方 | AI Brain | **agenticorcha-console-service**（**仅 AI 大脑 + 生产**） |
| Token | `datasetToken` → AI Brain | AI 大脑 → Engram；非 AI 大脑 → **Redis 缓存** |
| 注入位置 | AI Brain 内部 prompt | `agent_data` / `instructions` |
| 上报 | AI Brain `turns/close` | **仅 AI 大脑** → Engram + Redis；非 AI **无写侧** |

**防重复**：当 `resolvedRoleType=10` 时不走本模块；ZXH2/OpenClaw 不走 AI Brain Engram 链路。

### 4.6 降级与 observability

| 场景 | 行为 |
|------|------|
| `engram.enabled=false` | 全跳过 |
| 非 AI 大脑，缓存未命中 | 不注入，主链路继续 |
| AI 大脑，Engram 读失败 | 不注入或空对象，**仍调模型** |
| AI 大脑，Engram 写失败 | 仍尝试写 Redis 本地摘要；打 `warn` |
| 非生产环境 | 默认不调 Engram HTTP（`enabled=false`） |

日志字段建议：`questionId`、`conversationId`、`boId`、`sessionId`、`engramLatencyMs`、`injectedTextLen`、`channelSource`。

---

## 5. 代码接入点（实施清单）

### 5.1 新增文件

| 文件 | 说明 |
|------|------|
| `core/.../engram/config/EngramProperties.java` | Apollo 配置绑定 |
| `core/.../engram/client/EngramClient.java` | HTTP 封装 |
| `core/.../engram/domain/EngramTurnContext.java` | 单轮上下文 |
| `core/.../engram/domain/EngramSoulSnapshot.java` | `/v1/soul` DTO |
| `core/.../engram/service/EngramMemoryOrchestrator.java` | prepare / complete |
| `core/.../engram/support/EngramPromptInjector.java` | 注入格式化 |
| `core/.../engram/support/EngramTokenSupport.java` | 判定 AI 大脑 / 解析 datasetToken |
| `core/.../engram/service/EngramUserCacheService.java` | 个人 soul/memory Redis，30 天 TTL |
| `core/src/test/java/.../engram/*Test.java` | 单元测试 + Mock Engram |

### 5.2 修改文件

| 文件 | 改动 |
|------|------|
| `Zxh2Channel.java` | `handleParams*` 末尾调用 `prepareTurn` + 注入 |
| `OpenClawServiceImpl.java` | `streamChat` 入口调用 `prepareTurn`；`buildInstructions` 注入；流结束 `completeTurn` |
| `ZXH2ServiceImpl.java` | 流结束调用 `completeTurn` |
| `AsyncLLMServiceImpl.java` | ZXH2 非流式回调完成时 `completeTurn` |
| `RedisConstants.java` | Engram turn 缓存 key |
| `application*.yml` / Apollo | 默认配置项说明 |

**不修改**：`FastChannel.java`、`FastChannelServiceImpl.java`、`LLMChannelFactory`（除非增加 Engram 开关日志）。

### 5.3 定时任务

`AgentTaskHandler` 经 `ScheduleDatasetTokenService` 写入 `msgInput.datasetToken`，走同一套 `LLMChannelFactory` → ZXH2/OpenClaw 时 **自动覆盖**，无需单独分支。

---

## 6. 时序（单轮 chatChannel）

1. 判定 AI 大脑（`datasetToken`） vs 非 AI 大脑。
2. **`prepareTurn`**：AI 大脑 → Engram recall+soul；非 AI 大脑 → Redis 个人缓存。
3. 注入 `agent_data` / `instructions`，调上游模型。
4. 入库 `chat_message_history`。
5. **`completeTurn`（异步，仅 AI 大脑）**：`sessions`+`turns`+`close`+刷新 Redis；非 AI 大脑 **不调用**。

---

## 7. 测试计划

### 7.1 单元 / 集成（默认，不连生产 Engram）

| 类型 | 用例 |
|------|------|
| 单元 | Mock `EngramClient`；AI / 非 AI 双路径；缓存命中/未命中 |
| 集成 | WireMock Engram：验证 **prepareTurn 不调 sessions**；**completeTurn 才 sessions→turns→close** |
| 集成 | 非 AI 大脑：prepareTurn 只读 Redis；**completeTurn 不触发任何写操作** |
| 回归 | `FastChannel` 不触发本模块 |

### 7.2 生产 Engram 联调（可选 Live IT）

Engram **仅生产环境**。测试/预发 CI **默认 Mock**；需真实联调时使用 **`@Disabled` 或 `-Dengram.live.it=true`** 的 Live IT，并配置：

- `chatbot.engram.enabled=true`
- `chatbot.engram.base-url=https://engram.nxin.com`
- 固定联调 JWT（`user_id=1673225`，勿写入 Apollo / 勿提交生产配置）

**`msgInput` 测试片段**（Live IT / 手工联调）：

```json
{
  "datasetToken": "eyJ0eXAiOiJKV1QiLCJhbGciOiJFZERTQSJ9.eyJpYXQiOjE3ODI3MTk3OTIsImV4cCI6MTc4MjcyNjk5MiwiaXNzIjoiaWBsIiwiYXVkIjoiYSRoIiwidXNlcl9pZCI6IjE2NzMyMjUiLCJlbnRlcnByaXNlX2lkIjoiODY2NDcyNjkyMDk3MDczIiwiZ3JvdXBfaWQiOiI5NTcwODg4ODEwMDAwMDAiLCJtZW51X2lkIjoiMjYwNDI5MTYzNjQ0NjMwNjcwMSIsImNoaWxkX2VudGVycHJpc2VfaWQiOiIwIiwic2V0X2RhdGUiOjAsInBlcm1pc3Npb25zIjo1Mjd9.B_Ao1H_D3lPCXqv7UdpVXxyX5k7eT3im_b5T_4-mPfU0xw7BpC06KNBTuRdlXLpTxv5SF15XPb_T9yINAEy8CA",
  "sourceKey": "ai_brain"
}
```

建议存放：`core/src/test/resources/engram/engram-live-it-msg-input.json`（或环境变量 `ENGRAM_TEST_DATASET_TOKEN`）。JWT 过期需换票后更新测试资源。

**Live IT 验收**：多轮 AI 大脑对话后，生产 `GET /v1/soul` 有更新；非 AI 大脑同 `boId` 能读到 Redis 缓存注入。

---

## 8. 分期建议

| 阶段 | 内容 | 交付 |
|------|------|------|
| **P0** | `EngramClient` + `prepareTurn`（`GET /v1/soul` + `POST /v1/recall`） | 读侧就绪 |
| **P0** | ZXH2 `agent_data.user_soul` / `user_memory` 注入 | 与猪小慧联调 |
| **P0** | `completeTurn` 接入 ZXH2 流式/回调完成点 | 写侧闭环 |
| **P1** | OpenClaw `instructions` 同结构 JSON 注入 + 流结束写侧 | 双通道对齐 |
| **P1** | Apollo 子开关、指标日志 | 可运维 |
| **P2** | `conversationId→sessionId` 长会话 + recall 传 `session_id`（Trace 召回） | 增强能力 |

---

## 9. 已确认与待复查

### 9.1 已确认

| 项 | 结论 |
|----|------|
| ZXH2 注入位置 | **`agent_data` 内** `user_soul`、`user_memory` |
| **Token** | **仅 AI 大脑** `datasetToken` 直调 Engram；**非 AI 大脑** 走 Redis 个人缓存（30d） |
| **缓存刷新** | **方案 B**：**仅 AI 大脑** completeTurn 写 Redis；非 AI **只读不写** |
| **`POST /v1/sessions`** | prepareTurn 不调；**仅 AI 大脑** completeTurn 写侧才调 |
| **部署** | Engram **仅生产**；`chatbot.engram.*` 见 §4.2 |
| OpenClaw | 同结构 JSON 写入 `instructions`（P1） |

### 9.2 待复查

1. **写侧时机**：已建议入库后 `completeTurn`（§0 #9）
2. **OpenClaw instructions 长度**：engrams 全量是否截断（P1）
3. **猪小慧空值语义**：键不存在 vs 空对象

---

## 10. 相关文档

- [Soul 相关调用全流程与接口文档](./Soul相关调用全流程与接口文档.md)
- [记忆相关调用全流程与接口文档](./记忆相关调用全流程与接口文档.md)
- [对话接口调用全流程与接口文档](./对话接口调用全流程与接口文档.md)
- [快速通道对接设计](../快速问答通道/2026-06-18-fast-channel-design.md)
- [OpenClaw 通道对接设计方案](../openclaw通道/2026-04-16-openclaw-通道对接设计方案.md)
