# 智农通 × 爱思 OpenClaw 修正设计方案（v2）

> 取代 v1 中「OpenClaw znt-channel 插件 + Bridge 双通道」方案。  
> v1 文档：[2026-06-03-znt-openclaw-channel-detailed-design.md](./2026-06-03-znt-openclaw-channel-detailed-design.md)（**对话部分已作废**）  
> **运维入口**：[终版设计手册](./2026-06-04-znt-openclaw-终版设计与运维手册.md) · **[插件安装与定时推送指南](./2026-06-04-znt-openclaw-插件安装与定时推送指南.md)**

---

## 0. 方案摘要

| 能力 | 做法 | 状态 |
|------|------|------|
| **对话** | 现有 ZNT webhook → `OpenClawChannel` → `OpenClawServiceImpl` 流式 + BYPASS 双推 ZNT/im-hook | **已实现** |
| **定时推送** | `POST /api/portal/channel/znt/v1/push/proactive`（兼容 `/api/channel/...`），`humanCode + boId` | **已实现** |
| **OpenClaw 插件** | `@nxin/znt-push` / `@nxin/znt-push-test`（npm 测试/生产包）；插件 ID `nxin-znt-push`；CLI `znt-push` | — |

**唯一代码改动面（Phase 1）**：在 `SSEChannel.BYPASS` 下，`runNextStepMessageByChannel` 同步触发 `sendChatCallback`（与 ZXH2 回调路径一致），覆盖 `OpenClawServiceImpl` 全流式路径 + pending/就绪提示 + `runNextFinish` 错误路径。

**身份双轨（须保持一致）**

| 场景 | 解析键 | accountId 来源 |
|------|--------|----------------|
| 对话 | `webhookVo.code`（如 739） | DB `getDigitalHumanCacheByAccountId` |
| 推送 | Apollo `human-code` | DB `getPortalDigitalHumanByCode` → `accountId` |

Apollo `human-code` **必须**与 739 绑定的数字人为同一条记录，否则对话与推送会分裂到不同公众号。

---

## 1. 核心修正（v1 → v2）

| 项 | v1（作废） | v2（定稿） |
|----|-----------|-----------|
| 爱思 OpenClaw 对话 | Gateway + `znt-channel` 插件 + Bridge | **现有 ZNT webhook bypass 链路**，`OpenClawChannel` → `OpenClawServiceImpl` |
| 路由键 | 硬编码 accountId 725/739 | **`webhookVo.code`（公众号）→ 数字人绑定 → LLM 通道** |
| 出站缺口 | Bridge `/outbound/send` | **`OpenClawServiceImpl` 流式结束后补 ZNT 推送**（与 ZXH2 bypass 对齐） |
| 定时推送 | Bridge `/push/proactive` | **保留**，路由键改为 **`humanCode + boId`** |
| OpenClaw 插件 | 独立 npm 包 | **对话不需要**；仅 Cron 主动推送可选调 agenticorcha-console-service API |

**公众号约定（不变）**

- **725**：AI 大脑数字人绑定公众号  
- **739**：爱思 OpenClaw 数字人绑定公众号  

二者均走 `/api/con/v1/webhooks/rest/webhook`，由 `LLMChannelFactory` 按数字人 `roleType` 分发，**无需**额外 Router。

### 1.1 身份与配置

| 标识 | 来源 | 说明 |
|------|------|------|
| **humanCode** | Apollo `znt.channel.aisiclaw.human-code` | 推送默认身份；对话入站**不读** Apollo |
| **accountId** | DB 数字人绑定 | 不入 Apollo；739 为联调示例 |
| **boId** | 调用方必填 | webhook / push API / 插件 `USER_ID` |

```
739（入站 code）──DB──► digital_human（Apollo human-code 须指向同一条）
                              ├── 对话：webhookVo.code → 通道分发
                              └── 推送：humanCode + boId → sendZntHtmlMessage
```

**不做**：Apollo `account-id`、`default-bo-id`、插件内 `humanCode`。

---

## 2. 对话聊天（已通路，补 ZNT 出站）

### 2.1 现有链路（无需新建）

```mermaid
sequenceDiagram
    autonumber
    participant U as 智农通用户
    participant ZNT as ZNT/IM
    participant CC as ConversationController
    participant CS as ConversationServiceImpl
    participant F as LLMChannelFactory
    participant OC as OpenClawChannel
    participant OS as OpenClawServiceImpl
    participant GW as OpenClaw/ClawAgent

    U->>ZNT: 向公众号 739 发消息
    ZNT->>CC: POST webhooks/rest/webhook
    CC->>CS: webhookConversation
    Note over CS: messageChannel=ZNT<br/>sseChannel=BYPASS
    CS->>F: createLLMChannel(webhookVo)
    F->>OC: roleType=OPENCLAW
    OC->>OS: streamChat / streamClawAgentChat
    OS->>GW: 流式 /v1/responses 或 ClawAgent Run
    GW-->>OS: delta 流
```

**入参关键字段**

- `webhookVo.code` = 公众号 ID（739）
- `webhookVo.messageRound` = 会话线程
- `webhookVo.boId` = 用户 ID
- `messageChannel` = `znt`，`sseChannel` = `bypass`（由 `LLMChannelFactory` 设置）

### 2.2 缺口：只推 SSE、未推 ZNT

`OpenClawServiceImpl#streamChat`（约 87–139 行）及 `streamClawAgentChat` / `finishClawAgentReply` 仅调用：

```java
channel.runNextStepMessageByChannel(..., SSEChannel.getChannel(webhookVo.getSseChannel()));
```

而 `AbstractChannel#runNextStepMessageByChannel` **只** `ssePushService.push`，**不会**调 `sendChatCallback` / im-hook。

对比 **ZXH2 bypass**（`AsyncLLMServiceImpl#handleZxh2ChatCallback`）：在 `SSEChannel.BYPASS` 时，每个事件 **SSE + ZNT 双推**。

### 2.3 修复方案（定稿：方案 A）

在 `AbstractChannel` 增加 BYPASS 双推；**对齐 `handleZxh2ChatCallback`**（670–674 行：`runNextStep` + `sendChatCallback`），而非裸调 `runStepReplyZnt`。

**事件白名单（推 ZNT）**

| CallbackType | 推 ZNT | 说明 |
|--------------|--------|------|
| `generating` | 是 | delta 片段，非累积全文 |
| `reply` | 是 | 全文 markdown，**须**敏感词 |
| `finish` | 是 | 与 SSE 同型；`text` 可为 null |
| `caption` | 视产品 | 就绪/排队提示需推时纳入 |
| `end` | **否** | 仅 SSE |

> **注意**：`AsyncModelReplyServiceImpl#doReply` 对 finish 用 `CAPTION` + `"finish"` 文本，与流式 `FINISH` 型不同；OpenClaw 流式应对齐 **handleZxh2ChatCallback** 的 `ReplyData.type=finish`，联调确认 APP 兼容。

```java
// AbstractChannel — 需注入 DigitalHumanService（当前类无此依赖）
private static final Set<CallbackType> ZNT_PUSH_EVENTS = Set.of(
    CallbackType.GENERATING, CallbackType.REPLY, CallbackType.FINISH
    // caption：pending/就绪提示单独纳入或扩展白名单
);

protected void runNextStepWithZntBypass(
    WebhookVo webhookVo, CallbackType event, Scope scope,
    String contentType, String content, long sleepMs,
    SSEChannel sseChannel, DigitalHuman digitalHuman
) {
    runNextStepMessageByChannel(webhookVo, event, scope, contentType, content, sleepMs, sseChannel);
    if (!shouldPushToZnt(webhookVo, sseChannel, event)) {
        return;
    }
    String pushText = content;
    if (CallbackType.REPLY.equals(event) && StringUtils.isNotEmpty(content)) {
        String agentCode = ModerationConfigResolver.resolveDigitalHumanCode(digitalHuman, webhookVo);
        pushText = filterAnswerForChannel(webhookVo, content, agentCode);
    }
    ReplyData replyData = ReplyData.handleReplyData(webhookVo, pushText, event.getCode());
    if (StringUtils.isNotEmpty(contentType)) {
        replyData.setTextType(contentType);
    }
    asyncLLMService.sendModelReplyToZnt(replyData); // 内部 @Async → sendChatCallback
}

private boolean shouldPushToZnt(WebhookVo webhookVo, SSEChannel sseChannel, CallbackType event) {
    if (!SSEChannel.BYPASS.equals(sseChannel) || !ZNT_PUSH_EVENTS.contains(event)) {
        return false;
    }
    if (StringUtils.isEmpty(webhookVo.getCode())) {
        return false;
    }
    // 用入站已解析的 humanCode 缓存，避免每个 generating delta 打 DB
    if (StringUtils.isNotEmpty(webhookVo.getHumanCode())) {
        return true;
    }
    DigitalHuman human = digitalHumanService.getDigitalHumanCacheByAccountId(
        Long.parseLong(webhookVo.getCode()));
    return human != null && human.getAccountId() != null;
}
```

**须改动的调用点（Phase 1 清单）**

| 位置 | 现状 |
|------|------|
| `OpenClawServiceImpl#streamChat` | 仅 `runNextStepMessageByChannel` |
| `OpenClawServiceImpl#streamClawAgentChat` / `finishClawAgentReply` | 同上 |
| `OpenClawServiceImpl` 错误路径 `runNextFinish` | SSE 有，ZNT 无 |
| `OpenClawChannel` pending 提示（76 行） | 仅 SSE |
| `OpenClawCallbackServiceImpl` 就绪提示（67 行） | 仅 SSE |

**recipient_id**：`ReplyData.handleReplyData` 使用 `webhookVo.sender`（`ConversationServiceImpl` 格式化为 `{boId}_{code}_{type}_{orgId}`），非裸 boId——沿用现有 ZNT 协议，勿改。

#### 方案 B（备选，不推荐）

仅在 `OpenClawServiceImpl` 末尾手动 `runStepReplyZnt`；易漏 generating / 错误路径 / pending，且 finish 语义与方案 A 不一致。**仅作回滚备选**。

### 2.4 全局规则（新增产品约束）

> **凡绑定公众号的数字人，只要有回复事件，均应推送至智农通/im-hook。**

| 通道 | 当前状态 | 动作 |
|------|----------|------|
| ZXH2 / grpc | BYPASS 已双推 | 保持 |
| OpenClaw | **缺 ZNT** | 按 §2.3 修复 |
| Dify/Kimi 等 | 视 `messageChannel` 而定 | 审计后统一走 `runNextStepWithZntBypass` |

判定「已绑定公众号」：`webhookVo.code` 非空，且 `getDigitalHumanCacheByAccountId(code)` 返回的数字人 **`accountId` 非空**；否则不推 ZNT。

### 2.5 对话出站：im-hook 与 appId（agenticorcha-console-service 配置决定）

Phase 1 双推**不需要**为 739 单独写分支；走现有 `ZntServiceProperties#sendChatCallback` 即可，**路由由 agenticorcha-console-service 配置 + 运行时 appId 解析决定**。

```mermaid
flowchart TD
    A[runNextStepWithZntBypass] --> B[ReplyData.handleReplyData]
    B --> C[sendChatCallback]
    C --> D{ChatCallbackAppIdResolver.resolveAppId}
    D -->|appId != null| E[IMHookProperties.sendIMHookCallback]
    D -->|appId == null| F[ZntServiceProperties legacy callback]
    E --> G[im-hook 服务]
    F --> H[zntservice host + digitalPeopleMessage/callback]
```

**配置面（Spring / Apollo，按环境）**

| 配置前缀 | 作用 | 走 im-hook 条件 |
|----------|------|-----------------|
| `im-hook.host` | im-hook 服务地址 | 解析出 **appId ≠ null** 且 host/callback 已配置 |
| `im-hook.callback` | 回调路径，默认 `/api/internal/v1/chatbot/account/message-callback` | 同上 |
| `zntservice.host` + `zntservice.callback` | 智农通 legacy 数字人回调 | **appId 为空** 时的回落路径 |

**appId 来源（对话 bypass）**

1. `WebhookVo.appId`：ZNT/OpenIM 入站带入（im-hook 链路）
2. `ReplyData.handleReplyData` 复制 `webhookVo.appId`
3. 若为空，`ChatCallbackAppIdResolver` 按 `messageRound + questionId` 从 Redis/DB 还原 `WebhookVo` 再取 `appId`

**Phase 1 联调要点**

- 环境已配 `im-hook.host` 且入站 `webhookVo.appId` 有值 → 对话**自动**走 im-hook。
- 环境未配 im-hook 或入站无 `appId` → 走 legacy `zntservice` 回调。
- **风险**：`appId != null` 但 `im-hook.host` 为空时，`sendIMHookCallback` **只打日志、不回退 legacy**（消息丢失）。联调须确认 host 与 appId 成对配置。

**主动推送**：走 `sendChatCallbackV2`（ZNT callbackV2），**不经过** im-hook / MC（§3.4）。

---

## 3. 定时任务主动推送（新建能力）

对话不走 Bridge；**仅主动推送**需要新 API。

### 3.1 路由键：`humanCode + boId`

```
pushKey = {humanCode}:{boId}
```

- **humanCode**：默认取 Apollo `znt.channel.aisiclaw.human-code`；请求体可 **可选覆盖**（Cron 多租户场景）
- **boId**：**必填**，来自 `receiverUserId` 或插件 `USER_ID` / config

**解析流程**

1. `resolveHumanCode(request)`：入参 `humanCode` ?? Apollo `znt.channel.aisiclaw.human-code`；两者皆空 → 400
2. `receiverUserId`（boId）必填
3. `getPortalDigitalHumanByCode(humanCode)` → 取数字人
4. **`accountId` 为空 → 拒绝推送**，日志 `[znt-push] human-code/account mismatch, humanCode={}`，返回业务错误（**不发送**）
5. `accountId`、`jid` 非空 → 获取/创建 `conversation_type=3` 推送会话 → `ZntServiceProperties.sendChatCallbackV2(ReplyData)`（`/account/v5/digitalPeopleMessage/callbackV2.action`）

**数字人绑定校验（推送前 / 可选启动自检）**

```java
DigitalHuman human = digitalHumanService.getPortalDigitalHumanByCode(resolvedHumanCode);
if (human == null || human.getAccountId() == null) {
    log.warn("[znt-push] human-code/account mismatch, humanCode={}", resolvedHumanCode);
    return fail("digital human has no bound official account");
}
Long accountId = human.getAccountId();
```

- **不硬编码**与 739 比较；仅以 DB 中该 `humanCode` 是否绑定公众号（`accountId` 非空）为准。
- 可选：应用启动时读 Apollo `human-code` 做一次校验并 WARN，不阻断启动。

### 3.2 API：`POST /api/portal/channel/znt/v1/push/proactive`

> 兼容旧路径：`POST /api/channel/znt/v1/push/proactive`（同一 handler）。

**Request**（`humanCode` **可省略**，省略则用 Apollo；`receiverUserId` **必填**）

```json
{
  "receiverUserId": "1787161",
  "title": "定时任务完成",
  "content": "<html>...</html>",
  "bizType": "openclaw_cron",
  "bizId": "task-uuid",
  "dedupeKey": "dh02026042114360001:1787161:task-uuid"
}
```

可选覆盖：

```json
{ "humanCode": "dh02026042114360001", "receiverUserId": "1787161", ... }
```

**Response**

```json
{
  "code": 0,
  "data": {
    "pushKey": "dh02026042114360001:1787161",
    "humanCode": "dh02026042114360001",
    "accountId": 739,
    "receiverUserId": "1787161"
  }
}
```

**实现要点**

- 走 **callbackV2**（`ReplyData`，与对话 bypass 同形态；**不走 MC / im-hook**）
- 每人一条 **`conversation_type=3`** 会话，标题 `爱思claw信息推送`，`customs.replyId=conversationId`
- `dedupeKey` Redis SETNX，建议含 `humanCode:boId:bizId`，TTL 可配置（默认 24h）
- 鉴权：内网 + 服务 Token（OpenClaw Cron / chatbot Schedule 共用）
- Apollo：`zntservice.callbackV2=/account/v5/digitalPeopleMessage/callbackV2.action`

### 3.3 触发源

| 来源 | 调用方式 |
|------|----------|
| OpenClaw Gateway Cron | HTTP → `/api/portal/channel/znt/v1/push/proactive`（**无需传 humanCode**，由 chatbot Apollo 解析） |
| agenticorcha-console-service Schedule | 注入 `ZntChannelPushService` |
| 现有告警 `MessageService.sendZntAndSmsMessage` | 逐步迁移到统一 pushKey 模型 |

### 3.4 与对话回调的区别

| | 对话回复（bypass） | 定时推送 |
|--|-------------------|----------|
| 协议 | `ReplyData` + `sendChatCallback` / im-hook | `ReplyData` + **`sendChatCallbackV2`** |
| 会话 | 需 `messageRound` + `questionId` | **`conversation_type=3`** 固定会话；`replyId` 必填 |
| 流式 | 支持 `generating` | **整包一次 `reply`** |
| 路由 | `webhookVo` 上下文 | `humanCode + boId` + 数字人 `accountId/jid` |

---

## 4. 不再需要的内容（v1 作废）

- OpenClaw `znt-channel` 插件（对话场景）
- `ZntChannelRouter` 按 725/739 硬分流
- Bridge `/inbound/forward`、`/outbound/send`（对话）
- Gateway Webhook `/znt/events`
- 独立 npm `@nxin/znt-channel`（对话场景）

---

## 5. 实施计划

> **状态（2026-06-03）**：Phase 1–2 代码已落地；Phase 3 为持续审计项。

### Phase 1 — 对话 ZNT 出站（**已完成**）

1. `AbstractChannel#runNextStepWithZntBypass` + `shouldPushToZnt`（§2.3 事件白名单 + accountId 非空）
2. `OpenClawServiceImpl`：`streamChat`、`streamClawAgentChat`、`finishClawAgentReply`、错误 `runNextFinish` 全量替换
3. `OpenClawChannel` pending 提示、`OpenClawCallbackServiceImpl` 就绪提示补 ZNT
4. 联调：739 公众号一问一答；确认 `sendChatCallback` im-hook/legacy 路由（§2.5）

### Phase 2 — 定时推送 + 测试插件（**已完成**）

1. `ZntChannelPushService` + Controller（`/push/proactive`，`resolveHumanCode`）
2. 推送前校验：`getPortalDigitalHumanByCode` → **`accountId == null` 拒绝**，日志 `[znt-push] human-code/account mismatch`
3. Apollo：`znt.channel.aisiclaw.human-code` + `push.token`
5. OpenClaw `@nxin/znt-push` / `@nxin/znt-push-test`：`chatbotHost` + env `ZNT_PUSH_TOKEN`
6. dedupe + 监控 `[znt-push]`

### Phase 3 — 通道审计

1. 扫描所有 `runNextStepMessageByChannel` 在 BYPASS 下的 ZNT 缺口
2. 统一收敛到 `runNextStepWithZntBypass`

---

## 6. 验收标准

- [ ] 739 + `dh02026042114360001`：ZNT 发问（boId 由 webhook 传入）→ APP 收到 generating + reply
- [ ] 725 AI 大脑：现有链路无回归
- [ ] pending 排队 + Gateway 就绪：ZNT 均收到提示
- [ ] `runNextFinish` 错误路径：ZNT 收到错误 reply
- [ ] Apollo human-code 与 739 绑定数字人不一致：启动 WARN
- [ ] im-hook host 缺失 + appId 有值：日志可见，不静默（或 fallback）
- [ ] `/push/proactive`：数字人 **无 accountId** 时拒绝并打 `human-code/account mismatch`
- [ ] im-hook：环境配 `im-hook.host` 且入站有 `appId` 时走 im-hook；否则 legacy
- [ ] 改插件 `USER_ID` 或 curl 中 boId，新用户可收到推送
- [ ] 测试插件 Cron 或 `/api/portal/channel/znt/v1/push/proactive` 在内网 VPC 可调通
- [ ] 未绑定公众号的数字人：只 SSE，不推 ZNT（`shouldPushToZnt=false`）

---

## 7. 联调与测试（精简）

> 对话走现有 webhook；Cron 测试插件只验 HTML 推送。humanCode 仅 Apollo 配置。

### 7.1 配置清单

| Key | 示例 | 说明 |
|-----|------|------|
| `znt.channel.aisiclaw.human-code` | `dh02026042114360001` | 爱思 Claw 数字人 code，**推送默认身份**（按环境配置） |
| `znt.channel.push.token` | 测试 `dev-znt-push-token`；生产 `pro-znt-push-token` | push/proactive Bearer 鉴权（Apollo 与 OpenClaw `ZNT_PUSH_TOKEN` 一致） |
| `im-hook.host` | 按环境 | 已配且入站带 `appId` 时，对话 bypass 走 im-hook（§2.5） |
| `im-hook.callback` | `/api/internal/v1/chatbot/account/message-callback` | im-hook 回调路径 |
| `zntservice.host` / `zntservice.callback` | 按环境 | `appId` 为空时的 legacy 数字人回调 |

推送 API 完整规格：[2026-06-03-znt-push-proactive-api.md](./2026-06-03-znt-push-proactive-api.md)

### 7.2 OpenClaw 插件（`nxin-znt-push`）

**职责**：向 agenticorcha-console-service 主动推送 API 发 HTTP POST；路径统一 **`/api/portal/channel/znt/v1/push/proactive`**；**不传 `humanCode`**。

**环境差异（仅两项）**

| 项 | 测试 | 生产 |
|----|------|------|
| npm 包 | `@nxin/znt-push-test` | `@nxin/znt-push` |
| `chatbotHost` | `https://chatapi.t.nxin.com` | `https://chatapi.nxin.com` |
| `ZNT_PUSH_TOKEN` | `dev-znt-push-token` | `pro-znt-push-token` |

**插件 config 字段**

| 字段 | 说明 |
|------|------|
| `chatbotHost` | chatbot 域名（测试/生产唯一代码差异） |
| `pushPath` | 可选，默认 `/api/portal/channel/znt/v1/push/proactive` |
| `receiverUserId` | 默认 boId；env `USER_ID` 优先 |
| `title` / `content` | 默认推送文案（两环境相同）；仅 `openclaw znt-push run` 未传参时使用 |
| `insecureTls` | 仅本地自签 HTTPS |

> **插件无内置定时推送**。周期任务由 **OpenClaw Cron** 或 **chatbot Schedule** 调用 `openclaw znt-push run --title ... --content ...`，或直接 POST `/push/proactive`。

**环境变量**

| 变量 | 说明 |
|------|------|
| `USER_ID` | 覆盖 `receiverUserId` |
| `ZNT_PUSH_TOKEN` | Bearer token |

**配置片段**

- `extensions/nxin-znt-push/config/2026-06-03-openclaw-plugin-test.json`
- `extensions/nxin-znt-push/config/2026-06-03-openclaw-plugin-prod.json`

**CLI**

```bash
openclaw znt-push run
openclaw znt-push run --dry-run
openclaw znt-push config
```

**安装**

```bash
npm config set @nxin:registry https://npm.nxin.com/
openclaw plugins install @nxin/znt-push-test   # 测试
openclaw plugins install @nxin/znt-push        # 生产
openclaw plugins install --link extensions/nxin-znt-push --dangerously-force-unsafe-install
```

维护说明见 `extensions/nxin-znt-push/README.md`。Docker 联调：`extensions/nxin-znt-push/scripts/2026-06-03-install-test-env.ps1`

### 7.3 webhook 对话联调

对话联调 curl 见 §7.1 配置就绪后，对 `/api/con/v1/webhooks/rest/webhook` 发 `code=739,type=1,boId,appId?`（§2.5）。主动推送统一 `POST .../push/proactive`（见 [推送 API 文档](./2026-06-03-znt-push-proactive-api.md)）。

### 7.4 测试矩阵

| # | 场景 | humanCode | boId | 预期 |
|---|------|-----------|------|------|
| T1 | ZNT 对话 | 739 入站 → dh02026042114360001 | 请求 boId | APP 流式回复 |
| T2 | 主动推送 | Apollo human-code | 入参 receiverUserId | HTML 送达 |
| T3 | 推送缺 boId | Apollo human-code | 省略 | 400 |
| T4 | 换联调用户 | 不变（Apollo） | 改 `USER_ID` | 新用户收到 |
| T5 | Apollo 未配 human-code 且请求未传 | 空 | 任意 | 400 |
| T5b | human-code 对应数字人 **无 accountId** | Apollo/入参 | 任意 | 拒绝，`human-code/account mismatch` |
| T6 | 未绑定公众号的数字人 | 其他 code | 任意 | 不推 ZNT |
| T7 | im-hook 已配置 + 入站带 appId | — | — | 对话走 im-hook，非 legacy |
| T8 | im-hook 未配置或 appId 为空 | — | — | 对话走 zntservice legacy |

---

## 8. 方案复查：漏洞与约束

| # | 风险 | 严重度 | 处置 |
|---|------|--------|------|
| R1 | **身份双轨分裂**：对话用 `webhookVo.code`，推送用 Apollo `human-code`；配错则对话/推送落到不同公众号 | 高 | 启动自检 WARN；运维文档明确同一数字人 |
| R2 | **im-hook 静默丢消息**：`appId` 已解析但 `im-hook.host` 未配，`sendIMHookCallback` 直接 return | 高 | 联调 checklist；可选代码 fallback legacy（非 Phase 1 必须） |
| R3 | **finish 语义两套**：流式 `FINISH` vs `doReply` 的 `CAPTION+"finish"` | 中 | OpenClaw 对齐 `handleZxh2ChatCallback`；APP 联调确认 |
| R4 | **generating 洪峰**：每个 delta 一次 HTTP 回调 | 中 | 与 ZXH2 一致先全推；必要时 Apollo 节流/合并 |
| R5 | **双 @Async 乱序**：`webhookChatChannel` + `sendModelReplyToZnt` 均异步，极端情况下 finish 先于 reply | 低 | 与现有 ZXH2 同模式；观察联调日志 |
| R6 | **`runNextFinish` 错误路径**无 ZNT | 中 | Phase 1 须改为 `runNextStepWithZntBypass` |
| R7 | **pending 两阶段**（排队提示 + 就绪提示）均未推 ZNT | 中 | `OpenClawChannel` 76 行、`OpenClawCallbackServiceImpl` 67 行 |
| R8 | **空回复**：流式无 delta 仍发 `reply=""` | 低 | 可选跳过或推友好文案 |
| R9 | **推送 dedupe** 不含 humanCode 时跨数字人冲突 | 低 | dedupeKey 含 humanCode（§3.2） |
| R10 | **伪代码依赖**：`AbstractChannel` 无 `DigitalHumanService` | 实现 | Phase 1 注入或上提到调用方传入 `digitalHuman` |
| R11 | **OpenClawChannel.webhook** 同步返回 CAPTION「模型开始生成中」不推 ZNT | 低 | 与现网 ZXH2 一致；异步流开始后才有 generating |

**对话 vs 推送校验差异（有意区分）**

| 路径 | 校验 | 失败行为 |
|------|------|----------|
| 对话 bypass | `webhookVo.code` + DB 有 accountId | 不推 ZNT，SSE 仍可用 |
| 主动推送 | `humanCode` → DB `accountId` 非空 | 拒绝 API，打 `[znt-push] human-code/account mismatch` |

---

## 10. 整体测试流程

### 10.1 分层与执行顺序

```mermaid
flowchart TD
    A[T0 单元测试] --> B[T1 推送 API MockMvc]
    A --> C[T2 BYPASS 双推单测]
    D[T3 OpenClaw 插件单测] --> E[T4 本地 bootRun + curl]
    B --> E
    C --> F[T5 智农通 APP 联调]
    E --> F
```

| 层级 | 编号 | 内容 | 命令 / 入口 |
|------|------|------|-------------|
| 自动化 | **T0** | `ZntChannelPushServiceImplTest`：humanCode 解析、无 accountId 拒绝、dedupe | `gradle :core:test --tests "com.nxin.chatbot.channel.znt.*"` |
| 自动化 | **T1** | `ZntChannelPushControllerTest`：Bearer 鉴权、portal/test 路径、失败映射 | 同上 |
| 自动化 | **T2** | `AbstractChannelZntBypassTest`：BYPASS 白名单事件、非 BYPASS 跳过、敏感词过滤 | `gradle :core:test --tests "com.nxin.chatbot.llm.service.channel.AbstractChannelZntBypassTest"` |
| 自动化 | **T3** | `push-client.test.ts`：env 解析、POST Bearer | `cd extensions/nxin-znt-push && npx tsx --test src/push-client.test.ts` |
| 集成 | **T4** | 启动 core + curl 推送 | 见 §10.3 |
| 端到端 | **T5** | 智农通对话 + APP 收 HTML | 见 §7.4 矩阵 T1/T7/T8 |

**推荐顺序**：先 T0→T2→T3（全绿）→ T4（需 DB/Redis）→ T5（需真机/测试号）。

**agenticorcha-console-service 自动化命令**（本机 `gradlew` 损坏时可用已下载 Gradle 8.5）：

```bash
gradle -p agenticorcha-console-service :core:test \
  --tests "com.nxin.chatbot.channel.znt.*" \
  --tests "com.nxin.chatbot.llm.service.channel.AbstractChannelZntBypassTest"
```

### 10.2 自动化用例清单（已实现）

| 类 | 用例 | 验证点 |
|----|------|--------|
| `ZntChannelPushServiceImplTest` | resolveHumanCode | 请求 humanCode 优先于 Apollo |
| | pushProactive_rejectsWhenNoAccountId | 无 accountId → IllegalStateException |
| | pushProactive_sendsWhenBound | 正常 HTML 推送 |
| | pushProactive_skipsWhenDedupeKeySeen | dedupeKey 命中 Redis 跳过 |
| `ZntChannelPushControllerTest` | pushProactive_portalPath_requiresBearer | 无 token → fail |
| | pushProactive_portalPath_success | portal 路径 + Bearer → success |
| | pushProactive_channelPath_success | 兼容 `/api/channel/.../proactive` |
| | pushProactive_mapsNoAccountIdToFail | 业务异常 → SysResult.fail |
| `AbstractChannelZntBypassTest` | generatingOnBypass | SSE + sendModelReplyToZnt |
| | endEvent_skipsZnt | END 不在白名单 |
| | nonBypassChannel | CHAT_BOT 不推 ZNT |
| | replyFiltersSensitive | REPLY 走 filterAnswerBeforePublish |
| | resolvesHumanByAccountId | code=739 + DB 有绑定 |
| | skipsWhenAccountIdNotBound | 无绑定仅 SSE |
| `push-client.test.ts` | resolveZntPushTestConfig | USER_ID env、不传 humanCode |
| | postZntPush | Bearer + JSON body |

### 10.3 本地集成（T4）

**前置**

```yaml
# application.yml 或 Apollo
znt.channel.aisiclaw.human-code: dh02026042114360001   # 须与 739 同一条数字人
znt.channel.push.token: dev-znt-push-token
```

**启动**

```bash
./gradlew :core:bootRun
```

**推送 proactive**

```bash
curl -k -X POST "https://<host>/api/portal/channel/znt/v1/push/proactive" \
  -H "Authorization: Bearer dev-znt-push-token" \
  -H "Content-Type: application/json" \
  -d '{"receiverUserId":"1787161","title":"联调","content":"<p>hello</p>"}'
```

**预期**：`code=0`；日志 `[znt-push] ok pushKey=...`；智农通收到 HTML（T5）。

**OpenClaw 插件（可选）**

```bash
export USER_ID=1787161
export ZNT_PUSH_TOKEN=dev-znt-push-token
openclaw znt-push run --title "标题" --content "<p>正文</p>"
# 周期推送：OpenClaw Cron 或 chatbot Schedule 调用上述 CLI / POST /push/proactive（插件本身不内置定时器）
```

### 10.4 端到端对话 bypass（T5）

1. 智农通向公众号 **739** 发消息（或 curl webhook，`code=739`, `type=1`, `boId=1787161`）。
2. 观察 chatbot 日志：`[openclaw]` 流式 + `[znt-bypass]` / `sendModelReplyToZnt`。
3. APP 侧应出现 generating → reply → finish（与 SSE 旁路一致）。
4. **im-hook**：入站带 `appId` 且配置了 `im-hook.host` → 走 im-hook；否则 legacy `zntservice`（§2.5）。

### 10.5 通过标准

| 阶段 | 通过条件 |
|------|----------|
| T0–T3 | 相关 `gradle` / `pnpm test` 全绿 |
| T4 | `/push/proactive` 返回 `code=0`；错误 token / 无 accountId 明确失败 |
| T5 | 对话与主动推送均到达同一公众号绑定用户 |

---


| 文件 | 说明 |
|------|------|
| `ConversationController` | ZNT 入站 `/api/con/v1/webhooks/rest/webhook` |
| `LLMChannelFactory#createLLMChannel` | `type=1` 时 `code`=accountId(739) → 数字人 |
| `OpenClawChannel#webhookChatChannel` | 异步调 `OpenClawService.streamChat` |
| `OpenClawServiceImpl` | BYPASS 双推 ZNT/im-hook（与 SSE 并行） |
| `AsyncLLMServiceImpl#handleZxh2ChatCallback` 667–675 | BYPASS 双推参考实现 |
| `AsyncModelReplyServiceImpl#doReply` 105–107 | 最小 ZNT reply+finish 参考 |
| `ZntServiceProperties#sendChatCallback` | im-hook / legacy 分流（`ChatCallbackAppIdResolver`） |
| `IMHookProperties` | `im-hook.host` / `im-hook.callback` |
| `ChatCallbackAppIdResolver` | 解析 `ReplyData.appId` |
| `ReplyData#handleReplyData` | 复制 `webhookVo.appId` |
| `DigitalHumanService#getPortalDigitalHumanByCode` | `dh02026042114360001` → 数字人 |
| `DigitalHumanService#getDigitalHumanCacheByAccountId` | `739` → 数字人 |
| `ZntChannelPushService` / `ZntChannelPushController` | 主动 HTML 推送 `/push/proactive` |
| `extensions/nxin-znt-push` | OpenClaw 推送联调 CLI（config 见 `config/2026-06-03-openclaw-plugin-*.json`） |
