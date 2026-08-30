# 爱思 OpenClaw × 智农通 — 联调测试记录

> 版本：2026-06-03  
> 关联设计：`2026-06-03-znt-channel-revised-design.md`  
> 回调说明：`2026-06-03-znt-openclaw-callback-api.md`  
> 推送 API：`2026-06-03-znt-push-proactive-api.md`

---

## 1. 环境与 Host

| 环境 | agenticorcha-console-service Host | Token | 用途 |
|------|----------------------|-------|------|
| **本地 dev** | `https://127.0.0.1:443` | `dev-znt-push-token` | bootRun + 自签证书 |
| **测试** | `https://chatapi.t.nxin.com` | `dev-znt-push-token` | 测试环境联调 |
| **生产** | `https://chatapi.nxin.com` | `pro-znt-push-token` | 正式上线 |

OpenClaw Gateway（本地 Docker）：`http://127.0.0.1:18789`  
插件：`@nxin/znt-push-test`（测试 npm）/ `@nxin/znt-push`（生产 npm），插件 ID `nxin-znt-push`  
配置模板：`extensions/nxin-znt-push/config/2026-06-03-openclaw-plugin-{test,prod}.json`

---

## 2. 自动化测试（T0–T3）

执行时间：2026-06-03

| 编号 | 内容 | 命令 | 结果 |
|------|------|------|------|
| **T0** | `ZntChannelPushServiceImplTest` | `gradle :core:test --tests "com.nxin.chatbot.channel.znt.ZntChannelPushServiceImplTest"` | **通过**（4/4） |
| **T1** | `ZntChannelPushControllerTest` | `gradle :core:test --tests "com.nxin.chatbot.channel.znt.ZntChannelPushControllerTest"` | **通过**（4/4） |
| **T2** | `AbstractChannelZntBypassTest` | `gradle :core:test --tests "com.nxin.chatbot.llm.service.channel.AbstractChannelZntBypassTest"` | **通过**（6/6） |
| **T3** | `push-client.test.ts` | `cd extensions/nxin-znt-push && npx tsx --test src/push-client.test.ts` | **通过**（5/5） |

**合计**：agenticorcha-console-service 14 用例 + 插件 3 用例，全部通过。

---

## 3. 本地集成测试（T4）

执行时间：2026-06-03  
Host：`https://127.0.0.1:443`（`-Denv=dev`）  
Token：`dev-znt-push-token`  
脚本：`scripts/2026-06-03-znt-push-t4.ps1`

| 用例 | 路径 | 预期 | 实际 |
|------|------|------|------|
| T4-1 | `/push/proactive` 无 Authorization | 拒绝 | `unauthorized` |
| T4-2 | `/push/proactive` 错误 token | 拒绝 | `unauthorized` |
| T4-3 | `/push/proactive` 正确 token | `code=0` | **通过** |
| T4-4 | `/push/proactive` | `code=0` | **通过** |
| T4-5 | 缺 `receiverUserId` | 参数错误 | `receiverUserId is required` |
| T4-6 | dedupe 第二次 | 跳过 | `dedupeSkipped=true` |

**示例成功响应**（T4-3）：

```json
{
  "code": 0,
  "msg": "OK",
  "data": {
    "pushKey": "dh02026042114360001:1787161",
    "humanCode": "dh02026042114360001",
    "accountId": "752",
    "receiverUserId": "1787161",
    "dedupeSkipped": false
  },
  "success": true
}
```

> **说明**：本地库 `dh02026042114360001` 绑定 `accountId=752`（非对话 webhook 的 739）。推送以 DB 中数字人 `accountId` 为准。

---

## 4. OpenClaw 插件联调（Docker Gateway）

执行时间：2026-06-03  
容器：`openclaw-main-openclaw-gateway-1`  
安装路径：`/tmp/nxin-znt-push`（link 安装）

| 步骤 | 操作 | 结果 |
|------|------|------|
| 安装 | `openclaw plugins install --link /tmp/nxin-znt-push --dangerously-force-unsafe-install` | **成功** |
| 加载 | `openclaw plugins list` 显示 `nxin-znt-push` loaded | **成功** |
| CLI 推送 | `openclaw znt-push run` | **HTTP 200, code=0** |

**CLI 成功日志摘录**：

```
[znt-push] status=200 body={"code":0,...
```

**已知限制**：

- Windows 挂载 `~/.openclaw/extensions` 权限 777，OpenClaw 会拒绝加载；插件需 `docker cp` 到容器 `/tmp`。
- 容器重建后需重新 `docker cp` 插件源码。
- 本地 dev 需 `insecureTls: true`；测试/生产域名使用正式证书，无需该选项。

---

## 5. 测试环境联调计划（T4-test / T5）

**目标 Host**：`https://chatapi.t.nxin.com`

### 5.1 前置条件（Apollo / 运维）

| 配置项 | 测试环境要求 |
|--------|--------------|
| `znt.channel.aisiclaw.human-code` | 爱思 Claw 数字人 code（须绑定公众号 accountId） |
| `znt.channel.push.token` | 测试 `dev-znt-push-token`；生产 `pro-znt-push-token`（OpenClaw env `ZNT_PUSH_TOKEN` 同值） |
| Redis / MySQL | 测试环境可用 |

### 5.2 执行清单

| 序号 | 步骤 | 命令 / 入口 | 通过标准 |
|------|------|-------------|----------|
| 1 | curl 推送 | `scripts/2026-06-03-znt-push-test-env.ps1` | `code=0`，APP 收到 HTML |
| 2 | OpenClaw CLI 推送 | `docker exec ... openclaw znt-push run` | HTTP 200 |
| 3 | 对话 bypass（T5） | 智农通 → 公众号 739 发消息 | APP 流式 generating/reply/finish |
| 4 | proactive 生产路径 | POST `/push/proactive`（非 test） | `code=0` |

### 5.3 待测项（未执行）

- [ ] 测试环境 `chatapi.t.nxin.com` curl 推送
- [ ] 测试环境 OpenClaw 插件 CLI
- [ ] T5 智农通 APP 真机收消息
- [ ] im-hook vs legacy 路由验证（§2.5）

---

## 6. 问题与处置记录

| 日期 | 问题 | 处置 |
|------|------|------|
| 2026-06-03 | Windows bootRun gRPC 8081 端口冲突 | `GRPCtListener` 绑定失败改 WARN，不退出进程 |
| 2026-06-03 | `pnpm install` libsignal git SSH 失败 | 本地联调走 Docker Gateway，不依赖 host node_modules |
| 2026-06-03 | 插件路径 world-writable 777 被拒 | 改用 `docker cp` → `/tmp/nxin-znt-push` |
| 2026-06-03 | Docker → 本地 HTTPS fetch 证书失败 | 插件 `insecureTls: true`（仅 dev） |
| 2026-06-03 | 安装扫描 env+network 告警 | 测试插件使用 `--dangerously-force-unsafe-install` |

---

## 7. 相关文件

| 文件 | 说明 |
|------|------|
| `scripts/2026-06-03-znt-push-t4.ps1` | 本地 T4 推送脚本 |
| `scripts/2026-06-03-znt-push-test-env.ps1` | 测试环境推送脚本 |
| `extensions/nxin-znt-push/config/2026-06-03-openclaw-plugin-test.json` | OpenClaw 测试环境配置 |
| `extensions/nxin-znt-push/config/2026-06-03-openclaw-plugin-prod.json` | OpenClaw 生产环境配置 |
| `extensions/nxin-znt-push/README.md` | 插件维护、发布、联调说明 |
| `docs/sdd/channel/znt/2026-06-03-znt-openclaw-callback-api.md` | 回调与对话 API 说明 |
| `docs/sdd/channel/znt/2026-06-03-znt-push-proactive-api.md` | 主动 HTML 推送 API（独立） |
