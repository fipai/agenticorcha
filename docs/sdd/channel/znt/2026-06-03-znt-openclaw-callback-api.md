# 爱思 OpenClaw × 智农通 — 回调与推送接口说明

> 版本：2026-06-03  
> 服务：agenticorcha-console-service  
> Host：测试 `https://chatapi.t.nxin.com` · 生产 `https://chatapi.nxin.com` · 本地 `https://127.0.0.1:443`

---

## 1. 总览

```mermaid
flowchart LR
  subgraph inbound["入站（对话）"]
    ZNT[智农通 APP / 公众号] --> WH["/api/con/v1/webhooks/rest/webhook"]
    WH --> OC[OpenClawChannel]
    OC --> GW[OpenClaw Gateway]
    OC --> BYPASS["runNextStepWithZntBypass → ZNT/im-hook"]
  end

  subgraph push["出站（主动推送）"]
    CRON[OpenClaw 插件 / Cron] --> PUSH["/api/portal/channel/znt/v1/push/proactive"]
    PUSH --> MC[MessageService.sendZntHtmlMessage]
    MC --> ZNT
  end

  subgraph gwcb["Gateway 就绪回调"]
    GW --> CB["/api/openclaw/v1/gateway/callback"]
    CB --> PENDING[消费 pending 队列 → streamChat]
  end
```

| 类型 | 路径 | 方向 | 协议 |
|------|------|------|------|
| 智农通对话入站 | `POST /api/con/v1/webhooks/rest/webhook` | ZNT → chatbot | JSON + SysResult |
| Bypass 对话（CAS） | `POST /api/con/bypass/v1/webhooks/rest/webhook` | 前端 → chatbot | JSON + SSE |
| OpenClaw Gateway 回调 | `POST /api/openclaw/v1/gateway/callback` | Gateway → chatbot | JSON + SysResult |
| 主动 HTML 推送 | `POST /api/portal/channel/znt/v1/push/proactive` | OpenClaw/Cron → chatbot | JSON + Bearer → **[独立文档](./2026-06-03-znt-push-proactive-api.md)** |

---

## 2. 智农通对话入站

### 2.1 接口

```
POST {host}/api/con/v1/webhooks/rest/webhook
Content-Type: application/json
```

实现：`ConversationController#webhook`  
智农通消息主链路入口；`type=1` 时由 `LLMChannelFactory` 路由至 `OpenClawChannel`。

### 2.2 请求体（WebhookVo 核心字段）

| 字段 | 类型 | 必填 | 说明 |
|------|------|------|------|
| `code` | string | 是 | 公众号 accountId，如 `739` |
| `type` | int | 是 | 通道类型，`1` = OpenClaw |
| `boId` | string | 是 | 智农通用户 ID |
| `sender` | string | 是 | 发送方标识（含 boId 组合） |
| `message` / `text` | string | 是 | 用户消息 |
| `appId` | string | 否 | OpenIM/im-hook 应用 ID；有值且配置了 im-hook 时走 im-hook |
| `questionId` | string | 否 | 问题 ID |
| `messageRound` | string | 否 | 会话轮次 |
| `sseChannel` | string | 否 | SSE 通道标识 |

### 2.3 响应

```json
{ "code": 0, "msg": "OK", "data": { ... }, "success": true }
```

### 2.4 出站（对话回复 → 智农通）

OpenClaw 流式回复经 `AbstractChannel#runNextStepWithZntBypass` 双推：

- **SSE**：原有前端通道
- **ZNT**：`AsyncLLMService.sendModelReplyToZnt` → `ZntServiceProperties.sendChatCallback`

| 事件 | CallbackType | 是否推 ZNT |
|------|--------------|------------|
| 流式片段 | `GENERATING` | 是 |
| 最终回复 | `REPLY` | 是 |
| 结束 | `FINISH` | 是 |
| 排队/就绪提示 | `GENERATING` | 是（pending / callback 就绪） |

**im-hook vs legacy**（由 chatbot 配置决定，非 OpenClaw 侧分支）：

| 条件 | 路由 |
|------|------|
| 解析出 `appId ≠ null` 且 `im-hook.host` 已配置 | im-hook 回调 |
| 否则 | `zntservice.host` legacy 数字人回调 |

---

## 3. OpenClaw Gateway 就绪回调

### 3.1 接口

```
POST {host}/api/openclaw/v1/gateway/callback
POST {host}/api/portal/v1/gateway/callback   （兼容别名）
Content-Type: application/json
```

实现：`OpenClawCallbackController#gatewayCallback`

### 3.2 请求体

| 字段 | 类型 | 必填 | 说明 |
|------|------|------|------|
| `user_id` | string | 是 | 网关用户域，如 `164#1673225` 或裸 userId |
| `system_id` | string | 否 | 系统 ID，默认 `164` |
| `k8s_state` / `k8sState` | int | 否 | `2` = 就绪 |
| `base_url` / `baseUrl` | string | 否 | Gateway OpenAI 兼容地址 |
| `api_key` / `apiKey` | string | 否 | Gateway API Key |
| `task_id` / `taskId` | string | 否 | 任务 ID |
| `message` | string | 否 | 状态描述 |

**就绪条件**（`OpenClawGatewayStatusResponse.isReady()`）：

```
k8s_state == 2 && base_url 非空 && api_key 非空
```

### 3.3 处理流程

1. 解析 `user_id` → 更新 `user_openclaw_binding`
2. 若未就绪 → 仅记录日志，返回 ok
3. 若就绪 → 消费 pending 队列，推送「服务已就绪」到 ZNT（bypass），并调用 `OpenClawService.streamFromPending`

### 3.4 响应

```json
{ "code": 0, "msg": "OK", "data": "ok", "success": true }
```

### 3.5 chatbot 侧配置（Apollo）

| Key | 说明 |
|-----|------|
| `openclaw.k8s-gateway.enabled` | 是否启用 K8S 网关模式 |
| `openclaw.gateway.status-url` | 查询网关状态 URL |
| `openclaw.gateway.back-url` | 本回调完整 URL，供网关在就绪后 POST |
| `openclaw.callback.ip-whitelist.*` | IP 白名单（当前代码中校验已注释，可按环境启用） |

**back-url 示例**：

```
https://chatapi.t.nxin.com/api/openclaw/v1/gateway/callback
```

---

## 4. 主动 HTML 推送（定时任务）

完整接口规格（鉴权、请求/响应、dedupe、错误码、配置、curl、OpenClaw 插件）见独立文档：

**[2026-06-03-znt-push-proactive-api.md](./2026-06-03-znt-push-proactive-api.md)**

| 路径 | 用途 |
|------|------|
| `POST /api/portal/channel/znt/v1/push/proactive` | 主动 HTML 推送 |
| `POST /api/channel/znt/v1/push/proactive` | 兼容旧路径 |

要点：Bearer 鉴权；`receiverUserId` 必填；`humanCode` 可省略（走 Apollo）；经 MC 发送 HTML 整包，不走 im-hook。

---

## 5. 其他接口 curl 示例

### 5.1 Gateway 回调（模拟）

```bash
curl -X POST "https://chatapi.t.nxin.com/api/openclaw/v1/gateway/callback" \
  -H "Content-Type: application/json" \
  -d '{
    "user_id": "164#1673225",
    "k8s_state": 2,
    "base_url": "http://127.0.0.1:18789/v1",
    "api_key": "<gateway-token>",
    "task_id": "task-demo"
  }'
```

---

## 6. 相关文档

| 文档 | 说明 |
|------|------|
| [主动 HTML 推送 API](./2026-06-03-znt-push-proactive-api.md) | `/push/proactive` 完整规格 |
| [联调测试记录](./2026-06-03-znt-openclaw-test-record.md) | T0–T5 测试执行记录 |
| [通道设计](./2026-06-03-znt-channel-revised-design.md) | v2 架构与实施计划 |
