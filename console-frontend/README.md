# AgenticOrcha Console Frontend

M2 阶段新建 — Console 运营控制台前端,从老单文件 `static/index.html` 重写为
Vite + React + TS(本工程用 .jsx 起步,后续可迁移 .tsx)。

## 本地开发

```bash
# 1) 启 Java 后端 (8088)
cd ../console-backend
./gradlew :agenticorcha-console-web:bootRun

# 2) 启前端 dev server (3001, proxy /api → :8088)
cd ../console-frontend
pnpm install --ignore-workspace
pnpm dev
```

浏览器打开 `http://localhost:3001`,鉴权走 Phase 5.B 的 cookie SSO:

- 浏览器 `fip_access_token=...; Domain=.fipai.cn` cookie 必须有
- 后端 `JwtAuthFilter.extractBearer` 同时支持 Authorization header 和该 cookie

## 生产部署

```bash
pnpm build       # 输出 dist/
```

`dist/` 推到 ECS `/var/www/console/dist/`,nginx `location /admin/` 反代
SPA(具体见 `../deploy/nginx/orcha.fipai.cn.conf`,M3 阶段产出)。

## 路由

顶层 tab 4 个,对应侧栏分组:

| Path | 标题 |
|---|---|
| `/admin/` | (默认 → /dashboard/overview) |
| `/admin/dashboard/{overview,token,analytics}` | 业务总览 |
| `/admin/builder/{agents,channels,models,skills,tools,mcp,datasets,knowledge,components,triggers,workflows,scheduler}` | 智能体构建 |
| `/admin/runtime/{overview,logs,gateway,memory,optimize,versions}` | 执行监控 |
| `/admin/platform/{users,tenants,permissions,audit,export}` | 平台管理 |

## 共享代码

- 主题色:与主前端 `../frontend/tailwind.config.js` 同源(`brand-*`,`ink-*`)
- Topbar / AvatarMenu:与主前端 `../frontend/src/components/layout/Topbar.jsx`
  行为契约一致(mount 调 /api/v1.me,失败跳 home 登录)
- api 客户端:简化版 `services/api.js`,沿用主前端的 `credentials: 'include'`
  + `withCredentials` 模式

## TODO

- [ ] 把 27 个占位 page 替换为真实数据 (M2 后续 / 跨会话)
- [ ] DashboardOverview 接入 `/api/v1/dashboard/overview`
- [ ] AgentsList 接入 `/api/v1/agents` + 创建/删除
- [ ] 老 `console-backend/agenticorcha-console-web/src/main/resources/static/index.html`
      在 M6 阶段删除(本工程 dist/ 替代)
