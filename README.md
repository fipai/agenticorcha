# AgenticOrcha — 智能体编排与运营一体化平台

> 2026-09 合并后版本: 原 `02AgenticOrcha` (用户面 + Python 网关) +
> 原 `02AgentOrchaConsole` (运营控制台 + Java 后端) 现在是 **一个 git 仓库、
> 一套部署、对外一个产品 AgenticOrcha**。

## 一句话定位

AgenticOrcha = **用户面对话平台** + **运营控制台** + **LLM 智能体执行**,
通过 nginx 单域 + cookie SSO 整合;前端两个独立 SPA (Vite + React),
后端两个独立运行时 (Python gateway + Java Spring Boot)。

## 用户视角

| URL | 路径 | 内容 |
|---|---|---|
| `https://orcha.fipai.cn/` | `/` | 用户面对话 SPA: 跟智能体对话 / 管理会话 / 智能体市场 |
| `https://orcha.fipai.cn/admin/` | `/admin/` | 运营控制台 SPA: 智能体构建 / 执行监控 / 平台管理 |
| `https://console.fipai.cn/` | (过渡期 301) | → 跳 `orcha.fipai.cn/admin/` |

## 开发者视角

### 目录结构

```
02AgenticOrcha/                      ← 本仓库 (合并后)
├── gateway/                         ← Python Starlette 网关 :9998
├── frontend/                        ← 用户面 SPA (Vite + React)
│   └── src/{App.jsx, components/, pages/, services/, stores/}
├── console-backend/                 ← Java Spring Boot 控制台后端 :8088
│   ├── common/ core/ contracts/
│   └── agenticorcha-console-web/    ← 主 module
├── console-frontend/                ← 控制台 SPA (Vite + React, M2 新建)
│   └── src/{App.jsx, components/, pages/, services/, stores/}
├── deploy/
│   ├── nginx/                       ← nginx conf (M3 单域分流)
│   │   ├── orcha.fipai.cn.conf      ← 主入口 (/api /admin/api 全部在这)
│   │   └── console.fipai.cn.conf    ← 过渡期 301 redirect
│   └── systemd/                     ← 3 个 service unit (M4 整合)
│       ├── orcha-gateway.service
│       ├── orcha-direct-llm.service
│       ├── fipai-console.service
│       └── README.md
├── agent/ workflow/ nlp/ llm_tools/ dify/ ...   ← orcha 业务代码
├── docs/
│   ├── architecture.md              ← 老: orcha 内部架构 (保留)
│   ├── architecture-product.md      ← 新: 合并后产品架构 (M5)
│   └── ...其他设计文档
└── README.md                        ← 本文件
```

### 本地开发

```bash
# 1) Python gateway
source .venv311/bin/activate
bash start.sh dev
#  → :9998 (Unified Gateway)

# 2) 用户面前端
cd frontend && pnpm install --ignore-workspace && pnpm dev
#  → http://localhost:3000 (proxy /api → :9998)

# 3) Java 控制台后端
cd console-backend
./gradlew :agenticorcha-console-web:bootRun
#  → :8088

# 4) 控制台前端
cd console-frontend && pnpm install --ignore-workspace && pnpm dev
#  → http://localhost:3001 (proxy /api → :8088)
```

鉴权: 浏览器 `fip_access_token=...; Domain=.fipai.cn` cookie 在 4 个本地
service 间自动共享(本地 dev: 手动从 ECS 拉个 cookie 灌进浏览器或临时 mock)。

### 生产部署

详见 [`deploy/nginx/orcha.fipai.cn.conf`](deploy/nginx/orcha.fipai.cn.conf) +
[`deploy/systemd/README.md`](deploy/systemd/README.md)。

### 浏览器 E2E

11 条 [`C-E2E`](docs/C-E2E.md) 用例已转成 Playwright 自动化:

```bash
cd e2e
npm install
npx playwright install chromium
npm test
```

详见 [`e2e/README.md`](e2e/README.md)。

## 架构图(精简版)

```
                browser (orcha.fipai.cn)
                          │
                          ▼
                ┌─────────────────────┐
                │   nginx (443)       │ ← M3 单域
                └─────────────────────┘
                  │     │      │       │
       /          │  /api/  /admin/  /admin/api/
       ▼          ▼      │       │       │
    ┌────────┐ ┌────────────┐ ┌──────────┐ ┌──────────────┐
    │ 用户面 │ │ orcha-     │ │ 控制面   │ │ fipai-console│
    │ SPA    │ │ gateway    │ │ SPA      │ │ (Java :8088) │
    │ :dist/ │ │ (Python    │ │ :dist/   │ │              │
    │ /orcha/│ │  :9998)    │ │ /console/│ │              │
    └────────┘ └────────────┘ └──────────┘ └──────────────┘
                  │      ▲
                  ▼      │
              ┌────────────┐
              │ orcha-     │
              │ direct-llm │
              │ (:7998)    │
              └────────────┘
```

详细架构 + cookie SSO 流程 + service 依赖: [`docs/architecture-product.md`](docs/architecture-product.md)

## 产品命名

- **AgenticOrcha** = 对外产品名 (统一)
- **用户面** (orcha.fipai.cn) = 跟智能体对话
- **运营控制台** (orcha.fipai.cn/admin/) = 智能体构建 / 监控 / 管理

之前分两个 git 仓库:
- ❌ `02AgenticOrcha` (用户面 + gateway + Python 前端)
- ❌ `02AgentOrchaConsole` (控制台 + Java 后端 + 单 HTML 前端)

合并后:
- ✅ 单一仓库, 一个 README, 一套部署, 一个产品

## 路线图

| 阶段 | 状态 | 内容 |
|---|---|---|
| M1 git 合并 | ✅ | 两个仓库 → 一棵树, 历史保留 |
| M2 Console 前端 React 化 | ✅ | 单 HTML → Vite + React + 27 路由 |
| M3 nginx 单域 | ✅ | `/api/` + `/admin/api/` + `/admin/` 路由分流 |
| M4 systemd 整合 | ✅ | 3 个 unit + `Wants=` 软依赖 + hardening 对齐 |
| M5 文档统一 | ✅ | README 重写 + 新增 architecture-product.md |
| M6 部署 + 浏览器验收 | ⏳ | Console Vite dist 上线 + 全链路验证 |

跨会话 / 后续:
- Console 27 个占位 page → 真实数据接入
- DataCognis SPA 化 (React + Vite, 跨多个会话)
- DecisionOps 决策编排 + 人工审核 (产品级重构)
