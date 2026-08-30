# 智农通主动 HTML 推送 API

> 版本：2026-06-04（推送改走 callbackV2 + 爱思 claw 推送会话）  
> 服务：agenticorcha-console-service  
> Host：测试 `https://chatapi.t.nxin.com` · 生产 `https://chatapi.nxin.com` · 本地 `https://127.0.0.1:443`  
> 关联：[回调与对话接口说明](./2026-06-03-znt-openclaw-callback-api.md) · [联调测试记录](./2026-06-03-znt-openclaw-test-record.md) · [通道设计](./2026-06-03-znt-channel-revised-design.md) · [终版设计手册](./2026-06-04-znt-openclaw-终版设计与运维手册.md) · **[插件安装与定时推送指南](./2026-06-04-znt-openclaw-插件安装与定时推送指南.md)**

面向 **OpenClaw `@nxin/znt-push` 插件 / chatbot 内部 Schedule** 的出站能力：将推送内容经 **智农通数字人 callbackV2** 送达 APP，与对话 bypass 同一套 `ReplyData` 形态；**不走 MC `sendZntHtmlMessage`**，**不经过 im-hook**。

实现链路：

`ZntChannelPushController` → `ZntChannelPushServiceImpl` → `ZntPushConversationService`（`conversation_type=3` 会话）→ `ZntServiceProperties.sendChatCallbackV2`（`POST {zntservice.host}/account/v5/digitalPeopleMessage/callbackV2.action`）

---

## 1. 环境与 Base URL

| 环境 | `{host}` |
|------|----------|
| 测试 | `https://chatapi.t.nxin.com` |
| 生产 | `https://chatapi.nxin.com` |
| 本地 dev | `https://127.0.0.1:443`（自签证书，curl 需 `-k`） |

---

## 2. 接口一览

| 接口 | 方法 | 路径 | 用途 |
|------|------|------|------|
| **主动推送** | POST | `/api/portal/channel/znt/v1/push/proactive` | 测试 / 生产 / 本地统一入口 |
| **兼容路径** | POST | `/api/channel/znt/v1/push/proactive` | 同上（旧路径） |

测试与生产**仅 Host 与 Bearer token 不同**（见 §1、§9）。OpenClaw 插件**不传 `humanCode`**，身份由 Apollo `znt.channel.aisiclaw.human-code` 解析。

---

## 3. 鉴权

| 项 | 说明 |
|----|------|
| 方式 | HTTP Header `Authorization: Bearer <token>` |
| token 来源 | Apollo / YAML：`znt.channel.push.token` |
| 大小写 | `Bearer` 前缀**不区分大小写**；前缀后 token 会 `trim()` |
| 未配置 token | 服务端 `push.token` 为空时，**所有请求拒绝**，日志 `[znt-push] push token not configured` |
| 失败响应 | HTTP **200**，body `code=-1`，`msg=unauthorized` |

**请求头示例**

```http
POST /api/portal/channel/znt/v1/push/proactive HTTP/1.1
Host: chatapi.t.nxin.com
Authorization: Bearer your-push-token-here
Content-Type: application/json; charset=utf-8
```

---

## 4. 请求体（JSON）

Content-Type：`application/json`（UTF-8）。

### 4.1 字段说明

| 字段 | JSON 类型 | 必填 | 默认值 | 约束与语义 |
|------|-----------|------|--------|------------|
| `receiverUserId` | string | **是** | — | 智农通用户 **boId**（接收方）。空或省略 → `receiverUserId is required` |
| `humanCode` | string | 否 | Apollo `znt.channel.aisiclaw.human-code` | 数字人 code。请求值优先于 Apollo；两者皆空 → `humanCode is required when znt.channel.aisiclaw.human-code is not configured` |
| `title` | string | 否 | `"通知"` | 推送标题，会 `trim()` |
| `content` | string | 否 | `""` | HTML 正文，原样传给 MC（可含 `<p>`、`<br>` 等） |
| `bizType` | string | 否 | — | **仅调用方语义**（如 `openclaw_znt_push_test`），当前服务端不落库、不参与路由 |
| `bizId` | string | 否 | — | **仅调用方语义**，建议与 Cron 任务 ID 对齐，便于对账 |
| `dedupeKey` | string | 否 | — | 幂等键；见 §7。省略则**不做** dedupe |

### 4.2 身份解析（humanCode）

```
1. 若 body.humanCode 非空 → 使用 trim 后的请求值
2. 否则 → 读取 znt.channel.aisiclaw.human-code
3. 仍为空 → 业务错误（IllegalArgumentException）
4. getPortalDigitalHumanByCode(humanCode)
5. human == null 或 human.accountId == null → 拒绝推送
   日志：[znt-push] human-code/account mismatch, humanCode={}
   响应：digital human has no bound official account
6. 使用 human.accountId 作为 MC 公众号 ID 发送
```

**pushKey**（响应与日志）：`{humanCode}:{receiverUserId}`

### 4.3 请求示例

**最小（OpenClaw 插件推荐）**

```json
{
  "receiverUserId": "1673225",
  "title": "爱思Claw推送测试",
  "content": "<p>定时任务完成</p>"
}
```

**完整（含幂等与业务追踪）**

```json
{
  "receiverUserId": "1673225",
  "title": "爱思Claw推送测试",
  "content": "<p>定时任务完成</p>",
  "bizType": "openclaw_znt_push_test",
  "bizId": "cron-20260603-001",
  "dedupeKey": "dh02026042114360001:1673225:cron-20260603-001"
}
```

**多租户覆盖 humanCode（Cron 场景）**

```json
{
  "humanCode": "dh02026042114360001",
  "receiverUserId": "1787161",
  "title": "通知",
  "content": "<p>hello</p>"
}
```

---

## 5. 处理流程

### 5.1 推送会话（conversation_type=3）

| 规则 | 说明 |
|------|------|
| 粒度 | **每个用户 + 每个数字人** 仅一条推送会话 |
| `conversation_type` | `3`（爱思 claw 消息推送） |
| 会话标题 | `爱思claw信息推送` |
| `replyId` | 等于 `conversation_id`；后续推送复用同一会话 |
| 会话历史 | 每次推送写入 `chat_message_history`（assistant / markdown，`source=znt_push_proactive`） |

### 5.2 callbackV2 请求体（ReplyData）

| 字段 | 必填 | 说明 |
|------|------|------|
| `type` | 是 | 固定 `reply` |
| `text` | 是 | 推送正文（HTML 或 Markdown） |
| `textType` | 是 | 固定 `markdown`（默认） |
| `text` | 是 | Markdown 正文；入参 HTML 会先 strip 标签再拼标题 |
| `userId` | 是 | 接收方 boId（Long） |
| `accountId` | 是 | 数字人绑定公众号 ID（字符串） |
| `accountJid` | 是 | 数字人 `jid` |
| `customs.humanCode` | 是 | 数字人 code |
| `customs.sseChannel` | 是 | 固定 `2`（BYPASS 旁路） |
| `customs.replyId` | 是 | 推送会话 ID |
| `messageRound` | 否 | 不传 |
| `questionId` | 否 | 不传（ZNT 侧可自动生成） |

Apollo / YAML：

```properties
zntservice.callbackV2=/account/v5/digitalPeopleMessage/callbackV2.action
```

### 5.3 时序

```mermaid
sequenceDiagram
  participant Client as OpenClaw / Cron
  participant API as ZntChannelPushController
  participant Svc as ZntChannelPushServiceImpl
  participant Conv as ZntPushConversationService
  participant DH as DigitalHumanService
  participant Redis as Redis dedupe
  participant ZNT as ZntServiceProperties callbackV2

  Client->>API: POST + Bearer + JSON
  API->>Svc: pushProactive(body)
  Svc->>DH: getPortalDigitalHumanByCode
  Svc->>Conv: resolveOrCreatePushConversationId(userId, human)
  Conv-->>Svc: conversationId (replyId)
  Svc->>ZNT: sendChatCallbackV2(ReplyData)
  Svc->>Conv: recordPushInSession(conversationId, markdown text)
  Conv->>DB: chat_message_history + 会话统计
  Svc-->>API: dedupeSkipped=false, conversationId
```

---

## 6. 响应体

HTTP 状态码恒为 **200**（业务成败看 body `code`）。

### 6.1 外层信封（SysResult）

| 字段 | 类型 | 说明 |
|------|------|------|
| `code` | int | `0` 成功；`-1` 失败 |
| `msg` | string | 成功时为 `OK`；失败时为错误描述 |
| `data` | object \| null | 成功时有值；纯失败时可能为 null |
| `success` | boolean | `code == 0` |
| `fail` | boolean | `code != 0` |

### 6.2 data 对象（成功时）

| 字段 | 类型 | 说明 |
|------|------|------|
| `pushKey` | string | `{humanCode}:{receiverUserId}` |
| `humanCode` | string | 实际使用的数字人 code |
| `accountId` | number | 数字人绑定的公众号 accountId（MC 发送用） |
| `receiverUserId` | string | 接收方 boId |
| `conversationId` | string | 爱思 claw 推送会话 ID（callbackV2 `customs.replyId`） |
| `dedupeSkipped` | boolean | `true` 表示幂等命中，**未再次回调 ZNT** |

### 6.3 成功示例（实际推送）

```json
{
  "code": 0,
  "msg": "OK",
  "data": {
    "pushKey": "dh02026042114360001:1673225",
    "humanCode": "dh02026042114360001",
    "accountId": 739,
    "receiverUserId": "1673225",
    "dedupeSkipped": false
  },
  "fail": false,
  "success": true
}
```

### 6.4 成功示例（dedupe 跳过）

```json
{
  "code": 0,
  "msg": "OK",
  "data": {
    "pushKey": "dh02026042114360001:1673225",
    "humanCode": "dh02026042114360001",
    "accountId": 739,
    "receiverUserId": "1673225",
    "dedupeSkipped": true
  },
  "fail": false,
  "success": true
}
```

---

## 7. 幂等（dedupeKey）

| 项 | 说明 |
|----|------|
| Redis Key | `chatbot:znt:push:dedupe:{dedupeKey}` |
| TTL | `znt.channel.push-dedupe-ttl-seconds`，默认 **86400**（24h）；配置 ≤0 时仍按 86400 |
| 首次请求 | Key 不存在 → 正常推送 → **写入** Redis（值为 `humanCode:receiverUserId`） |
| 重复请求 | Key 已存在 → **不调用** `sendZntHtmlMessage`，返回 `dedupeSkipped=true` |
| 推荐格式 | `{humanCode}:{receiverUserId}:{bizId}`，避免跨用户/跨数字人冲突 |

---

## 8. 错误码与场景

| # | 触发条件 | HTTP | code | msg（典型） | 是否调 MC |
|---|----------|------|------|-------------|-----------|
| E1 | 无 `Authorization` 或 token 不匹配 | 200 | -1 | `unauthorized` | 否 |
| E2 | 服务端未配置 `push.token` | 200 | -1 | `unauthorized` | 否 |
| E3 | body 为 null | 200 | -1 | `request is required` | 否 |
| E4 | 缺 `receiverUserId` | 200 | -1 | `receiverUserId is required` | 否 |
| E5 | humanCode 无法解析 | 200 | -1 | `humanCode is required when znt.channel.aisiclaw.human-code is not configured` | 否 |
| E6 | 数字人不存在或无 accountId | 200 | -1 | `digital human has no bound official account` | 否 |
| E7 | MC 发送异常等未捕获错误 | 200 | -1 | `push failed: ...` | 可能已部分调用 |
| S1 | 正常推送 | 200 | 0 | `OK` | 是 |
| S2 | dedupe 命中 | 200 | 0 | `OK`，`dedupeSkipped=true` | 否 |

**服务端日志关键字**

- 成功：`[znt-push] ok pushKey=..., humanCode=..., accountId=..., receiverUserId=...`
- 账号不匹配：`[znt-push] human-code/account mismatch, humanCode=...`
- dedupe：`[znt-push] dedupe skip pushKey=..., dedupeKey=...`
- MC：`【智农通公众号消息】 html 类型，boIds:...`

---

## 9. 服务端配置（Apollo / application.yml）

前缀：`znt.channel`

| Key | 类型 | 按环境取值 | 说明 |
|-----|------|------------|------|
| `aisiclaw.human-code` | string | 按环境 | 爱思 Claw 默认数字人；插件不传 humanCode 时依赖此项 |
| `push.token` | string | 测试/本地 `dev-znt-push-token`；生产 `pro-znt-push-token` | Bearer 鉴权；与 OpenClaw env `ZNT_PUSH_TOKEN` 一致 |
| `push-dedupe-ttl-seconds` | long | `86400` | dedupe Redis TTL（秒） |

本地 `application.yml` 片段：

```yaml
znt:
  channel:
    aisiclaw:
      human-code: ${ZNT_AISICLAW_HUMAN_CODE:dh02026042114360001}
    push:
      token: ${ZNT_PUSH_TOKEN:dev-znt-push-token}
    push-dedupe-ttl-seconds: 86400
```

---

## 10. 调用示例

### 10.1 测试环境

```bash
curl -X POST "https://chatapi.t.nxin.com/api/portal/channel/znt/v1/push/proactive" \
  -H "Authorization: Bearer dev-znt-push-token" \
  -H "Content-Type: application/json; charset=utf-8" \
  -d '{
    "receiverUserId": "1673225",
    "title": "联调",
    "content": "<p>hello</p>",
    "bizType": "openclaw_znt_push",
    "bizId": "manual-001",
    "dedupeKey": "1673225:manual-001"
  }'
```

### 10.2 生产

```bash
curl -X POST "https://chatapi.nxin.com/api/portal/channel/znt/v1/push/proactive" \
  -H "Authorization: Bearer pro-znt-push-token" \
  -H "Content-Type: application/json; charset=utf-8" \
  -d '{
    "receiverUserId": "1673225",
    "title": "通知",
    "content": "<p>任务完成</p>"
  }'
```

### 10.3 PowerShell 脚本

- 测试环境：`scripts/2026-06-03-znt-push-test-env.ps1`
- 本地 dev：`scripts/2026-06-03-znt-push-t4.ps1`

---

## 11. OpenClaw 插件对接

插件 ID：`nxin-znt-push`（npm 测试包 `@nxin/znt-push-test`，生产包 `@nxin/znt-push`）。路径统一 **`/push/proactive`**；**不传 humanCode**。

| 配置项 | 环境变量 | 说明 |
|--------|----------|------|
| `chatbotHost` | — | 测试 `https://chatapi.t.nxin.com`；生产 `https://chatapi.nxin.com` |
| `pushPath` | — | 默认 `/api/portal/channel/znt/v1/push/proactive` |
| `receiverUserId` | `USER_ID` | 默认 boId |
| `title` / `content` | — | 两环境相同；CLI 未传参时使用 |
| `insecureTls` | — | 仅本地自签 HTTPS |
| — | `ZNT_PUSH_TOKEN` | 测试 `dev-znt-push-token`；生产 `pro-znt-push-token` |

**CLI**

```bash
openclaw znt-push run
openclaw znt-push run --receiver-user-id 1787161 --dry-run
openclaw znt-push config
```

配置片段：

- `extensions/nxin-znt-push/config/2026-06-03-openclaw-plugin-test.json`
- `extensions/nxin-znt-push/config/2026-06-03-openclaw-plugin-prod.json`

详见 v2 设计 §7.2：[2026-06-03-znt-channel-revised-design.md](./2026-06-03-znt-channel-revised-design.md)

---

## 12. 与对话回调的差异

| 维度 | 对话 bypass | 本接口主动推送 |
|------|-------------|----------------|
| 入口 | webhook 入站（见 [回调说明 §2](./2026-06-03-znt-openclaw-callback-api.md#2-智农通对话入站)） | HTTP push API |
| 出站协议 | `ReplyData` + im-hook / legacy | MC HTML 整包 |
| 路由键 | `webhookVo.code`（accountId） | `humanCode + receiverUserId` |
| 会话 | 需要 `messageRound` / `questionId` | 不需要 |
| 流式 generating | 支持 | **不支持** |
| appId / im-hook | 参与路由 | **不参与** |
| OpenClaw 插件 | 不涉及 | `nxin-znt-push`（`@nxin/znt-push-test` / `@nxin/znt-push`） |
