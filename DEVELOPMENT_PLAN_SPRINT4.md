# AgenticOrcha Sprint 4 开发计划

> 创建日期: 2026-08-17
> 负责人: Agent-Orcha

---

## 一、当前状态（Sprint 3 完成后）

### 1.1 Sprint 3 完成的里程碑

根据 ROADMAP.md，AgenticOrcha Sprint 3（2026-08-17）已完成：

| 任务 | 状态 | 实现文件 |
|------|------|----------|
| Control Plane Spec Lifecycle API | ✅ | `gateway/gateway/api/spec.py` |
| External Adapter Layer (data/ops/crm) | ✅ | `gateway/gateway/api/adapters.py` |
| Async Audit Export Jobs + Events | ✅ | `gateway/gateway/api/audit.py` |
| Spec Lifecycle 测试 | ✅ | `gateway/tests/test_spec_lifecycle.py` (21 tests) |
| Adapter Layer 测试 | ✅ | `gateway/tests/test_adapters.py` (14 tests) |
| Audit Export 测试 | ✅ | `gateway/tests/test_audit_export.py` (12 tests) |
| gateway tests | ✅ | 157 passed |

### 1.2 Sprint 3 遗留事项（迁移至 Sprint 4）

| 优先级 | 任务 | 说明 |
|--------|------|------|
| P2 | middleware/ 目录清理 | 遗留 Django Middleware 代码归档或删除 |
| P3 | README 部署说明完善 | 补充 docker-compose 快速开始、环境变量说明 |
| P3 | 前端 RuntimeRuns 页面对接 | 联调 Agent Runs 接口与前端展示 |
| P3 | 前端 Spec Lifecycle 页面对接 | Agent 规范生命周期页面对接 |
| P3 | Trigger 手动触发接口 | `POST /api/v1/platform/triggers/{trigger_id}/invoke` |
| P3 | Webhook/Trigger 与 Adapter 联动 | 触发器执行后可调用 adapters 作为后续步骤 |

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
│   │       ├── workflows.py       # Workflow CRUD
│   │       ├── triggers.py       # Trigger CRUD
│   │       ├── chat.py           # Chat 对话
│   │       ├── chat_history.py   # Chat 历史
│   │       ├── runs.py           # Agent Runs
│   │       ├── auth_views.py     # 认证视图
│   │       ├── product_proxy.py  # 产品代理
│   │       ├── spec.py           # Spec Lifecycle (Sprint 3)
│   │       ├── adapters.py       # External Adapters (Sprint 3)
│   │       └── audit.py          # Audit Export (Sprint 3)
│   ├── tests/            # 测试 (157 passed)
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

## 二、Sprint 4 任务清单

**目标**: 技术债务清理 + 前端深度对接 + Runtime Engine 增强 + 监控告警能力 + 部署运维完善

### 任务 4.1: 技术债务清理

**目标**: 清理 Sprint 1-3 遗留的技术债务

#### 4.1.1 middleware/ 目录清理 (P2)

- [ ] 确认 `middleware/` 目录内容
- [ ] 如已无引用，移至 `archive/middleware_legacy/` 或删除
- [ ] 确认无影响后更新 IMPORT 路径

**涉及文件**:
- `middleware/` 目录
- 相关 import 文件

---

#### 4.1.2 README 部署说明完善 (P3)

- [ ] 补充 docker-compose 快速开始
- [ ] 补充环境变量说明（JWT_SECRET、ACCOUNT_API_URL、ADAPTER_TIMEOUT 等）
- [ ] 补充下游服务依赖说明
- [ ] 补充 Spec Lifecycle API 使用说明
- [ ] 补充 External Adapter API 使用说明

**涉及文件**:
- `agenticorcha/README.md`

---

### 任务 4.2: 前端深度对接

**目标**: 完成 UnifiedPortal 前端与新 API 的深度对接

#### 4.2.1 Spec Lifecycle 前端页面对接 (P2)

- [ ] Console Agent 详情页展示 lifecycle status
- [ ] 展示 current published version + last publish timestamp
- [ ] 展示 rollback target（存在时）
- [ ] 提供 publish/rollback 操作入口
- [ ] 展示 validation errors（validate 失败时）

**涉及文件**:
- `home/unified-portal/src/products/agenticorcha/`（前端）
- `gateway/gateway/api/spec.py`

---

#### 4.2.2 RuntimeRuns 页面对接完善 (P3)

- [ ] 确认 RuntimeRuns 页面数据来源
- [ ] 对接 Agent Runs 接口
- [ ] 添加运行详情查看
- [ ] 添加 Run Steps 详情展示
- [ ] 添加时间线视图

**涉及文件**:
- `home/unified-portal/src/products/agenticorcha/pages/RuntimeRuns.tsx`
- `gateway/gateway/api/runs.py`

---

#### 4.2.3 Trigger 页面对接 (P3)

- [ ] Trigger 列表页面对接
- [ ] Trigger 创建/编辑页面对接
- [ ] Trigger 手动触发按钮
- [ ] Trigger 执行历史展示

**涉及文件**:
- `home/unified-portal/src/products/agenticorcha/pages/Triggers.tsx`
- `gateway/gateway/api/triggers.py`

---

### 任务 4.3: Trigger/Webhook 增强

**目标**: 完善触发器与外部适配器的联动

#### 4.3.1 Trigger 手动触发接口 (P3)

- [ ] `POST /api/v1/platform/triggers/{trigger_id}/invoke` — 手动触发触发器
- [ ] 触发器执行后可调用 adapters 作为后续步骤
- [ ] 错误持久化到 run steps
- [ ] 返回执行结果或错误信息

**涉及文件**:
- `gateway/gateway/api/triggers.py`
- `gateway/gateway/router.py`

---

#### 4.3.2 Webhook Trigger 支持 (P3)

- [ ] `POST /api/v1/platform/triggers/webhook/{trigger_id}` — Webhook 回调入口
- [ ] 签名验证（可选）
- [ ] 事件类型映射

**涉及文件**:
- `gateway/gateway/api/triggers.py`

---

### 任务 4.4: Runtime Engine 增强

**目标**: 增强 Agent 执行引擎相关能力

#### 4.4.1 Run Steps 详情 API (P2)

- [ ] `GET /api/v1/platform/agents/{agent_id}/runs/{run_id}/steps` — 获取 Run 步骤详情
- [ ] 支持分页：page、page_size
- [ ] 支持按 step_type 过滤

**涉及文件**:
- `gateway/gateway/api/runs.py`

---

#### 4.4.2 Run 重试接口 (P3)

- [ ] `POST /api/v1/platform/agents/{agent_id}/runs/{run_id}/retry` — 重试失败的 Run
- [ ] 仅支持 failed 状态的 Run
- [ ] 创建新 Run，关联原 Run

**涉及文件**:
- `gateway/gateway/api/runs.py`

---

#### 4.4.3 Run 取消接口 (P3)

- [ ] `POST /api/v1/platform/agents/{agent_id}/runs/{run_id}/cancel` — 取消运行中的 Run
- [ ] 仅支持 running 状态的 Run
- [ ] 更新状态为 cancelled

**涉及文件**:
- `gateway/gateway/api/runs.py`

---

### 任务 4.5: 监控与告警能力

**目标**: 增强运行时可观测性

#### 4.5.1 Runtime Metrics API (P2)

- [ ] `GET /api/v1/platform/metrics/runtime` — Runtime 运行指标
- [ ] 指标类型：total_runs、success_rate、avg_duration、pending_count
- [ ] 支持按 agent_id、时间范围过滤

**涉及文件**:
- `gateway/gateway/api/metrics.py`（新建）
- `gateway/gateway/router.py`

---

#### 4.5.2 Health Check 增强 (P2)

- [ ] `/health` 端点增加更详细的服务状态
- [ ] 区分 healthy/degraded/unhealthy 状态
- [ ] 添加各下游服务的响应时间

**涉及文件**:
- `gateway/gateway/router.py`

---

### 任务 4.6: 测试与回归

#### 4.6.1 前端对接测试 (P2)

- [ ] Spec Lifecycle 前端页面对接测试
- [ ] RuntimeRuns 页面对接测试
- [ ] Trigger 页面对接测试

**涉及文件**:
- `home/unified-portal/src/products/agenticorcha/`（前端测试）

---

#### 4.6.2 新增接口测试 (P3)

- [ ] Run Steps 详情接口测试
- [ ] Run 重试/取消接口测试
- [ ] Runtime Metrics 接口测试
- [ ] Trigger invoke 接口测试

**涉及文件**:
- `gateway/tests/test_runs_extended.py`（新建）
- `gateway/tests/test_metrics.py`（新建）
- `gateway/tests/test_triggers_extended.py`（新建）

---

#### 4.6.3 回归验证

- [ ] 回归: `make ci-security-baseline` 全通过
- [ ] 回归: `gateway/tests/` 全通过（157 + 新增）
- [ ] 回归: `infrastructure/tests/` 全通过
- [ ] 回归: `appbuilder/tests/` 全通过

---

## 三、文件变更清单

| 操作 | 文件路径 | 说明 |
|------|----------|------|
| 新增 | `gateway/gateway/api/metrics.py` | Runtime Metrics API |
| 修改 | `gateway/gateway/api/triggers.py` | Trigger invoke + Webhook 支持 |
| 修改 | `gateway/gateway/api/runs.py` | Run Steps/Retry/Cancel 接口 |
| 修改 | `gateway/gateway/router.py` | 新增 metrics 路由 + trigger invoke |
| 新增 | `gateway/tests/test_runs_extended.py` | Run 扩展接口测试 |
| 新增 | `gateway/tests/test_metrics.py` | Metrics 接口测试 |
| 新增 | `gateway/tests/test_triggers_extended.py` | Trigger 扩展接口测试 |
| 修改 | `agenticorcha/README.md` | 部署说明完善 |
| 删除/归档 | `middleware/` | 遗留代码清理 |
| 修改 | `home/unified-portal/src/products/agenticorcha/` | 前端 Spec Lifecycle 页面对接 |
| 修改 | `home/unified-portal/src/products/agenticorcha/pages/RuntimeRuns.tsx` | RuntimeRuns 页面完善 |
| 修改 | `home/unified-portal/src/products/agenticorcha/pages/Triggers.tsx` | Trigger 页面对接 |

---

## 四、预计工时

| 阶段 | 任务 | 预计时间 |
|------|------|----------|
| Day 1 | middleware 清理 + README 完善 | 3 小时 |
| Day 2 | Trigger invoke + Webhook 支持 | 3 小时 |
| Day 3 | Run Steps/Retry/Cancel 接口 | 4 小时 |
| Day 4 | Runtime Metrics API + Health Check 增强 | 4 小时 |
| Day 5 | 前端 Spec Lifecycle 页面对接 | 4 小时 |
| Day 6 | 前端 RuntimeRuns + Trigger 页面对接 | 4 小时 |
| Day 7 | 测试补齐 + 回归验证 + 验收 | 4 小时 |

**总工期**: 7 个工作日

---

## 五、依赖关系

```
Sprint 4
├── 依赖 account.fipai.cn (JWT 验证) — Sprint 5 已完成
├── 依赖 appbuilder (端口 8030, Agent/Workflow/Trigger CRUD) — Sprint 1 已完成
├── 依赖 platform-runtime (端口 8011, 对话执行) — Sprint 2 已完善
├── 依赖 platform-control (端口 8010, 配置管理) — Sprint 3 Spec Lifecycle 已对接
├── 依赖 unified-portal (前端对接) — 需联调 Spec Lifecycle + RuntimeRuns + Triggers
└── 前置条件: Sprint 3 技术债务清理 + 前端深度对接
```

---

## 六、验收标准

1. `middleware/` 目录清理完成，无引用残留
2. `agenticorcha/README.md` 包含完整部署说明
3. `POST /api/v1/platform/triggers/{trigger_id}/invoke` 手动触发成功
4. `GET /api/v1/platform/agents/{agent_id}/runs/{run_id}/steps` 返回步骤详情
5. `POST /api/v1/platform/agents/{agent_id}/runs/{run_id}/retry` 重试成功
6. `POST /api/v1/platform/agents/{agent_id}/runs/{run_id}/cancel` 取消成功
7. `GET /api/v1/platform/metrics/runtime` 返回运行时指标
8. `/health` 返回详细服务状态
9. 前端 Spec Lifecycle 页面展示完整 lifecycle status
10. 前端 RuntimeRuns 页面展示 Run 详情和 Steps
11. 前端 Triggers 页面支持手动触发
12. `make ci-security-baseline` 全通过
13. `gateway/tests/` 全通过（157 + 新增）
