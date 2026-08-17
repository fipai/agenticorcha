# AgenticOrcha Sprint 2 开发计划

> 创建日期: 2026-08-17
> 负责人: Agent-Orcha

---

## 一、当前状态（Sprint 1 完成后）

### 1.1 Sprint 1 完成的里程碑

根据 ROADMAP.md，AgenticOrcha Sprint 1（2026-08-17）已完成：

| 任务 | 状态 | 实现文件 |
|------|------|----------|
| JWT 验证中间件 | ✅ | `gateway/gateway/auth_middleware.py` |
| 产品权限校验 (product_scopes) | ✅ | `gateway/gateway/auth_middleware.py` |
| 与 account 系统对接 | ✅ | 调用 `account.fipai.cn/api/auth/me/` |
| `/health` 端点 | ✅ | `gateway/gateway/main.py` |
| CORS 配置化 | ✅ | 支持 home.fipai.cn Cookie SSO |
| 安全基线回归 | ✅ | `make ci-security-baseline` 全通过（55 tests） |
| Agent CRUD API | ✅ | GET/POST /api/v1/platform/agents/ 等 |
| Workflow/Trigger CRUD API | ✅ | 代理到 appbuilder 服务 |
| Chat 对话接口 | ✅ | POST /api/v1/chat/ |
| 契约测试 | ✅ | `gateway/tests/test_agents_crud.py`（18 个测试用例） |
| 测试回归 | ✅ | gateway tests: 91 passed |

### 1.2 Sprint 1 技术债务（待清理）

| 优先级 | 任务 | 说明 |
|--------|------|------|
| P1 | 确认 gateway/router.py 路由与 INTERFACES.md 一致 | 路由层级/错误码格式核查 |
| P1 | 确认 appbuilder/infrastructure 启动顺序 | docker-compose.yml 依赖关系 |
| P2 | 清理遗留 Django Middleware 代码 | `middleware/` 目录归档或删除 |
| P2 | 确认 platform-runtime (8011) 与 Gateway 对接 | Chat 接口下游健康状态 |
| P3 | 补充 README 部署说明 | 完善快速开始文档 |

### 1.3 当前目录结构

```
agenticorcha/
├── gateway/              # 统一入口 BFF - 端口 8000
│   ├── gateway/          # FastAPI 应用
│   │   ├── main.py       # 应用入口
│   │   ├── auth_middleware.py  # JWT 认证中间件
│   │   ├── router.py     # 路由配置
│   │   ├── settings.py   # 配置管理
│   │   └── api/          # API 视图
│   │       ├── views.py          # 主体视图
│   │       ├── agents.py         # Agent CRUD
│   │       ├── workflows.py      # Workflow CRUD
│   │       ├── triggers.py       # Trigger CRUD
│   │       ├── chat.py           # Chat 对话
│   │       ├── auth_views.py     # 认证视图
│   │       └── product_proxy.py  # 产品代理
│   ├── tests/            # 测试 (91 passed)
│   └── .env              # 环境配置
├── infrastructure/       # Auth/Model Gateway/Audit - 端口 8020
├── appbuilder/           # Agent/Workflow/Trigger CRUD - 端口 8030
├── platform-control/     # 配置管理 - 端口 8010
├── platform-runtime/     # Agent 执行引擎 - 端口 8011
├── Makefile              # 构建命令
├── docs/                 # 文档
└── deploy/               # 部署配置
```

---

## 二、Sprint 2 任务清单

**目标**: 清理技术债务 + 完善运行时执行链路 + 前端集成对接

### 任务 2.1: 技术债务清理

#### 2.1.1 路由契约一致性核查（P1）

- [ ] 核查 `gateway/gateway/router.py` 与 `INTERFACES.md` 接口约定一致性
- [ ] 确认路由前缀统一为 `/api/v1/platform/*`
- [ ] 确认错误响应格式符合 INTERFACES.md 第八节（400/401/403/404/500）

**涉及文件**:
- `gateway/gateway/router.py`
- `docs/INTERFACES.md`

---

#### 2.1.2 启动顺序与依赖健康检查（P1）

- [ ] 核查 `docker-compose.yml` 中 appbuilder/infrastructure/platform-runtime 启动顺序
- [ ] 补充 Gateway 对下游服务（8011 platform-runtime）的健康探测
- [ ] 添加下游服务不可用时的降级处理

**涉及文件**:
- `docker-compose.yml`
- `gateway/gateway/main.py`
- `gateway/gateway/api/chat.py`

---

#### 2.1.3 遗留 Django Middleware 代码清理（P2）

- [ ] 确认 `middleware/` 目录内容
- [ ] 如已无引用，移至 `archive/middleware_legacy/` 或删除
- [ ] 确认无影响后更新 IMPORT 路径

**涉及文件**:
- `middleware/` 目录
- 相关 import 文件

---

#### 2.1.4 README 部署说明完善（P3）

- [ ] 补充快速开始文档（docker-compose 启动）
- [ ] 补充环境变量说明（JWT_SECRET、ACCOUNT_API_URL 等）
- [ ] 补充下游服务依赖说明（appbuilder、platform-runtime）

**涉及文件**:
- `agenticorcha/README.md`

---

### 任务 2.2: 运行时执行链路完善

#### 2.2.1 platform-runtime 对接增强

- [ ] 确认 ChatRequest 请求体中 agent_id/session_id 透传到 platform-runtime
- [ ] 支持 stream 模式对话（流式响应）
- [ ] 添加 platform-runtime 超时处理（默认 60s）

**涉及文件**:
- `gateway/gateway/api/chat.py`
- `gateway/gateway/router.py`

---

#### 2.2.2 执行结果持久化确认

- [ ] 确认 Chat 对话历史存储到 appbuilder
- [ ] 添加 GET /api/v1/chat/history/ 接口（获取历史对话）
- [ ] 添加 session_id 管理（创建/续期/清理）

**涉及文件**:
- `gateway/gateway/api/chat.py`
- `gateway/gateway/router.py`

---

### 任务 2.3: 前端集成对接

#### 2.3.1 UnifiedPortal 前端对接

- [ ] 确认 UnifiedPortal AgenticOrcha 产品 iframe 嵌入方式
- [ ] 对接 Agent 列表页（GET /api/v1/platform/agents/）
- [ ] 对接创建 Agent 表单（POST /api/v1/platform/agents/）
- [ ] 对接 Chat 对话界面（POST /api/v1/chat/）

**涉及文件**:
- `home/unified-portal/src/products/agenticorcha/` (前端)
- `gateway/gateway/api/agents.py`

---

#### 2.3.2 前端运行时页面

- [ ] 确认 RuntimeRuns 页面数据来源
- [ ] 对接 GET /api/v1/platform/agents/{agent_id}/runs/ 接口
- [ ] 添加运行详情查看（GET /api/v1/platform/runs/{run_id}/）

**涉及文件**:
- `gateway/gateway/api/views.py` 或新建 `gateway/gateway/api/runs.py`

---

### 任务 2.4: 测试与回归

#### 2.4.1 补充运行时链路测试

- [ ] 补充 Chat 接口与 platform-runtime 集成测试
- [ ] 补充 Agent Runs 接口测试
- [ ] 补充下游服务降级测试

**涉及文件**:
- `gateway/tests/test_chat_runtime.py`（新建）
- `gateway/tests/test_agent_runs.py`（新建）

---

#### 2.4.2 回归验证

- [ ] 回归: `make ci-security-baseline` 全通过
- [ ] 回归: `gateway/tests/` 全通过
- [ ] 回归: `infrastructure/tests/` 全通过
- [ ] 回归: `appbuilder/tests/` 全通过

---

## 三、文件变更清单

| 操作 | 文件路径 | 说明 |
|------|----------|------|
| 修改 | `gateway/gateway/router.py` | 路由一致性核查与修正 |
| 修改 | `gateway/gateway/main.py` | 下游服务健康探测 |
| 修改 | `gateway/gateway/api/chat.py` | stream 模式、超时处理、历史记录 |
| 修改 | `gateway/gateway/api/views.py` | Runs 相关接口 |
| 新增 | `gateway/gateway/api/runs.py` | Agent Runs 接口 |
| 新增 | `gateway/tests/test_chat_runtime.py` | 运行时集成测试 |
| 新增 | `gateway/tests/test_agent_runs.py` | Runs 接口测试 |
| 新增 | `gateway/tests/test_downstream_degradation.py` | 降级测试 |
| 修改 | `docker-compose.yml` | 启动顺序优化 |
| 修改 | `agenticorcha/README.md` | 部署说明完善 |
| 删除/归档 | `middleware/` | 遗留代码清理 |

---

## 四、预计工时

| 阶段 | 任务 | 预计时间 |
|------|------|----------|
| Day 1 | 路由契约核查 + docker-compose 启动顺序 | 4 小时 |
| Day 2 | platform-runtime 对接增强 + stream 模式 | 4 小时 |
| Day 3 | 对话历史与 session 管理 + 前端对接 | 4 小时 |
| Day 4 | 遗留代码清理 + README 完善 | 2 小时 |
| Day 5 | 补充测试用例 + 回归验证 | 4 小时 |

**总工期**: 5 个工作日

---

## 五、依赖关系

```
Sprint 2
├── 依赖 account.fipai.cn (JWT 验证) — 已完成
├── 依赖 appbuilder (端口 8030, Agent/Workflow CRUD) — 已完成基础
├── 依赖 platform-runtime (端口 8011, 对话执行) — 需完善对接
├── 依赖 unified-portal (前端对接) — 需联调
└── 前置条件: Sprint 1 技术债务清理
```

---

## 六、验收标准

1. `gateway/router.py` 与 `INTERFACES.md` 路由约定完全一致
2. `docker-compose.yml` 启动顺序正确，下游服务健康探测正常
3. Chat 接口支持 stream 模式对话
4. GET /api/v1/chat/history/ 返回当前 session 历史记录
5. `make ci-security-baseline` 全通过
6. `gateway/tests/` 全通过（91+ 新增）
7. 前端 iframe 嵌入 AgenticOrcha 产品正常展示
