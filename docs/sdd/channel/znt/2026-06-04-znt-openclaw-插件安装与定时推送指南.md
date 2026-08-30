# OpenClaw 插件安装与智农通定时推送指南

> **版本**：2026-06-04  
> **适用**：Gateway 运维、OpenClaw 集成开发  
> **前置**：[推送 API](./2026-06-03-znt-push-proactive-api.md) · [终版设计手册](./2026-06-04-znt-openclaw-终版设计与运维手册.md)

本文独立说明两件事：**安装 `@nxin/znt-push` 插件**，以及 **用 OpenClaw Cron（或宿主机 cron）绑定插件完成智农通主动推送**。

---

## 1. 原理简述

```
OpenClaw Cron / 宿主机 cron
        ↓
openclaw znt-push run --title ... --content ...
        ↓
POST {chatbotHost}/api/portal/channel/znt/v1/push/proactive
        ↓
chatbot callbackV2 → 智农通 APP
```

- 插件 **仅提供 CLI**，**无内置 `setInterval`**（`2026.6.6+`）。
- `humanCode` 由 chatbot Apollo `znt.channel.aisiclaw.human-code` 解析，插件**不传**。
- 接收方 boId 来自 env `USER_ID` 或 CLI `--receiver-user-id`。

---

## 2. 插件安装

### 2.1 npm 包

| 环境 | 包名 | 推荐版本 | `chatbotHost` |
|------|------|----------|---------------|
| 测试 | `@nxin/znt-push-test` | `2026.6.6` | `https://chatapi.t.nxin.com` |
| 生产 | `@nxin/znt-push` | `2026.6.6` | `https://chatapi.nxin.com` |

Registry：`https://npm.nxin.com/`

```bash
npm config set @nxin:registry https://npm.nxin.com/
```

### 2.2 安装命令

**测试环境**

```bash
openclaw plugins install @nxin/znt-push-test@2026.6.6 --dangerously-force-unsafe-install --force
```

**生产环境**

```bash
openclaw plugins install @nxin/znt-push@2026.6.6 --dangerously-force-unsafe-install --force
```

> 安装时可能提示「环境变量 + 网络发送」类安全告警，属预期（插件需读 `USER_ID`/`ZNT_PUSH_TOKEN` 并 POST chatbot）。需显式加 `--dangerously-force-unsafe-install`。

**本地 link 开发**（openclaw-main 源码目录）：

```bash
openclaw plugins install --link extensions/nxin-znt-push --dangerously-force-unsafe-install
```

### 2.3 `openclaw.json` 配置

插件 ID 固定为 **`nxin-znt-push`**（与 npm 包名 `@nxin/znt-push-test` 可不同）。

**测试示例**（参考 `extensions/nxin-znt-push/config/2026-06-03-openclaw-plugin-test.example.json`）：

```json
{
  "plugins": {
    "entries": {
      "nxin-znt-push": {
        "enabled": true,
        "config": {
          "chatbotHost": "https://chatapi.t.nxin.com",
          "title": "爱思Claw通知",
          "content": "<p>您有一条来自爱思 Claw 的消息</p>",
          "insecureTls": false,
          "dryRun": false
        }
      }
    },
    "installs": {
      "nxin-znt-push": {
        "source": "npm",
        "spec": "@nxin/znt-push-test@2026.6.6"
      }
    }
  },
  "env": {
    "vars": {
      "USER_ID": "<接收方 boId>",
      "ZNT_PUSH_TOKEN": "dev-znt-push-token"
    }
  }
}
```

**生产**：仅将 `chatbotHost` 改为 `https://chatapi.nxin.com`，`ZNT_PUSH_TOKEN` 换生产 token，npm 包改为 `@nxin/znt-push`。

| 配置项 | 说明 |
|--------|------|
| `chatbotHost` | **唯一环境差异**（host） |
| `pushPath` | 可选，默认 `/api/portal/channel/znt/v1/push/proactive` |
| `title` / `content` | CLI **未传** `--title`/`--content` 时的默认值 |
| `insecureTls` | 仅本地自签 HTTPS 设为 `true` |
| `dryRun` | `true` 时只校验配置不 POST |
| env `USER_ID` | 接收方 boId（**必填**） |
| env `ZNT_PUSH_TOKEN` | Bearer（**必填**，与 Apollo `znt.channel.push.token` 一致） |

**禁止**：在 `plugins.entries.nxin-znt-push.config` 中写 `pushToken`、`receiverUserId` 明文进 git/npm。

### 2.4 Docker Gateway

```bash
docker restart <openclaw-gateway-container>

docker exec -e USER_ID=<boId> -e ZNT_PUSH_TOKEN=<token> <container> openclaw plugins list
docker exec -e USER_ID=<boId> -e ZNT_PUSH_TOKEN=<token> <container> openclaw znt-push config
docker exec -e USER_ID=<boId> -e ZNT_PUSH_TOKEN=<token> <container> openclaw znt-push run --dry-run
docker exec -e USER_ID=<boId> -e ZNT_PUSH_TOKEN=<token> <container> openclaw znt-push run
```

Windows 挂载 `~/.openclaw/extensions` 权限为 777 时可能无法加载，见 [联调记录](./2026-06-03-znt-openclaw-test-record.md)。

### 2.5 安装验证

| 步骤 | 命令 | 通过标准 |
|------|------|----------|
| 插件加载 | `openclaw plugins list` | `nxin-znt-push` **loaded**，版本 **2026.6.6** |
| 配置 | `openclaw znt-push config` | URL、boId、token 脱敏正常 |
| 干跑 | `openclaw znt-push run --dry-run` | `dry-run ok` |
| 实推 | `openclaw znt-push run` | HTTP 200，`code=0`；APP 收到消息 |
| 无内置定时 | Gateway 日志 | **无** `[znt-push] schedule:` |

### 2.6 升级与卸载

```bash
openclaw plugins update @nxin/znt-push-test   # 或 @nxin/znt-push
docker restart <gateway>
```

卸载：`openclaw plugins uninstall nxin-znt-push`，并清理 `openclaw.json` 中 `entries` / `installs` / 敏感 `env.vars`。

---

## 3. 插件 CLI

```bash
openclaw znt-push config
openclaw znt-push run
openclaw znt-push run --dry-run
openclaw znt-push run \
  --receiver-user-id 1787161 \
  --title "每日天气" \
  --content "<p>北京晴，25℃</p>" \
  --biz-id "cron-weather-20260604"
```

| 参数 | 说明 |
|------|------|
| `--receiver-user-id` | 覆盖 env `USER_ID` |
| `--title` | 推送标题 |
| `--content` | HTML 正文 |
| `--biz-id` | 可选，便于 dedupe 对账 |
| `--dry-run` | 不 POST |

**动态内容**须由 Cron/Agent/脚本生成后传入 `--title`/`--content`；插件不会自行跑 Agent。

---

## 4. 定时任务绑定推送

### 4.1 模式选型

| 模式 | 适用 | 动态内容 |
|------|------|----------|
| **A. 宿主机 / K8s cron** | 固定文案、shell 拼 HTML | 脚本生成 |
| **B. OpenClaw Cron + Agent + exec** | Agent 查数据再推送 | Agent 生成后 exec CLI |
| **C. chatbot Schedule** | Java 侧已有调度 | Handler 直调 API，**无需插件** |

要推到智农通 APP → 选 **A 或 B**。仅 Gateway 内提醒 → 普通 Cron `systemEvent`，与 ZNT 无关。

### 4.2 模式 A：宿主机 cron 直调 CLI

**Docker Gateway**（每天 08:00）：

```bash
0 8 * * * docker exec -e USER_ID=1787161 -e ZNT_PUSH_TOKEN=dev-znt-push-token openclaw-main-openclaw-gateway-1 \
  openclaw znt-push run --title "爱思Claw早报" --content "<p>今日任务已就绪</p>" --biz-id "daily-brief-$(date +\%Y\%m\%d)" \
  >> /var/log/znt-push.log 2>&1
```

**本机 Gateway**：

```bash
0 8 * * * USER_ID=1787161 ZNT_PUSH_TOKEN=dev-znt-push-token \
  openclaw znt-push run --title "爱思Claw早报" --content "<p>今日任务已就绪</p>"
```

要点：宿主机 cron **不会**自动读 `openclaw.json` 的 `env.vars`，须 `-e` 注入或包装脚本导出环境变量。

### 4.3 模式 B：OpenClaw Cron + Agent exec 推送

适合「Agent 查天气/报表 → 推智农通」。

**CLI 创建任务**：

```bash
openclaw cron add \
  --name "ZNT 每日天气推送" \
  --cron "0 8 * * *" \
  --tz "Asia/Shanghai" \
  --session isolated \
  --message "查询北京今日天气，整理一句简短中文摘要。然后在本机执行（将 TITLE 和 BODY 替换为实际值）:
openclaw znt-push run --title \"TITLE\" --content \"<p>BODY</p>\" --biz-id \"weather-$(date +%Y%m%d)\"
不要尝试向 Telegram/其他 channel 发送，只执行上述 CLI。" \
  --tools exec \
  --delivery none
```

**JSON 等价**（Agent `cron` 工具或手工编辑 `~/.openclaw/cron/jobs.json`）：

```json
{
  "name": "ZNT 每日天气推送",
  "schedule": { "kind": "cron", "expr": "0 8 * * *", "tz": "Asia/Shanghai" },
  "sessionTarget": "isolated",
  "payload": {
    "kind": "agentTurn",
    "message": "查询北京今日天气并生成 HTML 摘要，然后执行: openclaw znt-push run --title \"每日天气\" --content \"<p>...</p>\" --biz-id \"weather-YYYYMMDD\"。仅执行 CLI，不要发往其他 channel。"
  },
  "delivery": { "mode": "none" }
}
```

说明：

- `--delivery none`：摘要不发到 IM，避免与 ZNT 重复。
- Agent 需 **exec** 工具；Gateway PATH 须能解析 `openclaw`。
- 容器内 Cron 与插件同容器，exec 即可。

**运维命令**：

```bash
openclaw cron list
openclaw cron runs --id <job-id> --limit 10
openclaw cron run --id <job-id>
openclaw cron status
```

若日志 `cron: scheduler disabled`，须在 Gateway 配置启用 cron 调度器。

### 4.4 完整绑定流程（推荐顺序）

| 序号 | 步骤 | 说明 |
|------|------|------|
| 1 | 安装插件 §2 | 确认 `znt-push run` 实推成功 |
| 2 | 选手模式 A 或 B | 固定文案用 A；需 Agent 生成用 B |
| 3 | 创建 Cron | 写入 schedule，message 中明确 `znt-push run` 命令 |
| 4 | 试跑 | `openclaw cron run --id <job-id>` |
| 5 | 验收 | APP 收消息 + chatbot `session/list` 出现 `conversationType=3` |

### 4.5 反模式

| 做法 | 问题 |
|------|------|
| 插件 config 设 `scheduleEveryMinutes` | 旧包 ≤2026.6.5 才有；会推静态默认 content |
| 只改 `title` 不传 `content` | APP 仍显示占位 HTML |
| Cron `systemEvent` 期望自动推 ZNT | 仅进主会话心跳，不调 push API |
| Agent 口头「已发送」未 exec CLI | 用户收不到推送 |

### 4.6 推送成功后的表现

- 智农通 APP 收到 callbackV2 消息；
- chatbot `conversation_type=3` 会话更新；
- 前台 `POST .../session/list` 可见（`conversationType=3`）。

---

## 5. 相关文档

| 文档 | 用途 |
|------|------|
| [2026-06-03-znt-push-proactive-api.md](./2026-06-03-znt-push-proactive-api.md) | API 字段、鉴权、幂等 |
| [2026-06-04-znt-openclaw-终版设计与运维手册.md](./2026-06-04-znt-openclaw-终版设计与运维手册.md) | 整体架构与验收 |
| [2026-06-03-znt-openclaw-test-record.md](./2026-06-03-znt-openclaw-test-record.md) | Docker 联调踩坑 |
| openclaw-main `extensions/nxin-znt-push/config/2026-06-03-openclaw-plugin-prod-install.md` | 生产分步安装 |
| [OpenClaw Cron Jobs](https://docs.openclaw.ai/automation/cron-jobs) | Gateway 调度器官方说明 |

---

## 6. 修订记录

| 日期 | 说明 |
|------|------|
| 2026-06-04 | 从终版手册拆出：插件安装 + Cron 绑定推送 |
