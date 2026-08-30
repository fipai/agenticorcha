# 智农通 APP × OpenClaw 通道详细设计方案

> **状态：已废止（v1）** — Bridge API、`znt-channel` 插件、Gateway `/znt/events` 等方案不再实施。  
> **现行方案**：[2026-06-03-znt-channel-revised-design.md](./2026-06-03-znt-channel-revised-design.md)（对话走现有 webhook + bypass 双推；推送走 [主动 HTML 推送 API](./2026-06-03-znt-push-proactive-api.md)）。  
> **OpenClaw 插件**：`nxin-znt-push`（npm `@nxin/znt-push-test` / `@nxin/znt-push`）。

> 基于 [2026-06-03-OpenClaw channel to ZNT APP.md](./2026-06-03-OpenClaw%20channel%20to%20ZNT%20APP.md) 展开（原始需求备忘）。  
> 下文保留 v1 设计稿供对照，**勿按此文实现**。

---

## 1. 背景与目标

### 1.1 业务场景

| 场景 | 方向 | 说明 |
|------|------|------|
| **对话聊天** | 用户 ↔ Agent | 用户在智农通 APP 向公众号发消息，获得 OpenClaw / 数字人回复 |
| **定时任务推送** | 系统 → 用户 | OpenClaw 定时任务、告警、异步任务完成后，主动推送到智农通 APP |

### 1.2 涉及系统

| 系统 | 角色 |
|------|------|
| **智农通 APP / IM 平台** | 消息入口与展示；Webhook 回调、发送 API |
| **agenticorcha-console-service** | **消息转接中枢**：ZNT 入站路由、出站统一推送、账号/域 token 校验、会话上下文 |
| **OpenClaw Gateway** | 独立 Agent 运行时；通过 `znt` channel 插件收发消息 |
| **AI 大脑数字人** | 已有 `ConversationController` + `OpenClawChannel` 链路，复用同一出站协议 |

### 1.3 设计原则

1. **共用通道协议**：入站/出站 JSON 结构与现有 `WebhookVo` / `ReplyData` 对齐，避免 ZNT 侧双套对接。
2. **agenticorcha-console-service 为唯一 ZNT 对外网关**：OpenClaw 插件不直连 ZNT 生产凭证，降低密钥扩散。
3. **按公众号 ID 分流**：两个新公众号（爱思 OpenClaw、AI 大脑）在 agenticorcha-console-service 内路由到不同后端。
4. **增量改造**：不修改 `chat_message_history` 等核心表结构；新增绑定/路由表与 Bridge API。
5. **与现有 OpenClaw 通道文档对齐**：数字人侧继续走 `docs/sdd/llm/openclaw/2026-04-16-openclaw-通道对接设计方案.md` 的 LLM 通道能力。

---

## 2. 总体架构

```mermaid
flowchart TB
    subgraph ZNT["智农通 APP / IM"]
        U[用户]
        OA1[公众号: AI大脑]
        OA2[公众号: 爱思OpenClaw]
    end

    subgraph CBS["agenticorcha-console-service（消息转接层）"]
        IN["/api/con/v1/webhooks/rest/webhook\n（现有智农通入站）"]
        ROUTER[ZntChannelRouter\n按 accountId 分流]
        BRIDGE_IN["/api/channel/znt/v1/inbound/forward\n（供插件拉取/推送入站）"]
        BRIDGE_OUT["/api/channel/znt/v1/outbound/send"]
        BRIDGE_PUSH["/api/channel/znt/v1/push/proactive"]
        DH[ConversationService\n数字人 + OpenClawChannel]
    end

    subgraph OC["OpenClaw Gateway"]
        PLUGIN[znt-channel 插件]
        AGENT[Agent 会话引擎]
    end

    U --> OA1 & OA2
    OA1 & OA2 -->|ZNT Webhook| IN
    IN --> ROUTER
    ROUTER -->|AI大脑 accountId| DH
    ROUTER -->|OpenClaw accountId| BRIDGE_IN
    BRIDGE_IN -->|HTTP POST 验签| PLUGIN
    PLUGIN --> AGENT
    AGENT --> PLUGIN
    PLUGIN -->|出站| BRIDGE_OUT
    BRIDGE_OUT -->|im-hook / ZNT callback| U
    AGENT -->|Cron/Hook 主动推送| BRIDGE_PUSH
    BRIDGE_PUSH --> U
```

### 2.1 消息流向摘要

**入站（用户提问）**

```
ZNT → agenticorcha-console-service(现有 webhook) → 路由
  ├─ AI大脑公众号 → ConversationServiceImpl（现有）
  └─ OpenClaw公众号 → Bridge 转发 → OpenClaw Gateway /znt/events
```

**出站（Agent 回复）**

```
OpenClaw 插件 outbound → agenticorcha-console-service outbound API
  → ZntServiceProperties.sendChatCallback / IMHookProperties
  → 智农通 APP
```

**主动推送（定时任务）**

```
OpenClaw Cron / agenticorcha-console-service Schedule
  → agenticorcha-console-service push API
  → MessageService.sendZntHtmlMessage 或 sendChatCallback
  → 智农通 APP
```

---

## 3. 智农通平台前置条件

| 能力 | 要求 | 用途 |
|------|------|------|
| 消息 Webhook | POST 到 agenticorcha-console-service 指定 URL | 用户发消息 |
| 发送消息 API | REST / MC XML（现有 `McUtils.postZntMessage`） | 主动推送、HTML 消息 |
| 数字人回调 | im-hook `/api/internal/v1/chatbot/account/message-callback` | 流式/异步回复（`ReplyData`） |
| 用户标识 | `boId`（userId） | 会话与推送目标 |
| 会话标识 | `messageRound` | 对齐 OpenClaw `conversationId` |
| 公众号标识 | `code` / `accountId` | 路由分流 |
| 域 token 校验 | APP 入口校验 AI 大脑域 token | 准备工作 (2) |
| 回复关联 | 支持 `questionId` / `messageRound` | 线程追踪 |

**加分项（二期）**：typing 指示、消息撤回、媒体上传下载、WebSocket 长连接。

---

## 4. agenticorcha-console-service 设计

### 4.1 模块划分

```
core/src/main/java/com/nxin/chatbot/channel/znt/
├── controller/
│   ├── ZntChannelBridgeController.java      # Bridge REST（插件调用）
│   └── ZntChannelAdminController.java       # 公众号绑定/配置（管理端）
├── service/
│   ├── ZntChannelRouterService.java         # 入站分流
│   ├── ZntChannelBridgeService.java         # 与 OpenClaw 插件协议
│   ├── ZntChannelOutboundService.java       # 出站统一封装
│   └── ZntChannelPushService.java           # 定时/主动推送
├── domain/
│   └── ZntChannelAccountBinding.java        # 公众号 → 后端类型映射
├── vo/
│   ├── ZntInboundEnvelope.java              # 入站标准信封（对齐 OpenClaw InboundEnvelope）
│   ├── ZntOutboundRequest.java
│   └── ZntProactivePushRequest.java
└── config/
    └── ZntChannelSecurityConfig.java        # Bridge API 鉴权
```

### 4.2 入站路由（改造现有入口）

**改造点**：`ConversationController#webhook` 或 `ConversationServiceImpl#webhookConversation` 入口处增加路由，**不破坏**现有数字人逻辑。

```java
// 伪代码
public SysResult<?> webhookConversation(WebhookVo webhookVo) {
    ZntRouteTarget target = zntChannelRouterService.resolve(webhookVo.getCode());
    return switch (target.backend()) {
        case DIGITAL_HUMAN -> existingWebhookConversation(webhookVo);
        case OPENCLAW_GATEWAY -> zntChannelBridgeService.forwardInbound(webhookVo);
    };
}
```

**路由规则（Apollo 可配置）**：

| 配置项 | 示例 | 说明 |
|--------|------|------|
| `znt.channel.router.openclaw-account-ids` | `801,802` | 爱思 OpenClaw 公众号 ID 列表 |
| `znt.channel.router.aibrain-account-ids` | `703,...` | AI 大脑公众号 ID 列表 |
| `znt.channel.router.default-backend` | `digital_human` | 未命中时的默认后端 |

### 4.3 Bridge API 契约

Base path: **`/api/channel/znt/v1`**  
鉴权: `Authorization: Bearer <bridge-token>`（Apollo `znt.channel.bridge.token`）  
可选: 来源 IP 白名单（内网 OpenClaw Gateway）

#### 4.3.1 入站转发 — `POST /inbound/forward`

agenticorcha-console-service 收到 ZNT webhook 后，将 OpenClaw 公众号消息转发至 Gateway 插件。

**Request（agenticorcha-console-service → OpenClaw Gateway）**

```json
{
  "eventId": "evt_uuid",
  "timestamp": 1717300000000,
  "accountId": "801",
  "accountType": "openclaw",
  "sender": {
    "userId": "1787161",
    "displayName": "张三"
  },
  "conversation": {
    "id": "message-round:$0152835189726031:$801,2158460653299560:$1725085265242",
    "kind": "direct"
  },
  "message": {
    "id": "dbf228112a4e41cebd803af74d2b6ef7",
    "type": "text",
    "text": "今日猪价怎么样？",
    "replyToId": null
  },
  "businessContext": {
    "boId": "1787161",
    "enterpriseId": "2404981",
    "groupId": "2379608",
    "systemId": "1",
    "msgInput": "{\"functionCode\":\"market_today_pig_news\"}"
  },
  "rawWebhookVo": { }
}
```

**Response**

```json
{ "code": 0, "data": "ok" }
```

Gateway 插件 HTTP 路由：`POST /znt/events`（可配置 `webhookPath`）。

#### 4.3.2 出站发送 — `POST /outbound/send`

OpenClaw 插件将 Agent 回复交给 agenticorcha-console-service，由后者调用现有 ZNT/im-hook 链路。

**Request（OpenClaw 插件 → agenticorcha-console-service）**

```json
{
  "accountId": "801",
  "recipientUserId": "1787161",
  "conversationId": "message-round:...",
  "questionId": "dbf228112a4e41cebd803af74d2b6ef7",
  "messageRound": "message-round:...",
  "eventType": "reply",
  "contentType": "markdown",
  "text": "今日各地生猪价格多数上行……",
  "replyToMessageId": "dbf228112a4e41cebd803af74d2b6ef7",
  "customs": {
    "humanCode": "openclaw-agent-1",
    "sseChannel": "bypass"
  },
  "streamPhase": "final"
}
```

**eventType 映射（对齐现有 `CallbackType`）**

| eventType | 说明 | ZNT 行为 |
|-----------|------|----------|
| `caption` | 思考/阶段提示 | sendChatCallback |
| `generating` | 流式增量 | sendChatCallback（可选，ZNT 侧可能合并展示） |
| `reply` | 完整回复 | sendChatCallback |
| `finish` | 结束 | sendChatCallback + clearUnReadNum |

**实现复用**：

- 组装 `ReplyData` → `ZntServiceProperties.sendChatCallback()`
- `appId != null` 时走 `IMHookProperties.sendIMHookCallback()`（OpenIM 链路）
- 完成后可选调用 `ZntService.clearUnReadNum()`

#### 4.3.3 主动推送 — `POST /push/proactive`

供 OpenClaw Cron、agenticorcha-console-service 定时任务、告警模块调用。

**Request**

```json
{
  "accountId": "801",
  "receiverUserIds": ["1787161", "1787162"],
  "title": "定时任务提醒",
  "content": "<html>...</html>",
  "contentType": "html",
  "bizType": "scheduled_task",
  "bizId": "task-uuid-001",
  "dedupeKey": "task-uuid-001:1787161"
}
```

**实现复用**：`MessageService.sendZntHtmlMessage()` / `sendZntAccountMsgWithName()`。

#### 4.3.4 账号探测 — `GET /accounts/{accountId}/status`

供 OpenClaw `channels status --probe` 与管理端使用。

**Response**

```json
{
  "accountId": "801",
  "label": "爱思 OpenClaw",
  "backend": "openclaw_gateway",
  "gatewayReachable": true,
  "imHookConfigured": true
}
```

### 4.4 与现有类的映射

| 现有类 | 本方案中的角色 |
|--------|----------------|
| `WebhookVo` | ZNT 入站原始载荷；路由前解析 |
| `ReplyData` | 出站标准结构；Bridge outbound 内部转换 |
| `ZntServiceProperties.sendChatCallback` | 出站最终发送 |
| `IMHookProperties` | OpenIM 数字人异步回调 |
| `MessageService.sendZntHtmlMessage` | 主动 HTML 推送 |
| `ConversationServiceImpl` | AI 大脑公众号 unchanged 路径 |
| `OpenClawChannel` / `OpenClawService` | 数字人调 OpenClaw/ClawAgent；与 Bridge **并列**，不互相替代 |

### 4.5 数据库（新增，可选）

**表名**：`znt_channel_account_binding`

| 字段 | 类型 | 说明 |
|------|------|------|
| `id` | bigint | PK |
| `account_id` | varchar(32) | 智农通公众号 ID |
| `account_name` | varchar(128) | 展示名 |
| `backend_type` | varchar(32) | `digital_human` / `openclaw_gateway` |
| `openclaw_gateway_url` | varchar(512) | 该账号专属 Gateway（可选） |
| `digital_human_code` | varchar(64) | AI 大脑绑定数字人 code |
| `app_id` | int | OpenIM appId（im-hook 路由） |
| `status` | tinyint | 1 正常 |
| `create_time` / `update_time` | datetime(3) | |

> 初版可用 Apollo 列表配置代替 DB；运营需后台管理时再落表。

### 4.6 Apollo 配置清单

| Key | 默认 | 说明 |
|-----|------|------|
| `znt.channel.bridge.enabled` | `false` | 总开关 |
| `znt.channel.bridge.token` | - | 插件与 Bridge API 共享密钥 |
| `znt.channel.bridge.gateway-base-url` | - | OpenClaw Gateway 地址 |
| `znt.channel.router.openclaw-account-ids` | - | OpenClaw 公众号 ID |
| `znt.channel.router.aibrain-account-ids` | - | AI 大脑公众号 ID |
| `znt.channel.outbound.stream-to-znt` | `false` | 是否向 ZNT 推送 generating 增量 |
| `znt.channel.push.dedupe-ttl-seconds` | `86400` | 主动推送幂等 TTL |

### 4.7 安全

1. **Bridge API**：Bearer Token + 内网 IP 白名单。
2. **Gateway Webhook**：HMAC-SHA256 签名（`X-Znt-Signature` + timestamp 防重放）。
3. **日志**：禁止打印 bridge token、ZNT certCode。
4. **幂等**：入站 `eventId` / `questionId` Redis 去重（24h）。

---

## 5. OpenClaw 插件设计（`znt-channel`）— **v1 已废止，勿实现**

> v2 不使用 IM channel 插件；OpenClaw 侧使用 `nxin-znt-push` 调用主动推送 API。见 [revised-design §7.2](./2026-06-03-znt-channel-revised-design.md)。

### 5.1 插件定位

- **插件 ID**：`znt-channel`
- **Channel ID**：`znt`
- **包名建议**：`@nxin/znt-channel`（或 `@openclaw/znt-channel` 若入 upstream 生态）
- **部署**：OpenClaw Gateway 所在环境 `openclaw plugins install`

### 5.2 项目结构

```
extensions/znt-channel/          # 或独立仓库
├── package.json
├── openclaw.plugin.json
├── src/
│   ├── index.ts                 # defineChannelPluginEntry
│   ├── channel.ts               # createChatChannelPlugin
│   ├── channel.runtime.ts       # registerFull: HTTP 路由
│   ├── client.ts                # agenticorcha-console-service Bridge HTTP 客户端
│   ├── inbound.ts               # parseInboundEnvelope → dispatchInbound
│   ├── outbound.ts              # sendText / sendMedia → Bridge outbound API
│   ├── config.ts                # 多账号 resolveAccount
│   ├── config-schema.ts
│   ├── setup-entry.ts           # openclaw channels login --channel znt
│   ├── security.ts              # 验签
│   ├── session-id.ts            # messageRound ↔ conversationId 映射
│   └── types.ts
└── tsconfig.json
```

### 5.3 openclaw.plugin.json

```json
{
  "id": "znt-channel",
  "name": "ZNT (智农通) Channel",
  "description": "Connect 智农通 official account via agenticorcha-console-service bridge",
  "channels": ["znt"],
  "activation": { "onStartup": false },
  "channelConfigs": {
    "znt": {
      "schema": {
        "type": "object",
        "additionalProperties": false,
        "properties": {
          "bridgeBaseUrl": { "type": "string" },
          "bridgeToken": { "type": "string" },
          "accountId": { "type": "string" },
          "webhookPath": { "type": "string", "default": "/znt/events" },
          "webhookSecret": { "type": "string" }
        },
        "required": ["bridgeBaseUrl", "bridgeToken", "accountId"]
      },
      "uiHints": {
        "bridgeBaseUrl": { "label": "agenticorcha-console-service Bridge URL" },
        "bridgeToken": { "label": "Bridge Token", "sensitive": true },
        "accountId": { "label": "智农通公众号 ID" }
      },
      "label": "智农通",
      "description": "智农通 APP 公众号"
    }
  },
  "configSchema": {
    "type": "object",
    "additionalProperties": false,
    "properties": {}
  }
}
```

### 5.4 channel 核心行为

#### resolveAccount

```typescript
async resolveAccount(config) {
  const client = new ZntBridgeClient(config.bridgeBaseUrl, config.bridgeToken);
  await client.probeAccount(config.accountId); // GET /accounts/{id}/status
  return { ...config, client };
}
```

#### 会话映射（messaging.resolveSessionConversation）

```typescript
// conversation.id = messageRound（与 agenticorcha-console-service 一致）
resolveSessionConversation(rawId) {
  return {
    conversationId: rawId,
    baseConversationId: rawId,
    parentConversationCandidates: [],
  };
}
```

**OpenClaw 请求体 `user` 字段**：使用 `messageRound` / `conversationId`（与现有 OpenClaw 通道设计一致）。

#### 安全策略

| 策略 | 建议值 | 说明 |
|------|--------|------|
| `dmPolicy` | `pairing` 或 `allowlist` | 生产环境建议 allowlist |
| `groupPolicy` | `disabled`（一期） | 智农通群聊二期再开 |

#### 入站（channel.runtime.ts）

```typescript
api.registerHttpRoute({
  method: "POST",
  path: "/znt/events",
  async handler(req, res) {
    if (!verifySignature(req.headers, req.body, account.webhookSecret)) {
      res.writeHead(403); res.end("invalid signature"); return;
    }
    const envelope = parseZntInbound(req.body);
    await api.runtime.inbound.process({ channel: "znt", envelope });
    res.writeHead(200); res.end("ok");
  },
});
```

`parseZntInbound` 将 Bridge forward 载荷转为 OpenClaw `InboundEnvelope`：

| Bridge 字段 | OpenClaw 字段 |
|-------------|---------------|
| `sender.userId` | `from` / `senderId` |
| `conversation.id` | `conversationId` / `sessionKey` 输入 |
| `message.text` | `body` |
| `message.id` | `messageSid` |
| `businessContext.*` | `metadata.businessContext`（供 Agent 工具） |

#### 出站（outbound.sendText）

```typescript
async sendText(account, target, { text, replyToId }) {
  await account.client.sendOutbound({
    accountId: account.accountId,
    recipientUserId: target.userId,
    conversationId: target.conversationId,
    eventType: "reply",
    contentType: "markdown",
    text,
    replyToMessageId: replyToId,
  });
}
```

**流式策略**：

- 智农通 APP **不支持**飞书式 edit 流式时：`streaming.type = "none"`，Agent 完成后一次性 `reply`。
- 若 im-hook 支持增量：可 `generating` + 最终 `reply`（受 Apollo `znt.channel.outbound.stream-to-znt` 控制）。

#### chunk 配置

```typescript
chunk: { maxLength: 2000, mode: "length" }
```

### 5.5 用户配置示例

```json5
{
  plugins: {
    entries: {
      "znt-channel": { enabled: true },
    },
  },
  channels: {
    znt: {
      bridgeBaseUrl: "https://chatbot.example.com/api/channel/znt/v1",
      bridgeToken: "${ZNT_BRIDGE_TOKEN}",
      accountId: "801",
      webhookPath: "/znt/events",
      webhookSecret: "${ZNT_WEBHOOK_SECRET}",
      dmPolicy: "allowlist",
      allowFrom: ["1787161"],
    },
  },
}
```

### 5.6 安装与运维命令

```bash
openclaw plugins install @nxin/znt-channel
openclaw channels login --channel znt
openclaw channels status --probe
openclaw gateway restart
```

---

## 6. 端到端时序

### 6.1 对话聊天（OpenClaw 公众号）

```mermaid
sequenceDiagram
    autonumber
    participant U as 智农通用户
    participant ZNT as ZNT/IM 平台
    participant CBS as agenticorcha-console-service
    participant GW as OpenClaw Gateway
    participant AG as Agent

    U->>ZNT: 发送消息
    ZNT->>CBS: POST /api/con/v1/webhooks/rest/webhook
    CBS->>CBS: ZntChannelRouter → openclaw_gateway
    CBS->>GW: POST /znt/events (Bridge forward)
    GW->>AG: inbound.process
    AG-->>GW: 生成回复
    GW->>CBS: POST /outbound/send
    CBS->>ZNT: sendChatCallback / im-hook
    ZNT-->>U: 展示回复
```

### 6.2 对话聊天（AI 大脑公众号 — 现有链路）

```mermaid
sequenceDiagram
    autonumber
    participant U as 智农通用户
    participant ZNT as ZNT/IM
    participant CBS as agenticorcha-console-service
    participant OC as OpenClaw/ClawAgent

    U->>ZNT: 发送消息
    ZNT->>CBS: webhook
    CBS->>CBS: Router → digital_human
    CBS->>OC: OpenClawChannel.streamChat
    OC-->>CBS: SSE 流式
    CBS->>ZNT: sendChatCallback（增量/最终）
    ZNT-->>U: 展示
```

### 6.3 定时任务主动推送

```mermaid
sequenceDiagram
    autonumber
    participant CR as OpenClaw Cron/Hook
    participant CBS as agenticorcha-console-service
    participant ZNT as ZNT/IM
    participant U as 用户

    CR->>CBS: POST /push/proactive
    CBS->>CBS: 幂等 dedupeKey 校验
    CBS->>ZNT: sendZntHtmlMessage
    ZNT-->>U: 公众号消息
```

---

## 7. 会话与身份映射

| 概念 | 智农通 | agenticorcha-console-service | OpenClaw |
|------|--------|-----------------|----------|
| 用户 ID | `boId` | `webhookVo.boId` | `metadata.boId` / allowFrom |
| 会话 ID | `messageRound` | `conversationId` | `user` / `sessionKey` |
| 消息 ID | `questionId` | `questionId` | `messageSid` |
| 公众号 | `code` | `webhookVo.code` | `accountId` |
| 企业上下文 | `enterpriseId/groupId` | `businessContext` | Agent 工具环境 |

**gatewayUserId**（若走 K8s 专属 OpenClaw 实例）：继续沿用 `openclaw.gateway.user-id.compose.system-ids` 规则，与 Bridge 无关。

---

## 8. 定时任务推送设计要点

### 8.1 触发源

1. **OpenClaw 内置 Cron** → 插件调用 `POST /push/proactive`
2. **agenticorcha-console-service Schedule 模块**（Redis ZSet）→ 直接调 `ZntChannelPushService`
3. **告警/业务 Action**（现有 `MessageService.sendZntAndSmsMessage`）→ 逐步迁移到统一 Push API

### 8.2 幂等与频控

- `dedupeKey` + Redis SETNX，防止重复推送。
- 按 `accountId + receiverUserId` 限流（如 60s 内同内容不重复）。

### 8.3 失败重试

- 推送失败入 Redis 延迟队列（复用 schedule 模块模式）。
- 最多重试 3 次，指数退避。

---

## 9. 分阶段实施计划

### Phase 1 — 通路打通（2 周）

- [ ] agenticorcha-console-service：`ZntChannelRouterService` + Bridge outbound API
- [ ] agenticorcha-console-service：OpenClaw 账号入站 forward 至 Gateway
- [ ] OpenClaw：`znt-channel` 插件 MVP（text 收发、验签）
- [ ] 智农通：注册爱思 OpenClaw 测试公众号
- [ ] 联调：单用户 DM 一问一答

### Phase 2 — 生产化（2 周）

- [ ] pairing / allowlist
- [ ] 入站幂等、Outbound 重试
- [ ] Apollo 全量配置、监控日志 `[znt-channel]`
- [ ] AI 大脑公众号域 token 校验（APP 侧）
- [ ] `channels status --probe` 探测

### Phase 3 — 推送与增强（按需）

- [ ] `/push/proactive` + OpenClaw Cron 对接
- [ ] 媒体消息（图片/文件）
- [ ] 群聊 `groupPolicy`
- [ ] `znt_channel_account_binding` 管理后台

---

## 10. 测试计划

| 用例 | 预期 |
|------|------|
| OpenClaw 公众号文本问答 | 用户收到 markdown 回复 |
| AI 大脑公众号问答 | 现有链路无回归 |
| 错误 accountId 路由 | 走 default-backend，可观测日志 |
| Bridge Token 错误 | 401，Gateway 不入站 |
| 重复 questionId | 幂等丢弃 |
| Gateway 不可用 | agenticorcha-console-service 返回友好提示 via ZNT |
| 主动推送 dedupe | 同 dedupeKey 只推一次 |
| im-hook appId 路由 | `ReplyData.appId` 正确时走 im-hook |

---

## 11. 监控与日志

统一前缀：`[znt-channel]`

| 场景 | 字段 |
|------|------|
| 入站路由 | `accountId`, `backend`, `boId`, `questionId`, `messageRound` |
| Bridge forward | `latencyMs`, `httpStatus`, `gatewayUrl` |
| 出站 | `eventType`, `recipientUserId`, `imHook`/`zntLegacy` |
| 推送 | `bizType`, `dedupeKey`, `receiverCount` |

---

## 12. 风险与对策

| 风险 | 对策 |
|------|------|
| ZNT 不支持流式 edit | 插件 `streaming.type=none`，最终一次性回复 |
| 双公众号路由错误 | Apollo 显式 ID 列表 + 集成测试 |
| Gateway 与 agenticorcha-console-service 网络不通 | 同 VPC / 内网 DNS；probe 告警 |
| 密钥泄露 | Bridge Token 仅 Apollo；插件用 SecretRef |
| 与现有 OpenClaw LLM 通道混淆 | 命名区分：`OpenClawChannel`=数字人调模型；`znt-channel`=IM 通道插件 |

---

## 13. 附录：与参考文档章节对照

| 参考文档章节 | 本方案落点 |
|--------------|------------|
| 插件 project 结构 | §5.2 |
| openclaw.plugin.json | §5.3 |
| channel-plugin-api | §5.4 |
| channel-runtime HTTP 路由 | §5.4 入站 |
| setup-entry | §5.6 |
| 用户 openclaw.config.json5 | §5.5 |
| agenticorcha-console-service 消息转接 | §4 全套 Bridge API |
| 两类服务共用 channel | §2 路由 + 统一 ReplyData 出站 |

---

## 14. 待确认项（评审前）

1. 爱思 OpenClaw 与 AI 大脑的**正式公众号 accountId** 各是多少？
2. OpenClaw Gateway 与 agenticorcha-console-service 是否**同集群部署**？Bridge URL 是否走公网？
3. 智农通 APP 对 **generating 增量** 是否有展示能力，还是仅最终 reply？
4. 主动推送是否必须走 **HTML 公众号消息**，还是 im-hook 卡片？
5. `znt-channel` 插件是 **独立 npm 包** 还是纳入 `openclaw-main/extensions`  bundled tree？
