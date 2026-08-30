# Engram → AI Brain External Memory 迁移设计方案

**日期**：2026-07-06  
**状态**：📋 **代码已落地**（`backend` 默认 `engram`；生产切换 `ai-brain` 待 Apollo 灰度）  
**范围**：`agenticorcha-console-service` 在 **ZXH2（`Zxh2Channel`）** 与 **OpenClaw（`OpenClawChannel`）** 将 Soul / 长期记忆后端，从 **Engram REST** 迁移至 **AI Brain 外部模型记忆接口**（`ace.nxin.com` `/brain/external/*`）  
**源码包**：`com.nxin.chatbot.engram`（迁移期保留包名，避免大面积重命名）  

**参考文档**：

| 文档 | 说明 |
|------|------|
| [../2026-07-06/外部模型记忆接入接口文档.md](../2026-07-06/外部模型记忆接入接口文档.md) | 目标 API 契约（recall / commit / sync） |
| [../2026-07-06/记忆相关调用全流程与接口文档.md](../2026-07-06/记忆相关调用全流程与接口文档.md) | AI Brain 内部 PG 记忆体系 |
| [2026-06-29-soul-memory-integration-design.md](./2026-06-29-soul-memory-integration-design.md) | 现网 Engram 对接（已落地，读侧 cache-only） |

---

## 0. 核对要点（实施前必读）

| # | 要点 | 结论 |
|---|------|------|
| 1 | **为什么要迁** | 新外部文档明确：AI Brain **不调用第三方 Engram**；记忆统一在 PG（`memory_kv` 等）。ZXH2/OpenClaw 属于「外部模型」，应走 `/brain/external/*`，与 FastChannel `/brain/chat` **共用同一套用户记忆** |
| 2 | **迁什么** | 替换 **HTTP 后端**；`user_soul` / `user_memory` **顶层键名保留**，**内部字段**在 `backend=ai-brain` 时改为 AI Brain recall 语义（见 §5.1），不再强行映射为 Engram 的 `narrative` / `injected_text` |
| 3 | **不迁什么** | `FastChannel`（仍走 `/brain/chat`）；非 AI 大脑路径（无 `datasetToken`）仍 **只读 Redis、不写**；`chat_message_history` 表结构 |
| 4 | **读侧策略（延续现网）** | **prepareTurn 仅读 Redis**；缓存未命中 **不调外部接口、不注入**（与 2026-07-02 已落地行为一致） |
| 5 | **写侧策略** | **仅 AI 大脑**（有 `datasetToken`）：`completeTurn` 异步调用 **commit** + **刷新 Redis** |
| 6 | **鉴权** | 继续使用 `msgInput.datasetToken` → `Authorization: Bearer <token>`；与 FastChannel 同源 |
| 7 | **会话映射** | `external_conversation_id` = `webhookVo.conversationId`；`source_system` 按通道区分（见 §4.2） |
| 8 | **幂等** | `external_message_id` 使用 `feedbackId`（用户消息）/ `feedbackId + ":a"`（助手消息） |
| 9 | **切换方式** | Apollo 配置 `chatbot.engram.backend`：`engram`（默认，现网）→ `ai-brain`（灰度）→ 全量后下线 Engram 客户端 |
| 10 | **回滚** | 配置切回 `engram` + 原 `base-url`；Redis 按 `schema_version` 区分快照（§5.4），回滚后由 Engram 路径重写为 `engram-v1` 格式 |

---

## 1. 背景与目标

### 1.1 背景

| 体系 | 域名 | 存储 | agenticorcha-console-service 使用情况 |
|------|------|------|--------------------------|
| **Engram** | `engram.nxin.com` | Engram 服务 | ZXH2/OpenClaw：`/v1/recall`、`/v1/soul`、`/v1/sessions/*` |
| **AI Brain 内部记忆** | `ace.nxin.com` | Postgres `memory_kv`、`memory_profile`、`behavior_rules` | FastChannel：`/brain/chat` 内部自动召回/沉淀 |

两套数据 **不互通**：用户在 AI Brain 前端维护的记忆，ZXH2 走 Engram 时读不到。  
`2026-07-06` 外部文档将 agenticorcha-console-service 定位为 **外部模型接入方**，标准流程为：

1. `POST /brain/external/memory/recall`（生成前）
2. 外部系统自调模型
3. `POST /brain/external/turns/commit`（生成后 + reflect）
4. 可选 `POST /brain/external/conversations/sync`（历史补录）

### 1.2 目标

| 编号 | 目标 | 说明 |
|------|------|------|
| M1 | **记忆数据源统一** | ZXH2/OpenClaw 与 FastChannel 共用 AI Brain PG 记忆，用户在前端 `/brain/memory` 的维护对全通道生效 |
| M2 | **字段与 AI Brain 对齐** | 顶层仍注入 `agent_data.user_soul` / `user_memory`；`backend=ai-brain` 时内部采用 **AI Brain v1 字段**（`profile`、`behavior_rules`、`memory_prefix`、`memories`、`prompt_blocks` 等），需与猪小慧 / OpenClaw 消费方同步升级 |
| M3 | **行为延续** | prepareTurn cache-only；completeTurn 异步 best-effort；失败不阻断主问答 |
| M4 | **可灰度可回滚** | 配置切换后端，支持按环境 / 比例灰度 |
| M5 | **可观测** | 日志区分 `backend=engram|ai-brain`、接口耗时、`prompt_blocks` 条数 |

### 1.3 非目标

- 不在本阶段重命名 Java 包 `engram` → `aibrain`（可后续独立重构）
- 不代理 `/brain/memory*` 管理接口（管理台仍直连 AI Brain）
- 不改造 `FastChannel`、Rasa、Dify、ClawAgent 宿主
- 不在 prepareTurn 恢复「实时调 recall」（除非产品单独要求改 cache-only 策略）
- 不实现 `conversations/sync` 全量历史迁移（列为 Phase 2 可选）

---

## 2. 现状与目标对比

### 2.1 接口映射

| 阶段 | 现网（Engram） | 目标（AI Brain External） |
|------|----------------|---------------------------|
| **读（刷缓存用）** | `POST /v1/recall` + `GET /v1/soul` | `POST /brain/external/memory/recall` |
| **写** | `POST /v1/sessions` → `POST .../turns` → `POST .../close` | `POST /brain/external/turns/commit`（`reflect=true`） |
| **历史补录** | 无 | `POST /brain/external/conversations/sync`（Phase 2） |
| **Base URL** | `https://engram.nxin.com` | `https://ace.nxin.com` |

### 2.2 注入 JSON 形态（按 backend 区分）

迁移后 **同一顶层结构** `user_soul` + `user_memory`，**内部字段两套并存**（由 `schema_version` 区分，见 §5.4）：

| 层级 | `backend=engram`（现网） | `backend=ai-brain`（目标） |
|------|--------------------------|----------------------------|
| 顶层 | `user_soul`、`user_memory` | 同左 |
| Soul 内部 | `narrative`、`guardrails`、`engrams[]` | `profile`、`behavior_rules[]`、`prompt_blocks[]`（护栏类） |
| Memory 内部 | `injected_text`（拼接字符串） | `memory_prefix`、`memories[]`、`prompt_blocks[]`（非护栏类）、`history`（可选） |

**AI Brain recall → 注入字段直通映射**（Adapter 以「结构化透传」为主，不做大块文本拼接）：

| `data.recall` 源字段 | 写入位置 |
|----------------------|----------|
| `profile` | `user_soul.profile` |
| `behavior_rules` | `user_soul.behavior_rules` |
| `prompt_blocks`（`key=behavior_rules` 或 `priority` 高于阈值） | `user_soul.prompt_blocks` |
| `memory_prefix` | `user_memory.memory_prefix` |
| `memories` | `user_memory.memories` |
| 其余 `prompt_blocks` | `user_memory.prompt_blocks` |
| `data.history` | `user_memory.history`（默认 `include_history=false` 时不写入） |

> 猪小慧 / OpenClaw 侧按 `schema_version=ai-brain-v1` 解析；外部文档推荐模型按 `prompt_blocks[].priority` 降序注入，与 `user_soul` / `user_memory` 分列展示或合并渲染均可。

### 2.3 架构对比图

```mermaid
flowchart TB
    subgraph Today["现网"]
        CS1[agenticorcha-console-service] --> R1[Redis cache]
        CS1 --> E1[engram.nxin.com /v1/*]
        FC1[FastChannel] --> AB1[ace /brain/chat]
        AB1 --> PG1[AI Brain PG]
        E1 -.-> ENDB[Engram DB]
    end

    subgraph Target["目标"]
        CS2[agenticorcha-console-service] --> R2[Redis cache]
        CS2 --> AB2[ace /brain/external/*]
        AB2 --> PG2[AI Brain PG]
        FC2[FastChannel] --> AB3[ace /brain/chat]
        AB3 --> PG2
    end
```

---

## 3. 目标架构

### 3.1 模块划分（迁移后）

```
Webhook 入口
  → Zxh2Channel / OpenClawServiceImpl
       ├─【生成前】EngramMemoryOrchestrator.prepareTurn()
       │     └─ 只读 Redis soul/memory；未命中则不注入（不调 HTTP）
       ├─ 调用上游模型（猪小慧 / OpenClaw）
       └─【生成后】EngramMemoryOrchestrator.completeTurn() [@Async，仅 AI 大脑]
             ├─ AiBrainExternalMemoryClient.commitTurn()
             └─ AiBrainExternalMemoryClient.recall() → 适配 → 写 Redis（30d）
```

| 层级 | 类 | 职责 |
|------|-----|------|
| 配置 | `EngramProperties`（扩展） | 新增 `backend`、`aiBrainBaseUrl`、`sourceSystem` 等 |
| 客户端 | `EngramClient` | **保留**，`backend=engram` 时使用 |
| 客户端 | `AiBrainExternalMemoryClient`（**新增**） | `recall` / `commitTurn` / `syncConversations` |
| 适配 | `AiBrainRecallAdapter`（**新增**） | recall 响应 → `ai-brain-v1` 结构化 `user_soul` / `user_memory` |
| 编排 | `EngramMemoryOrchestrator` | 按 `backend` 委托不同 Client；对外 API 不变 |
| 缓存 | `EngramUserCacheService` | **不变**，键名不变 |
| 注入 | `EngramPromptInjector` | **不变** |

### 3.2 目标时序

```mermaid
sequenceDiagram
    participant U as 用户
    participant CS as agenticorcha-console-service
    participant R as Redis
    participant AB as ace.nxin.com

    U->>CS: webhook 提问
    CS->>R: prepareTurn 读 soul/memory
    alt 缓存命中
        R-->>CS: user_soul + user_memory
        CS->>CS: 注入 agent_data / instructions
    else 缓存未命中
        Note over CS: 不注入、不调 HTTP
    end
    CS->>CS: 调上游模型
    U->>CS: 收到回答
    alt AI 大脑 completeTurn
        CS->>AB: POST /brain/external/turns/commit
        AB-->>CS: inserted + reflected
        CS->>AB: POST /brain/external/memory/recall
        AB-->>CS: prompt_blocks + profile + memory_prefix
        CS->>CS: AiBrainRecallAdapter
        CS->>R: SET soul + memory TTL 30d
    end
```

---

## 4. API 对接规格

### 4.1 `POST /brain/external/memory/recall`（刷缓存 / 未来可选实时读）

**调用时机（迁移后）**：

| 时机 | 是否调用 | 说明 |
|------|----------|------|
| prepareTurn | **否**（默认） | 延续 cache-only |
| completeTurn 写成功后 | **是** | 刷新 Redis |
| 联调 / 强制预热 | 可配置 | `chatbot.engram.recall.on-cache-miss=false` 保持现行为 |

**请求体（agenticorcha-console-service 约定）**：

```json
{
  "source_system": "chatbot-zxh2",
  "external_conversation_id": "<conversationId>",
  "query": "<userMsg>",
  "top_k": 8,
  "min_score": 0.3,
  "include_profile": true,
  "include_rules": true,
  "include_history": false,
  "create_conversation": true,
  "record_usage": true
}
```

| 字段 | 来源 |
|------|------|
| `source_system` | 配置或按 `RoleType`：`chatbot-zxh2` / `chatbot-openclaw` |
| `external_conversation_id` | `webhookVo.conversationId` |
| `query` | `messages.title` |
| `top_k` | `chatbot.engram.recall.k` |

**响应处理**：取 `data.recall` + 可选 `data.history`，经 `AiBrainRecallAdapter` 转为缓存 JSON。

### 4.2 `POST /brain/external/turns/commit`（写侧）

**请求体**：

```json
{
  "source_system": "chatbot-zxh2",
  "external_conversation_id": "<conversationId>",
  "title": "<conversationTitle 或 userMsg 前 20 字>",
  "user_message": {
    "external_message_id": "<feedbackId>",
    "content": "<userMsg>"
  },
  "assistant_message": {
    "external_message_id": "<feedbackId>:a",
    "content": "<assistantReply>"
  },
  "reflect": true
}
```

| 字段 | 说明 |
|------|------|
| `conversation_id` | **首轮不传**；若 recall 响应带回 `data.conversation.id` 可写入 `EngramTurnContext` 供后续 commit 使用（优化项） |
| `reflect` | 固定 `true`，对齐原 Engram `close` 后沉淀语义 |
| 幂等 | 重复 `external_message_id` 时后端 `status: skipped`，本服务视为成功 |

**替换关系**：一次 `commit` 替代 Engram 三步 `openSession` → `syncTurn` → `closeSession`。

### 4.3 `POST /brain/external/conversations/sync`（Phase 2）

用于历史会话补录、冷启动预热。不在 MVP 实现；设计预留 `AiBrainExternalMemoryClient.syncConversations()`。

---

## 5. 字段适配层

### 5.1 `ai-brain-v1` 注入契约（`backend=ai-brain`）

适配层将 `POST /brain/external/memory/recall` 的 `data` **结构化写入** Redis 与 `agent_data`，**不再**折叠为 Engram 的 `narrative` / `injected_text`。

```json
{
  "schema_version": "ai-brain-v1",
  "user_soul": {
    "profile": "用户画像要点",
    "behavior_rules": [
      "- 先说明数据口径",
      "- 异常项需给出改善建议"
    ],
    "prompt_blocks": [
      {
        "key": "behavior_rules",
        "title": "必须遵守的行为准则",
        "content": "- 先说明数据口径",
        "priority": 90
      }
    ]
  },
  "user_memory": {
    "memory_prefix": "【关于该用户的长期记忆，请在作答时遵循】：...",
    "memories": [
      {
        "id": "4bb4f2e0-1111-4222-8333-abcdef123456",
        "kind": "preference",
        "text": "回答偏好：先给结论，再展开依据",
        "trust": 0.8,
        "tier": "raw"
      }
    ],
    "prompt_blocks": [
      {
        "key": "long_term_memory",
        "title": "长期记忆",
        "content": "...",
        "priority": 70
      }
    ],
    "history": {
      "summary": null,
      "messages": []
    }
  }
}
```

| 字段 | 类型 | 来源 | 说明 |
|------|------|------|------|
| `schema_version` | string | 固定 `ai-brain-v1` | 消费方区分 Engram 旧格式 |
| `user_soul.profile` | string | `data.recall.profile` | 用户画像叙述 |
| `user_soul.behavior_rules` | string[] | `data.recall.behavior_rules` | 行为规则原文列表 |
| `user_soul.prompt_blocks` | object[] | `data.recall.prompt_blocks` 子集 | `key=behavior_rules` 或配置 `soul-prompt-block-keys` 命中项 |
| `user_memory.memory_prefix` | string | `data.recall.memory_prefix` | 长期记忆前缀文案 |
| `user_memory.memories` | object[] | `data.recall.memories` | 召回条目，字段与 `GET /brain/memory` 对齐 |
| `user_memory.prompt_blocks` | object[] | `data.recall.prompt_blocks` 余下项 | 按 `priority` 降序；模型主消费字段 |
| `user_memory.history` | object | `data.history` | 仅 `recall.include-history=true` 时写入 |

`prompt_blocks[]` 单条结构（与外部文档一致）：

| 字段 | 类型 | 说明 |
|------|------|------|
| `key` | string | 块标识，如 `behavior_rules`、`long_term_memory` |
| `title` | string | 展示标题 |
| `content` | string | 注入正文 |
| `priority` | number | 越大越靠前 |

### 5.2 `prompt_blocks` 拆分规则

1. 遍历 `data.recall.prompt_blocks`，按 `priority` **降序**排序。
2. `key == "behavior_rules"`（或命中 `chatbot.engram.ai-brain.soul-prompt-block-keys`）→ 归入 `user_soul.prompt_blocks`。
3. 其余 → 归入 `user_memory.prompt_blocks`。
4. 若 `behavior_rules` 数组非空且尚无对应 `prompt_block`，**不自动合成**字符串；保留数组供模型结构化消费（与 AI Brain `/brain/chat` 内部语义一致）。
5. `memories` 与 `memory_prefix` **独立保留**，不合并为单字段。

### 5.3 `engram-v1` 遗留契约（`backend=engram`，灰度回滚用）

```json
{
  "schema_version": "engram-v1",
  "user_soul": {
    "narrative": "",
    "guardrails": "",
    "engrams": []
  },
  "user_memory": {
    "injected_text": ""
  }
}
```

### 5.4 Redis 缓存与 `prepareTurn`

| 项 | 说明 |
|----|------|
| Redis Key | 不变：`chatbot:engram:soul:{boId}`、`chatbot:engram:memory:{boId}` |
| 存储内容 | **整段 JSON**（含 `schema_version`）；soul / memory 可分键存，注入时合并读取 |
| `prepareTurn` | 读缓存 → `EngramPromptInjector.applyToAgentData` 原样写入 `agent_data`；消费方根据 `schema_version` 分支解析 |
| 格式混用 | 同一 `boId` 切换 backend 后由新一轮 `completeTurn` 覆盖；回滚 Engram 后写回 `engram-v1` |

### 5.5 上游消费约定（ZXH2 / OpenClaw）

| 消费方 | 建议 |
|--------|------|
| **猪小慧 2.0** | `agent_data` 内识别 `schema_version`：`ai-brain-v1` 时优先渲染 `prompt_blocks`（按 `priority`），辅以 `profile` / `memories` |
| **OpenClaw** | `instructions` 前缀 JSON 同样携带 `schema_version`；可将 `user_memory.prompt_blocks` 展平为 Markdown 段落 |
| **兼容期** | 仍支持 `engram-v1` 的 `narrative` + `injected_text`，直至 Engram 后端下线 |

### 5.6 空响应与降级

| 场景 | 行为 |
|------|------|
| `status != 1` 或 HTTP 4xx/5xx | 打 WARN，**不更新 Redis**，不抛到主链路 |
| `prompt_blocks` 为空且无 profile/memory | 写入空 soul/memory 或跳过 SET（与现网 Engram 空 recall 一致） |
| commit 成功、recall 失败 | 记日志；下轮 prepareTurn 仍无新缓存（与现网一致） |

---

## 6. 配置设计

### 6.1 新增 / 扩展项（`chatbot.engram`）

| 键 | 类型 | 默认 | 说明 |
|----|------|------|------|
| `backend` | enum | `engram` | `engram` \| `ai-brain` |
| `ai-brain-base-url` | string | `""` | 生产：`https://ace.nxin.com`；`backend=ai-brain` 时必填 |
| `source-system-zxh2` | string | `chatbot-zxh2` | recall/commit 的 `source_system` |
| `source-system-openclaw` | string | `chatbot-openclaw` | 同上 |
| `recall.min-score` | number | `0.3` | 对齐外部文档 |
| `recall.include-history` | boolean | `false` | recall 请求 `include_history` |
| `recall.include-history-in-inject` | boolean | `false` | 为 `true` 时写入 `user_memory.history` |
| `ai-brain.soul-prompt-block-keys` | string[] | `["behavior_rules"]` | 划入 `user_soul.prompt_blocks` 的 `key` 列表 |
| `commit.reflect` | boolean | `true` | turns/commit |
| `commit.timeout-ms` | int | `15000` | commit 超时（写侧） |

**保留现网键**：`enabled`、`base-url`（Engram）、`recall.k`、`cache.user-ttl-days`、`channel.*`。

### 6.2 Apollo 生产示例（切换后）

```properties
chatbot.engram.enabled=true
chatbot.engram.backend=ai-brain
chatbot.engram.ai-brain-base-url=https://ace.nxin.com
chatbot.engram.recall.k=8
chatbot.engram.write-timeout-ms=15000
```

### 6.3 `isConfigured()` 逻辑调整

```text
enabled == true
AND (
  (backend == engram AND base-url 非空)
  OR (backend == ai-brain AND ai-brain-base-url 非空)
)
```

---

## 7. 代码改造清单

### 7.1 新增类

| 类 | 包路径 | 说明 |
|----|--------|------|
| `AiBrainExternalMemoryClient` | `engram.client` | HTTP：recall、commit、sync |
| `AiBrainRecallAdapter` | `engram.support` | recall 响应 → `ai-brain-v1` JSON；含 `prompt_blocks` 拆分 |
| `MemorySchemaVersion` | `engram.domain` | 常量：`engram-v1`、`ai-brain-v1` |
| `AiBrainExternalRecallRequest` 等 | `engram.domain` | 请求/响应 DTO（FastJSON2） |

### 7.2 修改类

| 类 | 改动 |
|----|------|
| `EngramProperties` | `backend`、`aiBrainBaseUrl`、recall/commit 子配置 |
| `EngramMemoryOrchestrator` | `completeTurn` / `refreshUserCacheAfterWrite` 按 backend 分支 |
| `EngramTurnContext` | 可选增加 `brainConversationId`（recall/commit 返回的本地会话 ID） |
| `application.yml` | 注释与默认值 |
| `EngramMemoryOrchestratorTest` | 双 backend 单测 |

### 7.3 不改动（契约冻结）

| 类 / 挂载点 | 原因 |
|-------------|------|
| `EngramPromptInjector` | 注入时附带 `schema_version`；`ai-brain-v1` 与 `engram-v1` 分支序列化（OpenClaw 前缀同步） |
| `Zxh2Channel` / `OpenClawServiceImpl` | 仍调 `prepareTurn` |
| `ChatMessageServiceImpl` | 仍调 `completeTurn` |
| `RedisConstants` 键名 | 避免缓存雪崩与双写键不一致 |

### 7.4 `EngramMemoryOrchestrator` 伪代码

```java
void completeTurn(...) {
    // ... 现有 gate：channel、configured、aiBrainPath、turnContext
    if (properties.getBackend() == AI_BRAIN) {
        client.commitTurn(auth, buildCommitRequest(ctx, assistantReply));
        refreshUserCacheAfterWrite(ctx.getBoId(), auth, buildRecallRequest(ctx));
    } else {
        // 现网 Engram：openSession → syncTurn → close → getSoul + recall
    }
}

void refreshUserCacheAfterWrite(...) {
    RecallResponse resp = client.recall(auth, recallRequest);
    SoulMemoryPair pair = adapter.toSoulMemory(resp);
    userCacheService.saveUserSoul(boId, pair.soul());
    userCacheService.saveUserMemory(boId, pair.memory());
}
```

---

## 8. 迁移与灰度策略

### 8.1 阶段划分

| 阶段 | 内容 | 验收 |
|------|------|------|
| **P0 开发** | 新 Client + Adapter + 单测；`backend` 默认 `engram` | `:core:test` 全绿 |
| **P1 联调** | 预发/生产 JWT 调 ace `recall` + `commit`；对比 `GET /brain/memory` | 同一用户 ZXH2 对话后，Brain 记忆列表有新增 |
| **P2 灰度** | Apollo `backend=ai-brain` 单机房或单租户 | 监控错误率、P99 写侧耗时 |
| **P3 全量** | 全环境 `ai-brain`；Engram `base-url` 保留 1 版本回滚 | 7 天无回滚 |
| **P4 清理** | 标记 `EngramClient` `@Deprecated`；文档归档 | 下一大版本删除 Engram 路径 |

### 8.2 双跑（可选，仅联调期）

不建议生产双写。联调时可脚本对比：

- 同一 `query`：`engram /v1/recall` vs `brain/external/memory/recall` 文本差异
- 同一轮对话：commit 后 `GET /brain/memory` 条数变化

### 8.3 回滚

```properties
chatbot.engram.backend=engram
chatbot.engram.base-url=https://engram.nxin.com
```

Redis 中若已有 AI Brain 适配格式缓存，Engram 路径刷新后会覆盖，无需清 Redis。

---

## 9. 测试计划

### 9.1 单元测试

| 用例 | 断言 |
|------|------|
| `AiBrainRecallAdapter` | `prompt_blocks` 拆分 + `profile` / `memories` → 预期 `ai-brain-v1` 结构 |
| `EngramPromptInjector` ai-brain | `agent_data` 含 `schema_version` 与新字段名 |
| `prepareTurn` ai-brain backend | 仍 **never** 调 HTTP（cache-only） |
| `completeTurn` ai-brain | `commitTurn` + `recall` 各 1 次；`saveUserSoul/Memory` |
| `completeTurn` commit 幂等 skipped | 不抛异常，继续 recall 刷缓存 |
| `isConfigured` | backend 分支 |

### 9.2 集成 / Live IT

新增 `AiBrainExternalMemoryLiveIntegrationTest`（`@Disabled`，`-Dengram.live.it=true` 或独立 flag）：

1. `recall` 返回 `status=1`
2. `commit` 后 `GET /brain/memory` 条数 ≥ 原条数
3. 第二轮 `prepareTurn`（先手动灌 Redis）注入非空

### 9.3 回归场景

| 场景 | 期望 |
|------|------|
| 无 `datasetToken` | prepare 读缓存；complete 跳过 |
| `enabled=false` | 全程 no-op |
| FastChannel | 不经过 `engram` 包 |
| Engram 后端回滚 | `backend=engram` 行为与迁移前一致 |

---

## 10. 风险与缓解

| 风险 | 影响 | 缓解 |
|------|------|------|
| `datasetToken` 在 ace 上权限不足 | recall/commit 401 | Live IT 前置；失败降级与现网一致 |
| commit 慢于 Engram 三步 | 写侧线程占用 | 保持 `@Async`；超时 15s；独立线程池监控 |
| 字段语义不完全等价 | 模型回答风格变化 | 结构化 `prompt_blocks` 对齐 AI Brain；与猪小慧联调 `ai-brain-v1` |
| 首轮仍无记忆（cache-only） | 产品预期 | 文档说明；Phase 2 可选 `on-cache-miss=recall` |
| 包名仍叫 `engram` | 新人误解 | README 注明「记忆编排包，后端可配置」 |

---

## 11. 观测与日志

建议统一前缀 `[engram]`，增加 `backend=` 字段：

```text
[engram] completeTurn start backend=ai-brain feedbackId=... conversationId=...
[engram] commitTurn ok elapsedMs=... inserted=2 reflected=1
[engram] recall ok elapsedMs=... promptBlocks=3 injectedTextLen=...
[engram] refreshUserCache ok boId=...
```

指标（可选接入 Prometheus）：

- `engram_complete_turn_total{backend,result}`
- `engram_complete_turn_duration_ms{backend}`
- `engram_recall_prompt_blocks_count`

---

## 12. 实施检查清单

- [x] `AiBrainExternalMemoryClient`
- [x] `AiBrainRecallAdapter` + 单测
- [x] `EngramProperties.backend` + `application.yml`
- [x] `EngramMemoryOrchestrator` 双 backend 分支
- [x] 生产联调记录（§14）
- [ ] Live IT 自动化（`AiBrainExternalMemoryLiveIntegrationTest`）
- [ ] 更新 [2026-06-29 设计](./2026-06-29-soul-memory-integration-design.md) 状态
- [x] 更新 [engram README](../README.md)
- [ ] 生产 Apollo 灰度 `backend=ai-brain` 与回滚演练

---

## 14. 生产联调记录

### 14.1 2026-07-06（首次，external 未发布）

| 接口 | HTTP | 备注 |
|------|------|------|
| `/brain/external/memory/recall` | 404 | ace 尚未发布 |
| `GET /brain/memory` | 200 | PG 有 1 条记忆 |
| Engram `/v1/recall` | 200 | `injected_text` 空，与 PG 不同步 |

### 14.2 2026-07-08（external 已发布，user_id=1673225）

参数：`conversationId=C19981cfe32444b8fa52e0499afa8a3b8`，`source_system=chatbot-zxh2`。

| 步骤 | 接口 | HTTP | 要点 |
|------|------|------|------|
| 1 | `POST /brain/external/memory/recall`（query=你好） | 200 | `prompt_blocks: []`；创建映射 `brain id=85cdf79f-...` |
| 2 | `POST /brain/external/turns/commit` | 200 | `inserted: 2`，`reflected: 1` |
| 3 | `POST /brain/external/memory/recall`（query=查本月猪场存栏） | 200 | 命中 `memories` + `prompt_blocks`（`long_term_memory`, priority=70） |
| 4 | `commit` 幂等重试 | 200 | `inserted: 0`，`status: skipped` |
| 对照 | Engram recall/soul | 200 | 仍为空 |

**Apollo 灰度建议**：

```properties
chatbot.engram.enabled=true
chatbot.engram.backend=ai-brain
chatbot.engram.ai-brain-base-url=https://ace.nxin.com
```

---

## 13. 版本记录

| 日期 | 版本 | 说明 |
|------|------|------|
| 2026-07-08 | v1.2 | 代码落地：`backend=ai-brain`；§14 生产联调记录 |
| 2026-07-06 | v1.1 | `user_soul` / `user_memory` 内部改为 `ai-brain-v1` 字段；新增 `schema_version` 与 Engram 遗留格式并存 |
| 2026-07-06 | v1.0 | 初版：Engram → AI Brain External 迁移范围、接口映射、适配层、灰度与测试 |
