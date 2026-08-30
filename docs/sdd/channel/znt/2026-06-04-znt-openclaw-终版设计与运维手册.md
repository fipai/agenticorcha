# 智农通 × 爱思 OpenClaw 终版设计与运维手册

> **版本**：2026-06-04（终版）  
> **状态**：对话 bypass + 主动推送 + `@nxin/znt-push` 插件已达预期，本文作为实施与运维唯一入口。  
> **关联**：[v2 通道设计](./2026-06-03-znt-channel-revised-design.md) · [推送 API](./2026-06-03-znt-push-proactive-api.md) · **[插件安装与定时推送指南](./2026-06-04-znt-openclaw-插件安装与定时推送指南.md)** · [联调记录](./2026-06-03-znt-openclaw-test-record.md)

---

## 1. 终版架构（定稿）

### 1.1 能力划分

| 能力 | 实现方式 | OpenClaw 插件 |
|------|----------|---------------|
| **对话**（用户 ↔ 爱思 Claw） | 智农通 webhook → `OpenClawChannel` → `OpenClawServiceImpl` 流式；BYPASS 双推 SSE + ZNT/im-hook | **不需要** |
| **主动推送**（系统 → 用户） | `POST /api/portal/channel/znt/v1/push/proactive` → callbackV2 → 智农通 APP | **`@nxin/znt-push` CLI** |
| **周期推送** | **OpenClaw Cron** / 宿主机 cron / chatbot Schedule → 调用 CLI 或直接 POST API | **无内置 `setInterval`**（`2026.6.6+`） |

### 1.2 端到端示意

```mermaid
flowchart LR
  subgraph ZNT["智农通 APP"]
    U[用户]
  end
  subgraph CB["agenticorcha-console-service"]
    WH[webhook 对话]
    PUSH["/push/proactive"]
    CV3["conversation_type=3 推送会话"]
  end
  subgraph OC["OpenClaw Gateway"]
    GW[Agent / Cron]
    CLI["openclaw znt-push run"]
  end
  U -->|发消息 739| WH
  WH --> GW
  GW -->|流式回复| WH
  WH --> U
  GW --> CLI
  CLI --> PUSH
  PUSH --> CV3
  PUSH --> U
```

### 1.3 身份与配置（双轨一致）

| 场景 | 路由键 | 说明 |
|------|--------|------|
| 对话 | `webhookVo.code`（公众号，如 **739**） | DB 查数字人，**不读** Apollo human-code |
| 推送 | Apollo `znt.channel.aisiclaw.human-code` + `receiverUserId`（boId） | 插件**不传** humanCode |

**必须**：Apollo `human-code` 与公众号 **739** 绑定的是**同一条**数字人记录，否则对话与推送会落到不同公众号。

### 1.4 会话类型（`conversation_type`）

| 值 | 含义 | 前台 `session/list` | `session/task/history/list` |
|----|------|---------------------|----------------------------|
| 1 | 正常聊天会话 | ✅ 包含 | ❌ |
| 2 | 任务会话 | ❌ | ✅ 仅此类 |
| 3 | 爱思 claw 消息推送 | ✅ 与 1 一并返回 | ❌ |

推送写入 `chat_message_history`（assistant / markdown，`source=znt_push_proactive`），标题默认「爱思claw信息推送」。

---

## 2. agenticorcha-console-service 侧（摘要）

### 2.1 推送 API

| 项 | 值 |
|----|-----|
| 方法 | `POST` |
| 路径 | `/api/portal/channel/znt/v1/push/proactive`（兼容 `/api/channel/znt/v1/push/proactive`） |
| 鉴权 | `Authorization: Bearer <token>`，与 Apollo `znt.channel.push.token` 一致 |
| 出站 | `ZntServiceProperties.sendChatCallbackV2`（非 MC HTML、非 im-hook） |

**最小请求体**（插件默认形态）：

```json
{
  "receiverUserId": "1787161",
  "title": "爱思Claw通知",
  "content": "<p>定时任务完成</p>"
}
```

完整字段、幂等、错误码见 [2026-06-03-znt-push-proactive-api.md](./2026-06-03-znt-push-proactive-api.md)。

### 2.2 Apollo / 运维配置

| Key | 说明 |
|-----|------|
| `znt.channel.aisiclaw.human-code` | 爱思 Claw 数字人 code（须绑定公众号 accountId） |
| `znt.channel.push.token` | 测试 `dev-znt-push-token`；生产 `pro-znt-push-token` |
| `zntservice.callbackV2` | 如 `/account/v5/digitalPeopleMessage/callbackV2.action` |

---

## 3. OpenClaw 插件与定时推送（独立文档）

插件安装、`openclaw.json` 配置、CLI 用法，以及 **OpenClaw Cron / 宿主机 cron 绑定智农通推送** 的完整步骤，见：

**[2026-06-04-znt-openclaw-插件安装与定时推送指南.md](./2026-06-04-znt-openclaw-插件安装与定时推送指南.md)**

摘要：

- npm：`@nxin/znt-push-test` / `@nxin/znt-push`（`2026.6.6+`，无内置定时器）
- 周期推送：`openclaw znt-push run --title ... --content ...`（由 Cron 触发，非插件内建）
- 推荐绑定：宿主机 cron（固定文案）或 OpenClaw Cron + Agent exec（动态内容）

---

## 4. 验收清单（终版）

- [ ] 公众号 **739** 对话：generating + reply 正常
- [ ] `POST /push/proactive`：`code=0`，APP 收消息
- [ ] 插件 `openclaw znt-push run`：与 API 一致
- [ ] `session/list` 含 `conversationType=3` 推送会话
- [ ] `session/task/history/list` **仅** type=2
- [ ] Gateway **无** 插件内建定时推送日志
- [ ] Cron/宿主机 cron 试跑：动态 `--title`/`--content` 与 APP 展示一致
- [ ] Apollo human-code 与 739 绑定数字人一致

---

## 5. 文档索引

| 文档 | 用途 |
|------|------|
| 本文 | 终版架构、chatbot 侧摘要、验收清单 |
| **[2026-06-04-znt-openclaw-插件安装与定时推送指南.md](./2026-06-04-znt-openclaw-插件安装与定时推送指南.md)** | **插件安装 + Cron 绑定推送**（运维实操） |
| [2026-06-03-znt-channel-revised-design.md](./2026-06-03-znt-channel-revised-design.md) | v2 通道与对话 bypass 设计细节 |
| [2026-06-03-znt-push-proactive-api.md](./2026-06-03-znt-push-proactive-api.md) | 推送 API 字段、幂等、错误码 |
| [2026-06-03-znt-openclaw-test-record.md](./2026-06-03-znt-openclaw-test-record.md) | Docker/联调踩坑 |

---

## 6. 修订记录

| 日期 | 说明 |
|------|------|
| 2026-06-04 | 终版：明确插件无内置定时；type=3 进 `session/list` |
| 2026-06-04 | 插件安装/Cron 推送拆至独立指南 |
