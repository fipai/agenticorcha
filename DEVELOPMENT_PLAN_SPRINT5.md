# AgenticOrcha Sprint 5 开发计划

> 创建日期: 2026-08-17
> 负责人: Agent-Orcha

---

## 一、当前状态（Sprint 4 完成后）

### 1.1 Sprint 4 完成的里程碑

根据 ROADMAP.md，AgenticOrcha Sprint 4（2026-08-17）已完成：

| 任务 | 状态 | 实现文件 |
|------|------|----------|
| 技术债务清理 | ✅ | middleware/ 已确认不存在，README.md 全面更新 |
| Trigger invoke 接口 | ✅ | `gateway/gateway/api/triggers.py` |
| Webhook Trigger 支持 | ✅ | `gateway/gateway/api/triggers.py` |
| Run Steps 详情 API | ✅ | `gateway/gateway/api/runs.py` |
| Run 重试接口 | ✅ | `gateway/gateway/api/runs.py` |
| Run 取消接口 | ✅ | `gateway/gateway/api/runs.py` |
| Runtime Metrics API | ✅ | `gateway/gateway/api/metrics.py` |
| Health Check 增强 | ✅ | `gateway/gateway/router.py` |
| gateway tests | ✅ | 183 passed |

### 1.2 Sprint 4 遗留事项

| 优先级 | 任务 | 说明 |
|--------|------|------|
| P1 | 前端 RuntimeRuns 页面对接 | 需 unified-portal 联调 Agent Runs 接口 |
| P1 | 前端 Spec Lifecycle 页面对接 | 需 unified-portal 联调 lifecycle API |
| P1 | 前端 Trigger 页面对接 | 需 unified-portal 联调 Trigger CRUD + invoke |
| P2 | Trigger + Adapter 联动 | 触发器执行后调用 adapters 作为后续步骤 |
| P2 | Adapter 配置化 | 外部系统适配器 URL/认证配置化 |
| P3 | 生产部署脚本完善 | k8s/docker-compose 生产环境验证 |
| P3 | API 文档生成 | OpenAPI/Swagger 文档完善 |

### 1.3 当前系统状态

```
AgenticOrcha 后端完成度: 85%
- Agent CRUD ✅
- Workflow CRUD ✅
- Trigger CRUD + invoke + Webhook ✅
- Chat + Chat History ✅
- Agent Runs + Run Steps + Retry + Cancel ✅
- Spec Lifecycle (Draft/Validate/Publish/Rollback) ✅
- External Adapters (data/ops/crm) ✅
- Audit Export Jobs + Events ✅
- Runtime Metrics + Health Check ✅
- JWT 认证 + 租户隔离 ✅

AgenticOrcha 前端完成度: 40%
- RuntimeRuns 页面: 占位组件，未对接真实 API
- Spec Lifecycle 页面: 未实现
- Trigger 页面: 未实现

待解锁:
- Trigger + Adapter 联动 (需要 platform-runtime 对接)
```

---

## 二、Sprint 5 任务清单

**目标**: 前端深度对接 + Trigger-Adapter 联动自动化 + 生产就绪加固 + Adapter 配置化

### 任务 5.1: 前端深度对接（与 unified-portal 并行）

**目标**: 完成 UnifiedPortal 前端与 AgenticOrcha API 的完整对接

#### 5.1.1 Spec Lifecycle 前端页面对接 (P1)

- [ ] Console Agent 详情页展示 lifecycle status
- [ ] 展示 current published version + last publish timestamp
- [ ] 展示 rollback target（存在时）
- [ ] 提供 publish/rollback 操作入口
- [ ] 展示 validation errors（validate 失败时）

**涉及文件**:
- `home/unified-portal/src/products/agenticorcha/`（前端）
- `gateway/gateway/api/spec.py`

---

#### 5.1.2 RuntimeRuns 页面对接完善 (P1)

- [ ] 确认 RuntimeRuns 页面数据来源
- [ ] 对接 Agent Runs 接口（GET /api/v1/platform/agents/{agent_id}/runs/）
- [ ] 对接 Run 详情接口（GET /api/v1/platform/agents/{agent_id}/runs/{run_id}/）
- [ ] 对接 Run Steps 接口（GET /api/v1/platform/agents/{agent_id}/runs/{run_id}/steps/）
- [ ] 添加运行详情查看
- [ ] 添加 Run Steps 详情展示
- [ ] 添加时间线视图

**涉及文件**:
- `home/unified-portal/src/products/agenticorcha/pages/RuntimeRuns.tsx`
- `gateway/gateway/api/runs.py`

---

#### 5.1.3 Trigger 页面对接 (P1)

- [ ] Trigger 列表页面对接（GET /api/v1/platform/triggers/）
- [ ] Trigger 创建/编辑页面对接（POST/PUT /api/v1/platform/triggers/）
- [ ] Trigger 删除页面对接（DELETE /api/v1/platform/triggers/{trigger_id}/）
- [ ] Trigger 手动触发按钮（POST /api/v1/platform/triggers/{trigger_id}/invoke）
- [ ] Trigger 执行历史展示（GET /api/v1/platform/triggers/{trigger_id}/runs/）

**涉及文件**:
- `home/unified-portal/src/products/agenticorcha/pages/Triggers.tsx`
- `gateway/gateway/api/triggers.py`

---

### 任务 5.2: Trigger-Adapter 联动自动化

**目标**: 实现触发器执行后自动调用外部适配器的能力

#### 5.2.1 Adapter 配置化 (P2)

- [ ] Adapter endpoint URL 配置化（支持环境变量/配置文件）
- [ ] Adapter authentication 配置化（API key/OAuth/token）
- [ ] Adapter timeout/retry 配置化
- [ ] Adapter health check 端点配置

**涉及文件**:
- `gateway/gateway/api/adapters.py`
- `gateway/gateway/settings.py`
- `gateway/.env`

---

#### 5.2.2 Trigger-Adapter 联动规则 (P2)

- [ ] Trigger 执行后自动调用指定 Adapter
- [ ] 定义 Trigger-Adapter 映射配置（trigger_id -> adapter_calls[]）
- [ ] 支持顺序调用和并行调用
- [ ] Adapter 调用结果持久化到 run steps
- [ ] 错误处理和重试策略

**涉及文件**:
- `gateway/gateway/api/triggers.py`
- `gateway/gateway/api/adapters.py`
- `platform-runtime/`（待对接）

---

### 任务 5.3: 生产就绪加固

**目标**: 确保系统满足生产环境要求

#### 5.3.1 生产部署脚本完善 (P3)

- [ ] docker-compose 生产配置（资源限制、健康检查、日志配置）
- [ ] kubernetes 部署清单完善（HPA、PDB、PodDisruptionBudget）
- [ ] 生产环境变量校验脚本
- [ ] 滚动更新和回滚流程文档

**涉及文件**:
- `agenticorcha/deploy/`
- `agenticorcha/docker-compose.yml`

---

#### 5.3.2 OpenAPI 文档完善 (P3)

- [ ] 所有 API 端点补充 Swagger 注解
- [ ] 请求/响应示例补充
- [ ] 错误码文档完善
- [ ] 生成 OpenAPI JSON/YAML

**涉及文件**:
- `gateway/gateway/api/`（各模块）
- `gateway/openapi.json`（生成）

---

### 任务 5.4: 测试与回归

#### 5.4.1 前端对接测试 (P1)

- [ ] Spec Lifecycle 前端页面对接测试
- [ ] RuntimeRuns 页面对接测试
- [ ] Trigger 页面对接测试

**涉及文件**:
- `home/unified-portal/src/products/agenticorcha/`（前端测试）

---

#### 5.4.2 新增接口测试 (P2)

- [ ] Adapter 配置化测试
- [ ] Trigger-Adapter 联动测试

**涉及文件**:
- `gateway/tests/test_adapters_extended.py`（新建）
- `gateway/tests/test_trigger_adapter_integration.py`（新建）

---

#### 5.4.3 回归验证

- [ ] 回归: `make ci-security-baseline` 全通过
- [ ] 回归: `gateway/tests/` 全通过（183 + 新增）
- [ ] 回归: `infrastructure/tests/` 全通过
- [ ] 回归: `appbuilder/tests/` 全通过

---

## 三、文件变更清单

| 操作 | 文件路径 | 说明 |
|------|----------|------|
| 修改 | `home/unified-portal/src/products/agenticorcha/pages/RuntimeRuns.tsx` | RuntimeRuns 页面完整对接 |
| 新增 | `home/unified-portal/src/products/agenticorcha/pages/SpecLifecycle.tsx` | Spec Lifecycle 页面 |
| 修改 | `home/unified-portal/src/products/agenticorcha/pages/Triggers.tsx` | Trigger 页面完整对接 |
| 修改 | `home/unified-portal/src/products/agenticorcha/api.ts` | API 服务层补充 |
| 修改 | `gateway/gateway/api/adapters.py` | Adapter 配置化支持 |
| 修改 | `gateway/gateway/api/triggers.py` | Trigger-Adapter 联动 |
| 修改 | `gateway/gateway/settings.py` | 新增 adapter 配置项 |
| 新增 | `gateway/tests/test_adapters_extended.py` | Adapter 扩展测试 |
| 新增 | `gateway/tests/test_trigger_adapter_integration.py` | Trigger-Adapter 联动测试 |
| 修改 | `agenticorcha/deploy/` | 生产部署脚本完善 |
| 修改 | `gateway/gateway/api/` | 补充 Swagger 注解 |

---

## 四、预计工时

| 阶段 | 任务 | 预计时间 |
|------|------|----------|
| Day 1 | 前端 RuntimeRuns 完整对接 | 4 小时 |
| Day 2 | 前端 Spec Lifecycle 页面对接 | 4 小时 |
| Day 3 | 前端 Trigger 页面对接 | 4 小时 |
| Day 4 | Adapter 配置化 | 3 小时 |
| Day 5 | Trigger-Adapter 联动 | 4 小时 |
| Day 6 | 生产部署脚本完善 + OpenAPI 文档 | 3 小时 |
| Day 7 | 前端对接测试 + 回归验证 | 4 小时 |

**总工期**: 7 个工作日

---

## 五、依赖关系

```
Sprint 5
├── 依赖 account.fipai.cn (JWT 验证) — Sprint 5 已完成
├── 依赖 appbuilder (端口 8030, Agent/Workflow/Trigger CRUD) — Sprint 1 已完成
├── 依赖 platform-runtime (端口 8011, 对话执行 + Adapter 调用) — Sprint 2 已完善
├── 依赖 platform-control (端口 8010, 配置管理) — Sprint 3 Spec Lifecycle 已对接
├── 依赖 unified-portal (前端对接) — Sprint 5 前端深度对接
└── 前置条件: Sprint 4 Trigger/Webhook + Run Steps + Metrics API 已完成
```

---

## 六、验收标准

1. 前端 RuntimeRuns 页面展示完整 Run 详情和 Steps
2. 前端 Spec Lifecycle 页面展示完整 lifecycle status（draft/validated/published + rollback）
3. 前端 Triggers 页面支持 CRUD + 手动触发
4. Adapter endpoint URL/认证支持配置化
5. Trigger 执行后可自动调用指定 Adapter（顺序/并行）
6. `make ci-security-baseline` 全通过
7. `gateway/tests/` 全通过（183 + 新增）
8. `pnpm build`（unified-portal）通过
