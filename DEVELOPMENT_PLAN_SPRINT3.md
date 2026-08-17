# AgenticOrcha Sprint 3 开发计划

> 创建日期: 2026-08-17
> 负责人: Agent-Orcha

---

## 一、当前状态（Sprint 2 完成后）

### 1.1 Sprint 2 完成的里程碑

根据 ROADMAP.md，AgenticOrcha Sprint 2（2026-08-17）已完成：

| 任务 | 状态 | 实现文件 |
|------|------|----------|
| docker-compose.yml 健康检查 + depends_on | ✅ | `docker-compose.yml` |
| router.py RUNTIME_TIMEOUT_SECONDS + 降级处理 | ✅ | `gateway/gateway/router.py` |
| health_check() 扩展检查所有下游服务 | ✅ | `gateway/gateway/router.py` |
| Chat 历史接口 | ✅ | GET /api/v1/chat/history/、GET /api/v1/platform/chat/history/ |
| Agent Runs 接口 | ✅ | GET /api/v1/platform/agents/{agent_id}/runs/、runs/{run_id}/ |
| 运行时链路测试 | ✅ | test_chat_runtime.py (11)、test_agent_runs.py (5)、test_downstream_degradation.py (4) |
| 安全基线回归 | ✅ | `make ci-security-baseline` 全通过（55 tests） |
| Gateway tests | ✅ | 84 passed |

### 1.2 Sprint 2 技术债务（待清理）

| 优先级 | 任务 | 说明 |
|--------|------|------|
| P2 | middleware/ 目录清理 | 遗留 Django Middleware 代码归档或删除 |
| P3 | README 部署说明完善 | 补充 docker-compose 快速开始、环境变量说明 |
| P3 | 前端 RuntimeRuns 页面对接 | 联调 Agent Runs 接口与前端展示 |

### 1.3 Sprint 3 架构方向

根据 `docs/current-architecture-baseline.md`、`docs/agent-spec-lifecycle.md`、`docs/runtime-execution-graph.md`，Sprint 3 聚焦以下能力：

1. **Control Plane Spec Lifecycle**: Agent 规范的 draft/validate/publish/rollback 全生命周期
2. **External Adapter Layer**: 标准化外部系统集成接口（data_platform/ops_brain/business_system）
3. **Async Audit Export Jobs**: 异步审计日志导出能力
4. **Webhook/Trigger 增强**: 触发器与外部适配器的联动

### 1.4 当前目录结构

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
│   │       └── product_proxy.py  # 产品代理
│   ├── tests/            # 测试 (84 passed)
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

## 二、Sprint 3 任务清单

**目标**: Control Plane Spec Lifecycle + External Adapter Layer + Async Audit Export + 前端对接完善

### 任务 3.1: Control Plane Spec Lifecycle API

**目标**: 实现 Agent 规范的 draft/validate/publish/rollback 全生命周期管理

#### 3.1.1 Spec Draft API (P1)

- [ ] `POST /api/v1/platform/agents/spec/draft` — 保存 Agent 规范草稿
- [ ] `GET /api/v1/platform/agents/{agent_id}/spec/draft` — 获取草稿
- [ ] 草稿保存时重置验证状态

**涉及文件**:
- `gateway/gateway/api/spec.py`（新建）
- `gateway/gateway/router.py`

---

#### 3.1.2 Spec Validate API (P1)

- [ ] `POST /api/v1/platform/agents/spec/validate` — 验证 Agent 规范
- [ ] 结构校验通过后状态更新为 `validated`
- [ ] 返回验证结果（pass/fail + 错误详情）

**涉及文件**:
- `gateway/gateway/api/spec.py`
- `gateway/gateway/router.py`

---

#### 3.1.3 Spec Publish API (P1)

- [ ] `POST /api/v1/platform/agents/spec/publish` — 发布 Agent 规范
- [ ] 前置条件：`validated=true`
- [ ] 创建不可变发布记录（含 version、published_at）
- [ ] 记录 rollback_target（发布前回滚点）

**涉及文件**:
- `gateway/gateway/api/spec.py`
- `gateway/gateway/router.py`

---

#### 3.1.4 Spec Rollback API (P1)

- [ ] `POST /api/v1/platform/agents/spec/rollback` — 回滚 Agent 规范
- [ ] 前置条件：目标版本存在于发布历史
- [ ] 切换当前指针到目标版本
- [ ] 追加回滚事件到历史记录

**涉及文件**:
- `gateway/gateway/api/spec.py`
- `gateway/gateway/router.py`

---

#### 3.1.5 Spec 版本历史 API (P2)

- [ ] `GET /api/v1/platform/agents/{agent_id}/spec/history` — 获取发布历史
- [ ] `GET /api/v1/platform/agents/{agent_id}/spec/current` — 获取当前版本信息

**涉及文件**:
- `gateway/gateway/api/spec.py`
- `gateway/gateway/router.py`

---

### 任务 3.2: External Adapter Layer

**目标**: 实现标准化外部系统集成接口，支持 data_platform、ops_brain、business_system 三类适配器

#### 3.2.1 Data Platform Adapter (P1)

- [ ] `POST /api/v1/adapters/data/query` — 结构化数据查询
- [ ] 租户上下文传播（X-Tenant-Id）
- [ ] 可配置超时 + 重试机制
- [ ] 错误分类（timeout/http_status/unknown）

**涉及文件**:
- `gateway/gateway/api/adapters.py`（新建）
- `gateway/gateway/router.py`

---

#### 3.2.2 Ops Brain Adapter (P1)

- [ ] `GET /api/v1/adapters/ops/metrics` — 指标获取
- [ ] `POST /api/v1/adapters/ops/insights` — 洞察发布
- [ ] 租户上下文传播
- [ ] 超时 + 重试 + 错误分类

**涉及文件**:
- `gateway/gateway/api/adapters.py`

---

#### 3.2.3 Business System Adapter (P1)

- [ ] `POST /api/v1/adapters/crm/lead` — CRM 线索创建
- [ ] `POST /api/v1/adapters/crm/lead/{lead_id}` — 线索更新
- [ ] 租户上下文传播
- [ ] 超时 + 重试 + 错误分类

**涉及文件**:
- `gateway/gateway/api/adapters.py`

---

### 任务 3.3: Async Audit Export Jobs

**目标**: 实现异步审计日志导出能力

#### 3.3.1 Export Job API (P1)

- [ ] `POST /api/v1/platform/audit/export-jobs` — 创建导出任务
- [ ] `GET /api/v1/platform/audit/export-jobs/{job_id}` — 查询导出状态
- [ ] `GET /api/v1/platform/audit/export-jobs/{job_id}/download` — 下载导出结果
- [ ] 导出结果 TTL：默认 1 小时后过期

**涉及文件**:
- `gateway/gateway/api/audit.py`（新建）
- `gateway/gateway/router.py`

---

#### 3.3.2 Audit Events API (P2)

- [ ] `GET /api/v1/platform/audit/events` — 查询审计事件
- [ ] 支持过滤：tenant_id、agent_id、action、actor、from_time、to_time
- [ ] 支持分页：page、page_size
- [ ] `GET /api/v1/platform/audit/events/export` — CSV 导出

**涉及文件**:
- `gateway/gateway/api/audit.py`

---

### 任务 3.4: Webhook/Trigger 增强

**目标**: 完善触发器与外部适配器的联动

#### 3.4.1 Trigger 触发器完善 (P2)

- [ ] `POST /api/v1/platform/triggers/{trigger_id}/invoke` — 手动触发触发器
- [ ] 触发器执行后可调用 adapters 作为后续步骤
- [ ] 错误持久化到 run steps

**涉及文件**:
- `gateway/gateway/api/triggers.py`
- `gateway/gateway/router.py`

---

### 任务 3.5: 前端对接完善

**目标**: 完成 UnifiedPortal 前端与新 API 的对接

#### 3.5.1 Agent Spec Lifecycle 前端对接 (P2)

- [ ] Console Agent 详情页展示 lifecycle status
- [ ] 展示 current published version + last publish timestamp
- [ ] 展示 rollback target（存在时）
- [ ] 提供 publish/rollback 操作入口

**涉及文件**:
- `home/unified-portal/src/products/agenticorcha/`（前端）
- `gateway/gateway/api/spec.py`

---

#### 3.5.2 RuntimeRuns 页面对接完善 (P3)

- [ ] 确认 RuntimeRuns 页面数据来源
- [ ] 对接 Agent Runs 接口
- [ ] 添加运行详情查看

**涉及文件**:
- `home/unified-portal/src/products/agenticorcha/pages/RuntimeRuns.tsx`
- `gateway/gateway/api/runs.py`

---

### 任务 3.6: 技术债务清理

#### 3.6.1 middleware/ 目录清理 (P2)

- [ ] 确认 `middleware/` 目录内容
- [ ] 如已无引用，移至 `archive/middleware_legacy/` 或删除
- [ ] 确认无影响后更新 IMPORT 路径

**涉及文件**:
- `middleware/` 目录
- 相关 import 文件

---

#### 3.6.2 README 部署说明完善 (P3)

- [ ] 补充 docker-compose 快速开始
- [ ] 补充环境变量说明（JWT_SECRET、ACCOUNT_API_URL、ADAPTER_TIMEOUT 等）
- [ ] 补充下游服务依赖说明

**涉及文件**:
- `agenticorcha/README.md`

---

### 任务 3.7: 测试与回归

#### 3.7.1 Spec Lifecycle 测试 (P1)

- [ ] 补充 Spec Draft/Validate/Publish/Rollback 接口测试
- [ ] 补充版本历史接口测试

**涉及文件**:
- `gateway/tests/test_spec_lifecycle.py`（新建）

---

#### 3.7.2 Adapter Layer 测试 (P1)

- [ ] 补充 Data Platform Adapter 测试
- [ ] 补充 Ops Brain Adapter 测试
- [ ] 补充 Business System Adapter 测试

**涉及文件**:
- `gateway/tests/test_adapters.py`（新建）

---

#### 3.7.3 Audit Export 测试 (P2)

- [ ] 补充 Export Jobs 接口测试
- [ ] 补充 Audit Events 接口测试

**涉及文件**:
- `gateway/tests/test_audit_export.py`（新建）

---

#### 3.7.4 回归验证

- [ ] 回归: `make ci-security-baseline` 全通过
- [ ] 回归: `gateway/tests/` 全通过
- [ ] 回归: `infrastructure/tests/` 全通过
- [ ] 回归: `appbuilder/tests/` 全通过

---

## 三、文件变更清单

| 操作 | 文件路径 | 说明 |
|------|----------|------|
| 新增 | `gateway/gateway/api/spec.py` | Spec Lifecycle API（Draft/Validate/Publish/Rollback/History） |
| 新增 | `gateway/gateway/api/adapters.py` | External Adapter Layer API |
| 新增 | `gateway/gateway/api/audit.py` | Audit Export Jobs + Events API |
| 修改 | `gateway/gateway/router.py` | 新增 spec/adapters/audit 路由 |
| 新增 | `gateway/tests/test_spec_lifecycle.py` | Spec Lifecycle 接口测试 |
| 新增 | `gateway/tests/test_adapters.py` | Adapter Layer 接口测试 |
| 新增 | `gateway/tests/test_audit_export.py` | Audit Export 接口测试 |
| 修改 | `docker-compose.yml` | 确认启动顺序 |
| 修改 | `agenticorcha/README.md` | 部署说明完善 |
| 删除/归档 | `middleware/` | 遗留代码清理 |
| 修改 | `home/unified-portal/src/products/agenticorcha/` | 前端 Spec Lifecycle 页面对接 |
| 修改 | `home/unified-portal/src/products/agenticorcha/pages/RuntimeRuns.tsx` | RuntimeRuns 页面完善 |

---

## 四、预计工时

| 阶段 | 任务 | 预计时间 |
|------|------|----------|
| Day 1 | Spec Lifecycle API（Draft/Validate/Publish/Rollback）+ 路由注册 | 4 小时 |
| Day 2 | Spec Version History API + 前端对接 | 4 小时 |
| Day 3 | External Adapter Layer（data/ops/crm）+ 路由注册 | 4 小时 |
| Day 4 | Audit Export Jobs + Events API | 4 小时 |
| Day 5 | Webhook/Trigger 增强 + middleware 清理 | 3 小时 |
| Day 6 | 补充测试用例（spec/adapter/audit）+ 回归验证 | 4 小时 |
| Day 7 | README 完善 + 最终回归 + 验收 | 3 小时 |

**总工期**: 7 个工作日

---

## 五、依赖关系

```
Sprint 3
├── 依赖 account.fipai.cn (JWT 验证) — 已完成
├── 依赖 appbuilder (端口 8030, Agent/Workflow CRUD) — Sprint 1 已完成
├── 依赖 platform-runtime (端口 8011, 对话执行) — Sprint 2 已完善
├── 依赖 platform-control (端口 8010, 配置管理) — 需对接 Spec Lifecycle
├── 依赖 unified-portal (前端对接) — 需联调 Spec Lifecycle + RuntimeRuns
└── 前置条件: Sprint 2 技术债务清理
```

---

## 六、验收标准

1. `POST /api/v1/platform/agents/spec/draft` 保存草稿成功，状态为 draft
2. `POST /api/v1/platform/agents/spec/validate` 验证通过后状态为 validated
3. `POST /api/v1/platform/agents/spec/publish` 发布成功，创建不可变版本记录
4. `POST /api/v1/platform/agents/spec/rollback` 回滚成功，历史追加回滚事件
5. `GET /api/v1/platform/agents/{agent_id}/spec/history` 返回完整发布历史
6. `POST /api/v1/adapters/data/query` 返回结构化查询结果
7. `POST /api/v1/adapters/ops/insights` 发布洞察成功
8. `POST /api/v1/adapters/crm/lead` 创建 CRM 线索成功
9. `POST /api/v1/platform/audit/export-jobs` 创建异步导出任务
10. `GET /api/v1/platform/audit/export-jobs/{job_id}/download` 可下载导出结果
11. `make ci-security-baseline` 全通过
12. `gateway/tests/` 全通过（84 + 新增）
