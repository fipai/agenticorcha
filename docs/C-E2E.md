# AgenticOrcha — C-E2E 浏览器验收用例

> M6 部署后浏览器验收清单。11 条 case 覆盖用户面 + Console 主流程。
>
> 验收环境:`https://orcha.fipai.cn` (生产) 或 `http://localhost:5173` (dev)
> 每个 case 给出 **curl + UI** 两种验证方式,Playwright 自动化留 Phase 后续。
>
> 命名:`C-E2E-N` 表示第 N 条 case。

---

## 验收前置

```
# 服务全部 up
curl -fsS http://localhost:9998/health | jq -e '.status == "ok"'
curl -fsS http://localhost:8081/healthz | jq -e '.status == "ok"'
curl -fsS http://localhost:8088/actuator/health | jq -e '.status == "UP"'

# dev 模式免鉴权 (auth.mode=MOCK), 生产模式 cookie SSO 走 fip_access_token
curl -fsS -H "X-Internal-Token: dev-internal-123" http://localhost:9998/api/v1/me | jq -e '.id'
```

任一失败 → 阻断全部后续 case。

---

## C-E2E-1: 4 服务健康 + Prometheus metrics 可达

### 目的
验证 4 个进程(execd / unified / agent / directllm)+ Console Java 都活着;Prometheus scrape 端点可达。

### Steps

```bash
# 1. execd health
curl -fsS http://localhost:44772/healthz

# 2. unified gateway health
curl -fsS http://localhost:9998/health

# 3. agent gateway health
curl -fsS http://localhost:8081/healthz

# 4. console java health
curl -fsS http://localhost:8088/actuator/health

# 5. metrics 端点 (Prometheus text format)
curl -fsS http://localhost:9998/metrics | head -5
# 期望第一行: # HELP http_requests_total ...
# 期望含: http_requests_total{path="/api/v1/agents",method="GET",status="200"}
```

### 期望
所有 5 个 curl 返回 200;`metrics` 输出含 `http_requests_total` / `http_request_duration_seconds` 等 §26 定义的 metric。

### 验收
- 5/5 curl exit 0
- `metrics` 第一行 `# HELP http_requests_total ...` 出现

---

## C-E2E-2: cookie SSO + /api/v1/me 返回用户信息

### 目的
验证 `fip_access_token` cookie 鉴权链路通;`/api/v1/me` 返回 username / email / roles。

### Steps

```bash
# 1. dev 模式直接调,免鉴权
curl -fsS http://localhost:9998/api/v1/me | jq .
# 期望:{id: <int>, name: "<user>", email: "<email>", roles: ["admin", ...], ...}

# 2. 浏览器打开 https://orcha.fipai.cn/, 登录后查看 DevTools
#    Application → Cookies → orcha.fipai.cn
#    应有 fip_access_token (HttpOnly, SameSite=Lax)
#    Application → Console 应能 fetch /api/v1/me 拿到 user
```

### 期望
- dev 模式:`/api/v1/me` 返回完整用户对象
- 生产模式:浏览器 dev console `fetch('/api/v1/me').then(r => r.json())` 同样返回用户对象

### 验收
- `id / name / email / roles` 字段全在
- `roles` 含至少 `["member"]` 或 `["admin"]`

---

## C-E2E-3: Agent 列表 + 详情正确加载

### 目的
验证 `/builder/agents` 列表页 + `/builder/agents/:id` 详情页能加载真实数据。

### Steps

```bash
# 1. curl 取列表, 期望 ≥1 条
curl -fsS http://localhost:9998/api/v1/agents?page=1\&pageSize=10 | jq '.items | length'

# 2. 浏览器打开 https://orcha.fipai.cn/admin/builder/agents
#    表格渲染正常, 无 loading 卡死, 无 error 红 banner
# 3. 点任意 agent 的 "查看" 跳到 /admin/builder/agents/<id>
#    详情页 5 个 section 都加载:
#    - 基本信息 (name / desc / icon / bg / color)
#    - 技能绑定 (skill chip list)
#    - 知识库引用
#    - 草稿配置 (draft)
#    - 已发布版本 (published)
```

### 期望
- 列表 ≥1 条
- 详情 5 section 全加载(可能为 empty 但不报红)

### 验收
- 列表页无 `<ErrorState>` 红 banner
- 详情页无 `<ErrorState>`,所有 `<Loading>` 都消失

---

## C-E2E-4: 创建 Agent + 编辑 + 发布 完整流程

### 目的
验证 Builder 三件套:创建 → 编辑配置 → 发布,全链路无 5xx。

### Steps

```bash
# 1. 创建 (curl)
NEW_ID=$(curl -fsS -X POST http://localhost:9998/api/v1/agents \
  -H "Content-Type: application/json" \
  -H "X-Internal-Token: dev-internal-123" \
  -d '{"name":"e2e-test-agent","description":"e2e","icon":"fa-robot","bg":"bg-sky-50","color":"text-sky-700","category":"general","agentIdentityName":"Test"}' \
  | jq -r '.id')

# 2. 编辑配置 (PUT)
curl -fsS -X PUT "http://localhost:9998/api/v1/agents/$NEW_ID/config" \
  -H "Content-Type: application/json" \
  -H "X-Internal-Token: dev-internal-123" \
  -d '{"prompt":"你是 e2e 测试 agent","temperature":0.5}'

# 3. 发布 (POST)
curl -fsS -X POST "http://localhost:9998/api/v1/agents/$NEW_ID/publish" \
  -H "X-Internal-Token: dev-internal-123"

# 4. 浏览器 UI 同步验证:
#    a. /admin/builder/agents/new 表单填完提交 → 列表页看到新 agent
#    b. 点 "编辑" → 改 prompt 温度 → 保存 → "发布" 按钮
#    c. 发布后 /admin/runtime/versions 出现一条 vN+1
```

### 期望
- 3 个 API 全 200
- 浏览器 UI 全程无 error toast

### 验收
- 创建后 GET `/api/v1/agents/{NEW_ID}` 返 200, name == "e2e-test-agent"
- 发布后 GET `/api/v1/runtime/versions?agentId={NEW_ID}` 返 ≥1 条 `active=true`

---

## C-E2E-5: Skill-Agent 多对多绑定

### 目的
验证 Skill ↔ Agent 多对多绑定 UI,确保 P1-A 修复的 shared skill 渲染正确。

### Steps

```bash
# 1. 准备: 至少有 1 个 agent + 2 个 skill
curl -fsS http://localhost:9998/api/v1/skills?page=1\&pageSize=5 | jq '.items | length'
curl -fsS http://localhost:9998/api/v1/agents?page=1\&pageSize=5 | jq '.items | length'

# 2. 取一个 skill 看 binding 数
SKILL_ID=1
curl -fsS "http://localhost:9998/api/v1/skills/$SKILL_ID" | jq '.bindingCount, .agentIds'

# 3. 浏览器 UI:
#    a. /admin/builder/skills 列表, 看 "共享" 紫色徽章 (bindingCount > 1 才显示)
#    b. /admin/builder/agents/<id> 详情页, 技能 chip 区, 共享 skill 显示紫色徽章
#    c. 在 agent 详情里加 / 删 skill, bindingCount 实时更新
```

### 期望
- `bindingCount > 1` 的 skill 在列表显示"共享"徽章
- agent 详情技能区,共享 skill 有"共享"标识

### 验收
- UI 看到紫色徽章且数量 = bindingCount
- 加/删 skill 后 bindingCount 正确 +1 / -1

---

## C-E2E-6: 用户面 chat 流式 + token 用量上报

### 目的
验证 chat 链路端到端:agent 选择 → 消息发送 → SSE 流式回复 → token_usage 落表。

### Steps

```bash
# 1. 用户面 SPA 浏览器打开 http://localhost:5173/
#    选 agent → 进入 chat → 输入 "你好" → 看到 SSE 流式回复

# 2. curl 验证 token_usage 上报 (P2-1 §21):
TODAY=$(date -u +%Y-%m-%d)
curl -fsS "http://localhost:9998/api/v1/dashboard/analytics?days=1" | jq '.tokenUsage'

# 3. curl 直接打 /api/v1/chat 验证流式:
curl -fsS -X POST http://localhost:9998/api/v1/chat \
  -H "Content-Type: application/json" \
  -d '{"session_id":"e2e-conv","message":"hi","model_name":"default","user_id":1}' \
  | head -20
# 期望: 看到 [start] / [assistant] / [end] SSE 事件
```

### 期望
- 浏览器 chat 流式渲染
- `tokenUsage.last_24h.total_tokens` > 0

### 验收
- chat UI 显示完整回复
- curl analytics 显示 token 累计 > 0

---

## C-E2E-7: 跨域 cookie SSO 真实生产链路

### 目的
验证 orcha.fipai.cn 单域 nginx rewrite + cookie SSO 端到端。

### Steps

```bash
# 1. 用户面主页可达 (SPA)
curl -fsS -o /dev/null -w "%{http_code}\n" https://orcha.fipai.cn/
# 期望 200

# 2. /api/v1/me 不带 cookie 应 401
curl -fsS -o /dev/null -w "%{http_code}\n" https://orcha.fipai.cn/api/v1/me
# 期望 401

# 3. /admin/ Console SPA 可达
curl -fsS -o /dev/null -w "%{http_code}\n" https://orcha.fipai.cn/admin/
# 期望 200

# 4. /admin/api/v1/me 不带 cookie 应 401
curl -fsS -o /dev/null -w "%{http_code}\n" https://orcha.fipai.cn/admin/api/v1/me
# 期望 401

# 5. 浏览器 https://orcha.fipai.cn/admin/ 登录后所有路径 cookie 自动带
#    DevTools Network → 看 /admin/api/v1/agents 请求的 Cookie 头有 fip_access_token
```

### 期望
4 个 curl 全部按预期状态码;浏览器登录后所有请求自动带 cookie。

### 验收
- 200 / 401 / 200 / 401 全对
- DevTools 显示 cookie 在跨子域 (orcha/admin) 都共享

---

## C-E2E-8: Runtime 日志 + Drain 状态可观测

### 目的
验证 P2-A.3 接通的 RuntimeLogs + Gateway 页面真实数据可用。

### Steps

```bash
# 1. RuntimeLogs API
curl -fsS "http://localhost:9998/api/v1/runtime/logs?hours=1" | jq '.items | length'

# 2. Drain 状态 (需 internal token)
curl -fsS -H "X-Internal-Token: dev-internal-123" http://localhost:9998/api/admin/drain/status | jq '.draining'

# 3. 浏览器 UI:
#    a. /admin/runtime/logs: 时间窗下拉 + level 过滤 + agentId 输入, 表格实时刷新
#    b. /admin/runtime/gateway: drain 状态徽章 (draining/normal), 开启/关闭按钮
```

### 期望
- RuntimeLogs 表格 ≥1 条(刚跑过 chat)
- Drain 状态正确显示
- UI 过滤实时生效

### 验收
- UI 切 level = ERROR, 表格只剩 ERROR 级
- 点"开启 drain" 后 drain.status 变 draining=true

---

## C-E2E-9: 评估 / 优化 — eval run 触发 + 跑分可见

### 目的
验证 P2-A.3 接通的 Optimize 页面 eval 流程。

### Steps

```bash
# 1. 触发一次 eval
curl -fsS -X POST http://localhost:9998/api/v1/eval/runs \
  -H "Content-Type: application/json" \
  -H "X-Internal-Token: dev-internal-123" \
  -d '{"name":"e2e-eval","targetKind":"agent","targetId":1,"datasetName":"e2e-5","cases":[{"id":"q1","question":"销售?","expected":"销售"}]}'

# 2. 列出 eval runs
curl -fsS http://localhost:9998/api/v1/eval/runs | jq '.items | length'

# 3. 浏览器 /admin/runtime/optimize:
#    a. "跑一次 eval" 按钮, 表格立刻多一条
#    b. 派生建议列表 (lonely agent / unused / low passRate 等) 按规则显示
```

### 期望
- POST 返 200 + run id
- 列表多 1 条
- UI 跑分实时可见(passRate / score)

### 验收
- POST 后 5s 内 GET `/api/v1/eval/runs/{id}` 返 status=completed
- UI 显示 score + passRate 数字

---

## C-E2E-10: 多租户隔离 — tenant cookie / header 切换

### 目的
验证 cookie SSO 带 tenant 后,Java Console + Python gateway 都按 tenant 过滤。

### Steps

```bash
# 1. dev 模式: 假设 cookie 带 tenant_id=1
curl -fsS -H "X-Tenant-Id: 1" http://localhost:9998/api/v1/agents | jq '.items | length'

# 2. 切到 tenant_id=2 (假设已 seed)
curl -fsS -H "X-Tenant-Id: 2" http://localhost:9998/api/v1/agents | jq '.items | length'
# 期望: 两个 tenant 返回的 agent 列表不同 (数据隔离)

# 3. Java Console 同样
curl -fsS -H "X-Tenant-Id: 1" http://localhost:8088/api/v1/agents | jq '. | length'

# 4. 不带 tenant 时: fallback 到 JWT 中的 tenant_id
```

### 期望
- 不同 tenant 返回数据列表不同
- 不带 tenant header 时,行为与 JWT tenant 一致

### 验收
- tenant A 与 tenant B 的 agent 数差异 > 0
- 无 tenant 时回退到默认行为(不报错)

---

## C-E2E-11: 备份还原 + 回滚 (DR)

### 目的
验证 deploy/backup-data.sh + restore-data.sh + release-rollback.sh 三件套真实可用。

### Steps

```bash
# 1. 触发一次备份 (需 ECS sudo, dev 上 dry-run)
sudo bash /opt/orcha/deploy/backup-data.sh --keep 7
ls /opt/orcha/backups/*.gz | tail -3

# 2. 还原 dev.db 到最新
sudo bash /opt/orcha/deploy/restore-data.sh dev.db --latest

# 3. release-rollback
sudo bash /opt/orcha/deploy/release-rollback.sh

# 4. 4 路径 curl 再验证
for p in / /api/v1/me /admin/ /admin/api/v1/me; do
  curl -sk -o /dev/null -w "$p %{http_code}\n" https://orcha.fipai.cn$p
done
```

### 期望
- 备份 .gz 文件存在 + gunzip -t 通过
- 还原后 4 路径仍 200 / 401
- 回滚后 systemd 3 unit 全 running + nginx reload OK

### 验收
- 备份目录 ≥1 个 .gz + manifest.json
- 还原后服务正常运行
- 回滚后 4 路径状态码正确

---

## 通过标准

| 状态 | 含义 |
|---|---|
| ✅ pass | 11 条全过 |
| ⚠️ partial | 1-2 条失败但有 workaround |
| ❌ fail | ≥3 条失败, 阻塞 M6 release |

M6 release gate:必须 ✅ pass 才能 `release-rollback` 上一个 release + 修 + 重发。

---

## 范围之外(留给 P3+)

- Playwright / Cypress 自动化脚本(11 条 case 写成 `.spec.ts` / `.spec.js`)— 工作量大,本 phase 留 curl + 手动
- Visual regression 测试(像素级 diff)— P3
- Load testing (k6 / wrk)— P3
- 跨浏览器兼容(Chrome / Firefox / Safari)— dev 默认 Chrome,生产看监控

---

## 变更历史

| 日期 | 改动 |
|---|---|
| 2026-10-07 | 初稿:11 条 case 定义 (P2-B.1) |
