# AgenticOrcha — 合并后产品架构 (M5)

> 2026-09 合并 `02AgenticOrcha` + `02AgentOrchaConsole` 后的产品级架构文档。
>
> 与 `architecture.md` 的区别: `architecture.md` 讲 orcha 内部 (gateway / agent
> / workflow), 本文讲**对外产品形态** (域名 / SPA / nginx / systemd / SSO)。

---

## 1. 概览

AgenticOrcha = **用户面对话平台** + **运营控制台**。两个 SPA (Vite + React) +
两个后端运行时 (Python Starlette + Java Spring Boot),通过 **nginx 单域** +
**cookie SSO** 整合成一个产品。

合并动机: 之前分两个 git、两个 systemd unit、两套 nginx,运营控制台用的是
fragment-based localStorage 鉴权 (体验差),用户身份在两边各写一份;合并后:

- ✅ 一个 git、一个 README、一套部署
- ✅ Cookie SSO 跨产品统一 (`fip_access_token=...; Domain=.fipai.cn`)
- ✅ 共用 `Topbar` 头像菜单 (主前端 + 控制台前端 行为一致)
- ✅ 单一品牌 `AgenticOrcha`,无 "Console" / "Admin" 二级品牌混淆

---

## 2. 域名 + 路径分层

| URL Path | 域名 | 内容 |
|---|---|---|
| `/` | `orcha.fipai.cn` | 用户面对话 SPA (Vite build) |
| `/chat/:convId` | 同上 | 单个会话 |
| `/agents` `/skills` `/sessions`... | 同上 | 用户面内页 |
| `/api/` | 同上 | Python gateway `:9998` 代理 |
| `/direct-llm/` | 同上 | Python DirectLLM `:7998` SSE |
| `/admin/` | 同上 | 运营控制台 SPA (Vite build) |
| `/admin/api/` | 同上 | Java Console `:8088` 代理 (rewrite strip /admin) |
| `/admin/actuator/` | 同上 | Java Console actuator |
| (整个域名) | `console.fipai.cn` | 过渡期 301 → `orcha.fipai.cn/admin/` |

**对外域名**: 仅 `orcha.fipai.cn`。`console.fipai.cn` 在合并期保留跳转,
未来可在 M6+ 完全废弃并释放 cert。

---

## 3. nginx 单域路由

详见 [`deploy/nginx/orcha.fipai.cn.conf`](../deploy/nginx/orcha.fipai.cn.conf)。

```nginx
server {
    listen 443 ssl;
    server_name orcha.fipai.cn;
    # ...

    # 健康检查 (Python gateway)
    location = /health  { proxy_pass http://127.0.0.1:9998/health; ... }
    location = /healthz { proxy_pass http://127.0.0.1:9998/health; ... }

    # 用户面 API (Python)
    location /api/ { proxy_pass http://127.0.0.1:9998; ... }

    # DirectLLM SSE
    location /direct-llm/ { proxy_pass http://127.0.0.1:7998; ... }

    # 控制台 API (Java, rewrite strip /admin 前缀)
    location /admin/api/ {
        rewrite ^/admin(/.*)$ $1 break;
        proxy_pass http://127.0.0.1:8088;
        ...
    }

    # Java actuator, 同样 rewrite
    location /admin/actuator/ {
        rewrite ^/admin(/.*)$ $1 break;
        proxy_pass http://127.0.0.1:8088;
        ...
    }

    # 控制台 SPA fallback (/admin/* → /var/www/console/dist/index.html)
    location /admin/ {
        root /var/www/console/dist;
        try_files $uri $uri/ /index.html;
    }

    # 用户面 SPA fallback
    location / {
        root /var/www/orcha/dist;
        try_files $uri $uri/ /index.html;
    }
}
```

**关键点**: `/admin/api/` 用 `rewrite` 把 `/admin/api/v1/me` 改成 `/api/v1/me`,
Java Controller 不需要改 path,直接看到原路径。

---

## 4. systemd 拓扑

详见 [`deploy/systemd/README.md`](../deploy/systemd/README.md)。

| Unit | 用途 | 端口 | 启动依赖 |
|---|---|---|---|
| `orcha-gateway.service` | Python 用户面网关 | 9998 | network |
| `orcha-direct-llm.service` | Python DirectLLM SSE | 7998 | network |
| `fipai-console.service` | Java 控制台后端 | 8088 | network + `Wants=` orcha-gateway |

`Wants=` (软依赖) 而非 `After=`: 控制台 `/api/v1/me` 不依赖 gateway
(直接 JWT 解码),gateway 挂掉时控制台仍能响应只读请求。

---

## 5. Cookie SSO 流程

合并后所有 4 个产品 (orcha / console / cognis / ops) 共享同一登录链路:

```
┌──────────────────────────────────────────────────────────────────────┐
│ Browser                                                              │
│   · 访问 home.fipai.cn/login → 输用户名密码                          │
│   · 07Account 下发 Set-Cookie:                                       │
│       fip_access_token=<JWT>;                                        │
│       Domain=.fipai.cn;                                              │
│       HttpOnly; Secure; SameSite=Lax;                                │
│       Path=/;                                                        │
│       Max-Age=3600                                                   │
└──────────────────────────────────────────────────────────────────────┘
        │
        ▼ (浏览器把所有 .fipai.cn 子域请求都带这个 cookie)
┌──────────────────────────────────────────────────────────────────────┐
│ 任何 fipai.cn 子域 (orcha.fipai.cn / ops.fipai.cn / console  ...)   │
│   · 后端 JwtAuthFilter (Java) / _AuthMiddleware (Python) 读 cookie   │
│   · 401 → 跳 home.fipai.cn/login?redirect=<current>                  │
│   · 200 → 渲染页面 (前端 mount 调 /api/v1/me 拿真身份)              │
└──────────────────────────────────────────────────────────────────────┘
```

**前端约束**:

- ❌ 不读 cookie、不存 localStorage 的 token
- ✅ fetch 默认 `credentials: 'include'` (跨子域 cookie 自动带)
- ✅ 401 → 跳 `home.fipai.cn/login?redirect=<current>`

**后端约束**:

- ✅ 4 个产品后端 (`_AuthMiddleware` / `JwtAuthFilter`) 全部同时支持
  `Authorization: Bearer ...` header 和 `fip_access_token` cookie
- ✅ `/api/v1/me` 放行 (即使 product_scopes 不匹配, 也允许已登录用户读自己身份)

---

## 6. 鉴权失败 → 重定向示例

```
用户在浏览器:  orcha.fipai.cn/admin/builder/agents
                       │
                       ▼ (无 cookie)
       Java Console:  AUTH_INVALID_TOKEN (401)
                       │
                       ▼
       Console 前端: fetchMe() 失败 → gotoLogin()
                       │
                       ▼
       Browser:   window.location.href = 
                  'https://home.fipai.cn/login?redirect=' + 
                  encodeURIComponent('https://orcha.fipai.cn/admin/builder/agents')
                       │
                       ▼
       home.fipai.cn 登录页: 用户输入凭证
                       │
                       ▼
       07Account:  Set-Cookie fip_access_token=...; Domain=.fipai.cn
       重定向到:    orcha.fipai.cn/admin/builder/agents (即 ?redirect 参数)
                       │
                       ▼
       Cookie 已在浏览器,Console 鉴权通过,页面正常渲染
```

---

## 7. 退出登录

所有产品的 "退出登录" 按钮都调:

```
POST https://account.fipai.cn/api/auth/logout/  (credentials: 'include')
```

07Account 后端 `_clear_sso_cookies()` 把 `Domain=.fipai.cn` 的 cookie
全清掉 → 浏览器自动从 4 个产品域名都移除 cookie → 跳 `home.fipai.cn/login`。

---

## 8. 已知约束

| 约束 | 状态 | 影响 |
|---|---|---|
| Console 27 个占位 page | M2 占位 | 需要跨会话接入真实数据 |
| DataCognis 还是静态 HTML | Phase 5.B 跨会话 | DataCognis 顶栏 "JD" 仍硬编码 |
| DecisionOps 产品定位重塑 | 路线图 | UI/数据模型待重做 |
| nginx source-of-truth | 当前 | 改 Console HTML 必须既 push jar 又 push `/var/www/console/dist/`,有 M6 之前需解决 |
| 老 `fipai-gateway` / `fipai-runtime` / `fipai-middleware` service | M4 之前遗留 | 合并后由 `orcha-gateway.service` 替代, 老的可退役 |

---

## 9. 部署检查清单

部署到 ECS 时按顺序:

```bash
# 1. scp jar + dist
scp console-backend/agenticorcha-console-web/build/libs/agenticorcha-console-web.jar ecs:/tmp/
scp console-frontend/dist/ ecs:/var/www/console/dist/  # rsync 整个目录

# 2. 替换 jar
ssh ecs bash <<'REMOTE'
mv /opt/console/agenticorcha-console-web.jar /opt/console/backup/
mv /tmp/agenticorcha-console-web.jar /opt/console/

# 3. 重启 Console
systemctl restart fipai-console.service

# 4. nginx -t + reload
nginx -t && nginx -s reload

# 5. 验证 4 路径
for p in / /api/v1/me /admin/ /admin/api/v1/me; do
  curl -s -o /dev/null -w "$p %{http_code}\n" https://orcha.fipai.cn$p
done
REMOTE
```

详见 M6 plan (TBD)。
