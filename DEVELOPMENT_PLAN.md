# AgenticOrcha Sprint 1 开发计划

> 创建日期: 2026-08-17
> 负责人: Agent-Orcha

---

## 一、当前状态盘点

### 1.1 已完成项 (ROADMAP.md Sprint 5)

根据 ROADMAP.md，AgenticOrcha 在 Sprint 5 中已完成：

| 任务 | 状态 | 实现文件 |
|------|------|----------|
| JWT 验证中间件 | ✅ | `gateway/gateway/auth_middleware.py` |
| 产品权限校验 (product_scopes) | ✅ | `gateway/gateway/auth_middleware.py` |
| 与 account 系统对接 | ✅ | 调用 `account.fipai.cn/api/auth/me/` |
| `/health` 端点 | ✅ | `gateway/gateway/main.py` |
| CORS 配置化 | ✅ | 支持 home.fipai.cn Cookie SSO |
| 安全基线回归 (`make ci-security-baseline`) | ✅ | 8 轮硬化完成 |

### 1.2 当前目录结构

```
agenticorcha/
├── gateway/              # 统一入口 BFF - 端口 8000
│   ├── gateway/          # FastAPI 应用
│   │   ├── main.py       # 应用入口
│   │   ├── auth_middleware.py  # JWT 认证中间件
│   │   ├── router.py     # 路由配置
│   │   ├── settings.py   # 配置管理
│   │   └── api/          # API 视图
│   ├── tests/            # 测试 (41 passed)
│   └── .env              # 环境配置
├── infrastructure/       # Auth/Model Gateway/Audit - 端口 8020
├── appbuilder/           # Agent/Workflow/Trigger CRUD - 端口 8030
├── platform-control/     # 配置管理 - 端口 8010
├── platform-runtime/     # Agent 执行引擎 - 端口 8011
├── Makefile              # 构建命令 (ci-security-baseline 全通过)
├── docs/                 # 文档 (review + test 报告全)
└── deploy/               # 部署配置
```

### 1.3 待完成项（ROADMAP.md 未涵盖）

根据 `INTERFACES.md` 中的 AgenticOrcha API 约定，以下接口尚未实现或未完全实现：

| 接口 | 说明 | 状态 |
|------|------|------|
| `GET /api/v1/platform/agents/` | 获取 Agent 列表 | 待实现 |
| `POST /api/v1/platform/agents/` | 创建 Agent | 待实现 |
| `GET/POST /api/v1/platform/workflows` | Workflow CRUD | 待实现 |
| `GET/POST /api/v1/platform/triggers` | Trigger CRUD | 待实现 |
| `POST /api/v1/chat/` | 智能体对话 | 待实现 |

### 1.4 技术债务

| 优先级 | 任务 | 说明 |
|--------|------|------|
| P1 | 确认 gateway/main.py 路由与接口文档一致 | `gateway/router.py` 路由定义核查 |
| P2 | 清理遗留 Django Middleware 代码 | `middleware/` 目录归档 |
| P2 | 确认 appbuilder/infrastructure 启动顺序 | `docker-compose.yml` |
| P3 | 补充 README 部署说明 | 完善快速开始文档 |

---

## 二、Sprint 1 具体任务清单

**目标**: 完成 AgenticOrcha 核心 API 端点实现，打通与 UnifiedPortal 的完整交互链路。

### 任务 1.1: Gateway 路由与接口契约对齐

- [ ] 核查 `gateway/gateway/router.py` 与 `INTERFACES.md` 接口约定一致性
- [ ] 补齐缺失的 API 路由
- [ ] 统一错误响应格式 (符合 `INTERFACES.md` 第八节错误码约定)
- [ ] 路由层级统一为 `/api/v1/platform/*`

**涉及文件**:
- `gateway/gateway/router.py`
- `gateway/gateway/api/views.py`
- `gateway/gateway/api/auth_views.py`
- `gateway/gateway/api/product_proxy.py`

---

### 任务 1.2: Agent CRUD API 实现

- [ ] `GET /api/v1/platform/agents/` — 获取当前租户下所有 Agent
- [ ] `POST /api/v1/platform/agents/` — 创建新 Agent
- [ ] `GET /api/v1/platform/agents/{agent_id}/` — 获取单个 Agent
- [ ] `PUT /api/v1/platform/agents/{agent_id}/` — 更新 Agent
- [ ] `DELETE /api/v1/platform/agents/{agent_id}/` — 删除 Agent

**涉及文件**:
- `gateway/gateway/api/views.py` (或新建 `gateway/gateway/api/agents.py`)
- `gateway/router.py`

**依赖**: 需要 `appbuilder` 服务 (端口 8030) 提供底层 CRUD

---

### 任务 1.3: Chat 对话接口实现

- [ ] `POST /api/v1/chat/` — 智能体对话
  - 请求体: `{ "message": "...", "agent_id": "...", "session_id": "..." }`
  - 路由到 `platform-runtime` (端口 8011)
  - 需要 JWT + product_scopes 校验

**涉及文件**:
- `gateway/gateway/api/views.py`
- `gateway/gateway/router.py`

---

### 任务 1.4: Workflow/Trigger CRUD (可选，视时间而定)

- [ ] `GET/POST /api/v1/platform/workflows`
- [ ] `GET/POST /api/v1/platform/triggers`

---

### 任务 1.5: 集成测试与回归

- [ ] 补充 Agent CRUD 契约测试
- [ ] 补充 Chat 接口契约测试
- [ ] 回归: `make ci-security-baseline` 全通过
- [ ] 回归: `gateway/tests/` 全通过

---

## 三、文件变更清单

| 操作 | 文件路径 | 说明 |
|------|----------|------|
| 修改 | `gateway/gateway/router.py` | 统一路由前缀 `/api/v1/platform/` |
| 修改 | `gateway/gateway/api/views.py` | 新增 Agent CRUD + Chat 端点 |
| 修改 | `gateway/gateway/settings.py` | 新增相关配置项 |
| 新增 | `gateway/tests/test_agents_crud.py` | Agent CRUD 契约测试 |
| 新增 | `gateway/tests/test_chat.py` | Chat 接口契约测试 |
| 修改 | `agenticorcha/README.md` | 补充 Sprint 1 完成后的 API 文档 |

---

## 四、预计完成时间

| 阶段 | 任务 | 预计时间 |
|------|------|----------|
| Day 1 | 路由与接口契约对齐 + 错误格式统一 | 4 小时 |
| Day 2-3 | Agent CRUD API 实现 | 8 小时 |
| Day 4 | Chat 对话接口实现 | 4 小时 |
| Day 5 | 集成测试编写 + 回归验证 | 4 小时 |

**总工期**: 5 个工作日

---

## 五、依赖关系

```
Sprint 1
├── 依赖 account.fipai.cn (JWT 验证)
├── 依赖 appbuilder (端口 8030, Agent/Workflow CRUD)
├── 依赖 platform-runtime (端口 8011, 对话执行)
└── 依赖 unified-portal (前端对接)
```

---

## 六、验收标准

1. `GET /api/v1/platform/agents/` 返回当前租户的 Agent 列表
2. `POST /api/v1/chat/` 成功路由到 platform-runtime 并返回对话结果
3. 所有接口符合 `INTERFACES.md` 错误码约定 (400/401/403/404/500)
4. `make ci-security-baseline` 全通过
5. JWT token 中 `product_scopes` 包含 `agenticorcha` 才可访问
