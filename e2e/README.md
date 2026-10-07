# AgenticOrcha — Playwright E2E

> 11 条 [`C-E2E`](../docs/C-E2E.md) case 的 Playwright 自动化。覆盖 4 服务健康、
> 用户面 chat、cookie SSO、Agent CRUD、Skill 绑定、Runtime 日志、eval run、
> 多租户、DR 备份还原。

## 快速开始

```bash
cd e2e
npm install                      # 装 @playwright/test (~50MB)
npx playwright install chromium  # 装浏览器二进制 (~200MB,首次必须)
npm test                         # 跑全部 11 条 spec
```

## 环境要求

| 服务 | URL | 必需 |
|---|---|---|
| Python Gateway | `:9998` | ✅ |
| User SPA (Vite dev) | `:3000` | 仅 UI case |
| Java Console | `:8088` | ✅ |
| Console SPA (Vite dev) | `:3002` | 仅 UI case(3001 占用时 Vite 自动 fallback) |

起齐 4 个本地 dev 服务:

```bash
bash start.sh dev                          # 启 Python gateway + direct_llm
cd frontend && pnpm dev &                  # 用户面 :3000
cd console-backend && ./gradlew :agenticorcha-console-web:bootRun &  # :8088
cd console-frontend && pnpm dev &          # 控制面 :3001 (Vite fallback :3002)
```

## 跑指定 case

```bash
npx playwright test specs/C-E2E-01-health.spec.ts          # 单 case
npx playwright test --grep "C-E2E-4"                        # 按编号 grep
npx playwright test --headed                                # 浏览器可见
npx playwright test --ui                                    # Playwright UI mode
npx playwright test --workers=2                             # dev 推荐(避免 vite HMR 过载)
```

## 环境变量切地址

| 变量 | 默认 | 用途 |
|---|---|---|
| `USER_API` | `http://localhost:9998` | Python gateway |
| `ADMIN_API` | `http://localhost:8088` | Java console |
| `USER_SPA` | `http://localhost:3000` | 用户面前端 |
| `ADMIN_SPA` | `http://localhost:3001` | 控制面前端(不填则自动探测 3002/3001/3003) |
| `INTERNAL_TOKEN` | `dev-internal-123` | dev 鉴权 |
| `PROD=1` | (unset) | 启用 C-E2E-7 跨域 SSO 生产 case |
| `ECS_SSH` | (unset) | 启用 C-E2E-11 DR 备份 case(需 ssh 通道) |

预发 / 生产:

```bash
PROD=1 \
USER_API=https://orcha.fipai.cn \
USER_SPA=https://orcha.fipai.cn \
npx playwright test specs/C-E2E-07-cross-domain-sso
```

## 当前覆盖情况

| Case | API 串行 | 浏览器 SPA | 备注 |
|---|---|---|---|
| C-E2E-01 | ✅ | n/a | health + metrics |
| C-E2E-02 | ✅ | ✅ | /api/v1/me + admin SPA 加载 |
| C-E2E-03 | ✅ | ✅ | 列表 + 详情 |
| C-E2E-04 | ✅ | ✅ | 创建 / 编辑 / 发布 |
| C-E2E-05 | ✅ | ✅ | skill binding + 共享 badge |
| C-E2E-06 | ✅ | 部分 | chat 流式 + token, 用户面 UI 需 cookie SSO |
| C-E2E-07 | stub | TODO(PROD) | 跨域 cookie |
| C-E2E-08 | ✅ | ✅ | runtime 日志 + drain |
| C-E2E-09 | ✅ | ✅ | eval run + 优化页 |
| C-E2E-10 | ✅ | n/a | 多租户 |
| C-E2E-11 | TODO | TODO(ECS) | 备份还原 |

## Endpoint split(M6 后)

测试 spec 内 endpoint 选择 backend 的依据:

```
                gateway(:9998)        Java(:8088)
chat              ✅
eval/runs         ✅
runtime/memory    ✅ (stub)
skills                                ✅
agents                               ✅
runtimeVersions                       ✅
runtimeLogs                           ✅
auditLogs                             ✅
drain/start|stop|status               ✅
me (anonymous)    ✅
me (MOCK admin)                     ✅
```

`fixtures/helpers.ts` 提供 `Endpoints` map + `unfoldItems(d)` 处理两种分页 schema
差异(Java 返 `{items,total,...}`, gateway 返 `[...]`)。

## 已知约束

- **dev 模式下 vite HMR 偶发让 UI spec 不稳**(同跑 N 个 spec 时 goto 超时)。
  解决:`--workers=2` 或单 spec 跑(`/specs/C-E2E-XX`)。
  生产 build 没这问题(prod HTML 是预 bundle,无 HMR)。
- **`X 2.jsx` 副本已全部清理**,前端 11 页 case 不引用占位 file
- **`useApi` hook 在 P2-A.5 期间修了一个 null deref**(初始 `useState({})` 而非 `null`)
- **`require-auth-shared` skill binding cell 修了 SharedBindingCell 漏 import 的 `api`**
- **`SharedBindingCell` bug 修复** — pre-existing console-frontend bug, P1-A 引入未运行,
  P2-B.4 BUI 测时触发 page error "api is not defined"
- **`INTERNAL_TOKEN` 默认 `dev-internal-123` 与 `.env.dev` 一致**
- **`e2e/` 自身独立 `package.json`,不污染 SPAs 的 `pnpm` 工作区**
- **Playwright 浏览器二进制不在 git,首次需 `npx playwright install`**
- **`test-results/` / `playwright-report/` / `node_modules/` 已 `.gitignore`**

## 与 `start.sh dev` 的关系

`start.sh dev` 起 Python gateway + direct_llm;不包含 frontend / Java。
Playwright 测试默认假设 4 个服务全 up(gateway + Java + frontend + API)。
CI 环境可拆分:API-only smoke(`specs/C-E2E-01..05..06..08..09..10`)先跑,
UI case(`specs/C-E2E-02..03..04..05..06..08..09`)依赖 frontend dev server 起来。

## 范围之外

- Visual regression — 像素级 diff (P3)
- Load testing — k6 / wrk (P3)
- 跨浏览器兼容 — Firefox / WebKit (P3)