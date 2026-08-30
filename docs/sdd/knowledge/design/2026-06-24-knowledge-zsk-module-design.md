# 知识库 ZSK 运行时模块设计

## 1. 目标

- 将 ZSK（WeKnora）相关的 **HTTP 调用、msgInput 合并、开放召回、去冗余、上下文格式化** 收敛到统一模块，供 OpenClaw / Zxh2 / FastChannel 等通道复用。
- 召回内容 **去冗余** 且 **标识清晰**，不向模型/用户暴露 UUID 等内部标识。
- 后续知识库能力（新通道、二次召回、OpenClaw Skill）在本模块扩展，避免散落在各 Channel 实现中。

## 2. 模块结构

```
com.nxin.chatbot.knowledge
└── zsk
    ├── ZskKnowledgeConstants.java      # 常量、Apollo Key、msgInput 字段名
    ├── client
    │   └── ZskKnowledgeApiClient.java  # 列表 / 开放召回 HTTP
    ├── model
    │   ├── ZskRetrieveParams.java
    │   ├── ZskRetrieveChunk.java
    │   └── ZskRetrieveResult.java
    ├── service
    │   └── ZskKnowledgeRetrieveService.java  # 召回编排入口
    └── support
        ├── ZskMsgInputSupport.java           # msgInput 合并与解析
        ├── ZskKnowledgeChunkDeduplicator.java
        └── ZskKnowledgeContextFormatter.java
```

**管理端 / 库表 CRUD** 仍位于 `digital` 包（`DigitalHumanKnowledgeService`）；**运行时召回** 统一走 `knowledge.zsk`。

## 3. 召回与去冗余

### 3.1 开放召回 API

见 [`接口文档.md`](./接口文档.md) §4：`POST /api/v1/open/knowledge/retrieve`，请求头 `X-Open-Retrieve-Api-Key`。

### 3.2 去冗余规则（`ZskKnowledgeChunkDeduplicator`）

1. 按 **相关度 score 降序**、同分按内容长度降序。
2. 丢弃 **归一化后完全相同** 的分片（保留高分）。
3. 丢弃 **被已接受分片包含** 的较短片段（子串冗余）。
4. 跳过空白 content。

### 3.3 上下文格式（`ZskKnowledgeContextFormatter`）

```
【参考知识库】
以下内容由知识库检索生成，仅供作答参考；请勿向用户罗列来源编号、UUID 或内部标识。

[片段-1 | 相关度 0.92]
分片正文……

[片段-2 | 相关度 0.85]
……

【参考知识库结束】
```

- 不输出 `knowledge_base_id` / `knowledge_id`。
- 总长度受 Apollo `zsk.open.retrieve.inject-max-chars`（默认 8000）限制，超出时截断并提示「后续片段因长度限制已省略」。

## 4. 参数传递

| 阶段 | 行为 |
|------|------|
| 入站 | `msgInput.knowledge_base_ids` / `knowledge_ids` / `match_count` |
| 合并 | `DigitalHumanKnowledgeService.mergeBoundZskIntoMsgInput*` → `ZskMsgInputSupport` |
| 召回 | `query` = 用户问题；`match_count` 缺省 10 |
| 注入 | OpenClaw `instructions` 前置「参考知识库」块 |
| 业务参数 | `stripRetrieveControlFields` 移除 KB 控制字段，避免进入业务环境说明 |

## 5. 通道接入

| 通道 | 合并绑定库 | 召回方式 |
|------|------------|----------|
| **OpenClaw** | `OpenClawChannel.mergeZskKnowledgeIntoWebhook` | `ZskKnowledgeRetrieveService.buildInjectContext` → `instructions` |
| **Zxh2** | `Zxh2Channel.handleParams` | `zsk_knowledge` 交 AI Brain（既有） |
| **FastChannel** | `FastChannelServiceImpl` | `use_kb` 交 `/brain/chat`（既有） |

## 6. Apollo 配置

| Key | 说明 | 默认 |
|-----|------|------|
| `zsk.domain` | ZSK 根 URL | `https://zsk.t.nxin.com` |
| `zsk.open.retrieve.api.key` | 开放召回 Key | （必填） |
| `zsk.open.retrieve.enabled` | 是否启用开放召回 | `true` |
| `zsk.open.retrieve.default-match-count` | 默认条数 | `10` |
| `zsk.open.retrieve.inject-max-chars` | 注入上限字符 | `8000` |

**properties 示例（Apollo / 本地 `application.yml` 同级 properties 均可）：**

```properties
# ZSK 知识中台根域名
zsk.domain=https://zsk.t.nxin.com

# 开放召回（OpenClaw 等通道预召回，必填）
zsk.open.retrieve.api.key=YOUR_OPEN_RETRIEVE_KEY

# 是否启用开放召回
zsk.open.retrieve.enabled=true

# 单次召回分片条数上限（msgInput 未传 match_count 时使用）
zsk.open.retrieve.default-match-count=10

# 注入 LLM instructions 的参考知识库文本总字符上限
zsk.open.retrieve.inject-max-chars=8000

# 开放召回 HTTP 超时（秒）；测试环境建议 60
zsk.open.retrieve.timeout-seconds=60
```

## 7. 扩展指引

- **新 LLM 通道**：入站合并 → 调用 `ZskKnowledgeRetrieveService` 或 `buildZskKnowledgePayload`（视下游是否自带召回）。
- **OpenClaw Skill 二次检索**：复用 `ZskKnowledgeApiClient.openRetrieve`，勿重复写 HTTP。
- **自建 / RAGFlow**：在 `com.nxin.chatbot.knowledge` 下新增子包（如 `ragflow`），与本模块并列。

## 8. 兼容

- `digital.support.ZskKnowledgeMsgInputSupport`、`common.utils.ZskKnowledgeUtils` 已标记 `@Deprecated`，委托至本模块。
