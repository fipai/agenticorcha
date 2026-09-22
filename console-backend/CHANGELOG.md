# 变更日志

记录 AgenticOrchaConsole 项目每次重大修改，按时间倒序。

---

## 2026-09-01 — 切换独立 HTML 前端 + 共用品牌

### 背景

- Vue/ruoyi 前端（`/Users/admin/Downloads/nxin-manage-back-ui-develop`）继续跳 CAS 登录（`cas.t.nxin.com/cas/login/account`），且与后端耦合度高（依赖 open.t.nxin.com 老服务拿用户信息）。
- 用户决定彻底弃用该 Vue 工程，改为复用 `/Users/admin/Downloads/deepseek_html_20260821_c00379.html` 的视觉风格，独立 HTML 直接由 Spring Boot 静态资源托管。
- 与此同时，把 CAS 验证一并裁掉，等后续接 fip-account。

### 改动

1. **前端：Vue → 独立 HTML**
   - 新建 `agenticorcha-console-web/src/main/resources/static/index.html`（1099 行 Tailwind CDN + FontAwesome CDN，原版从 deepseek mock 拷贝）
   - 内置 4 Tab × 27 菜单，全部菜单可点击切换
   - 不再需要 Vite dev server；后端 8088 直接托管 HTML + 后续 SVG 资源

2. **JS 接通后端 `/api/v1/*`（12 个资源，真实 CRUD）**
   - 加入 `API` 包装层（401/403 → toast，JSON 解析，错误 envelope 透出）
   - 加入 `appState`（含 lazy-load 标记 `loadedXxx`）+ `ensureLoaded()` 防重复拉取
   - 接通的接口：
     - `GET /api/v1/dashboard/overview` → dashboard-overview
     - `GET /api/v1/dashboard/token` → dashboard-token
     - `GET /api/v1/dashboard/analytics` → dashboard-analytics
     - `GET /api/v1/agents` + `POST /api/v1/agents` + `DELETE /api/v1/agents/{id}` → builder-agents + builder-agent-create（创建表单真实提交，跳转回列表；删除按钮真实调用 DELETE，已验证 204）
     - `GET /api/v1/skills` → builder-skills
     - `GET /api/v1/models` → builder-models
     - `GET /api/v1/channels` → builder-channels
     - `GET /api/v1/datasets` → builder-datasets
     - `GET /api/v1/triggers` → builder-triggers
     - `GET /api/v1/workflows` → builder-workflows
     - `GET /api/v1/runtime/overview` → runtime-overview（含 HealthCheck 列表）
     - `GET /api/v1/runtime/versions` → runtime-versions
   - 暂保留 mock 占位：runtime-logs / runtime-gateway / runtime-memory / runtime-optimize / builder-tools / builder-mcp / builder-knowledge / builder-components / builder-scheduler / platform-* / platform-audit / platform-export —— 后端 controller 已存在，等表单/编辑器接好再连

3. **CAS 裁剪（前置工作）**
   - `application.yml`：`agenticorcha.auth.mode=MOCK`、`mock.enabled=true` 改为默认值；通过 `AGENTICORCHA_AUTH_MODE` / `AGENTICORCHA_AUTH_MOCK_ENABLED` 环境变量覆盖
   - 旧 nxin-manage-back-ui-develop 工程不再迭代（保留作为参考）

4. **共用品牌**
   - 新建 `fip_platform/branding/`（canonical 源）
     - `agenticorcha-logo.svg`（220×60，wordmark+副标题）
     - `agenticorcha-logomark.svg`（32×32，仅图标）
     - `README.md`（修改流程说明）
   - `02AgenticOrcha/frontend/public/agenticorcha-*.svg` 改为符号链接到 `branding/`（Vite 直接读文件系统，链接可跟随）
   - `02AgentOrchaConsole/.../static/branding/` 拷贝同样两个 SVG（Spring Boot 打进 jar 后符号链接会失效，所以拷贝）
   - `static/index.html` 顶栏：从文字 "奥 察 中台" 改为 `<img src="/branding/agenticorcha-logo.svg" />` + "Console" 环境标
   - `<title>`：`奥察 · 智能体中台` → `AgenticOrcha Console`

### 验证

- 21 个 `/api/v1/*` 接口全部 HTTP 200
- `POST /api/v1/agents` 真实提交，fip 返回 `{"id":"9",...}`（已清理测试数据）
- `DELETE /api/v1/agents/9` 204
- `/branding/agenticorcha-logo.svg` / `/branding/agenticorcha-logomark.svg` 200
- 顶栏渲染：图标 + "AgenticOrcha" 文字 + "MULTIAGENT 智能体编排 · v1" 副标题 + "Console" 橙色环境标

### 当前启动方式

```bash
cd /Users/admin/Documents/Developer/AI_Dev/fip_platform/02AgentOrchaConsole
export JAVA_HOME=/Users/admin/.gradle/jdks/eclipse_adoptium-21-aarch64-os_x/jdk-21.0.12.1+1/Contents/Home

# 编译（前端改了 HTML/SVG 都要重新 bootJar，jar 内是打包资源）
./gradlew :agenticorcha-console-web:bootJar -x test --no-daemon

# 启动（端口 8088，与 AgenticOrcha agent gateway :8081 区分）
nohup env SPRING_PROFILES_ACTIVE=dev \
  AGENTICORCHA_AUTH_MODE=MOCK \
  AGENTICORCHA_AUTH_MOCK_ENABLED=true \
  $JAVA_HOME/bin/java -Dserver.port=8088 \
  -jar agenticorcha-console-web/build/libs/agenticorcha-console-web.jar \
  > /tmp/agenticorcha-backend.log 2>&1 < /dev/null &
disown

# 验证
curl -s -o /dev/null -w "%{http_code}\n" http://localhost:8088/                      # 200
curl -s -o /dev/null -w "%{http_code}\n" http://localhost:8088/api/v1/dashboard/overview   # 200
```

浏览器访问 **http://localhost:8088/**

---

## 2026-08-30 — 27/27 页面迁移收口

见 `epics/AGENTICORCHA-CONSOLE-PHASE[1-7]-DOD-REPORT.md`（位于 `/Users/admin/nxdata/chatbot-service/epics/`）

Phase 1–7 全部完成，257/257 测试通过，27 个页面全部在 `/api/v1` 上跑通。Phase 7 新增 `POST /api/v1/agents` + `CreateAgentRequest` DTO + `AgentService.createAgent` 实现 + 前端 Create.vue。