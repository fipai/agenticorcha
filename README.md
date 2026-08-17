# AgenticOrcha - 智能体编排平台

企业级 AI Agent 平台，支持主动编排。

## 目录

- [快速开始](#快速开始)
  - [Docker Compose](#docker-compose)
  - [手动启动](#手动启动)
- [环境变量](#环境变量)
- [下游服务依赖](#下游服务依赖)
- [API 文档](#api-文档)
  - [Spec Lifecycle API](#spec-lifecycle-api)
  - [External Adapter API](#external-adapter-api)
  - [Trigger API](#trigger-api)
  - [Run Management API](#run-management-api)
  - [Metrics API](#metrics-api)
- [架构图](#架构图)

---

## 快速开始

### Docker Compose

```bash
# 克隆项目
git clone https://github.com/your-org/agenticorcha.git
cd agenticorcha

# 启动所有服务
docker-compose up -d

# 查看服务状态
docker-compose ps

# 查看日志
docker-compose logs -f gateway

# 停止服务
docker-compose down
```

### 手动启动

```bash
# 1. 启动 Infrastructure (认证/模型网关/审计)
cd infrastructure
pip install -r requirements.txt
uvicorn app.main:app --host 0.0.0.0 --port 8020 --reload

# 2. 启动 Gateway (统一入口)
cd gateway
pip install -r requirements.txt
uvicorn gateway.main:app --host 0.0.0.0 --port 8000 --reload

# 3. 启动 AppBuilder (Agent CRUD)
cd appbuilder
uvicorn app.main:app --host 0.0.0.0 --port 8030 --reload

# 4. 启动 Platform Runtime (执行引擎)
cd platform-runtime
uvicorn app.main:app --host 0.0.0.0 --port 8011 --reload

# 5. 启动 Platform Control (配置管理)
cd platform-control
uvicorn app.main:app --host 0.0.0.0 --port 8010 --reload
```

### 默认账号

- Email: admin@fipai.cn
- Password: admin123456

---

## 环境变量

Gateway 服务支持以下环境变量配置：

| 变量名 | 默认值 | 说明 |
|--------|--------|------|
| `DEBUG` | `true` | 调试模式 |
| `APP_NAME` | `FIPAI Gateway` | 应用名称 |
| `HOST` | `0.0.0.0` | 服务监听地址 |
| `PORT` | `8000` | 服务监听端口 |

### 下游服务地址

| 变量名 | 默认值 | 说明 |
|--------|--------|------|
| `RUNTIME_BASE_URL` | `http://localhost:8011` | Platform Runtime 地址 |
| `CONTROL_BASE_URL` | `http://localhost:8010` | Platform Control 地址 |
| `AGENTBUILDER_BASE_URL` | `http://localhost:8030` | AppBuilder 地址 |
| `INFRA_BASE_URL` | `http://localhost:8020` | Infrastructure 地址 |

### 安全配置

| 变量名 | 默认值 | 说明 |
|--------|--------|------|
| `CONTROL_API_TOKEN` | `dev-control-token` | Platform Control API 访问令牌 |
| `INFRA_INTERNAL_TOKEN` | `dev-internal-token` | Infrastructure 内部访问令牌 |
| `JWT_AUTH_MIDDLEWARE_ENABLED` | `false` | 启用 JWT 认证中间件 |

### Account API (JWT 验证)

| 变量名 | 默认值 | 说明 |
|--------|--------|------|
| `ACCOUNT_API_URL` | `https://account.fipai.cn` | 账号系统 API 地址 |
| `JWT_SECRET` | - | JWT 密钥（生产环境必填）|

### LLM 配置

| 变量名 | 默认值 | 说明 |
|--------|--------|------|
| `OPENAI_API_KEY` | - | OpenAI API Key |
| `OPENAI_BASE_URL` | `https://api.openai.com/v1` | OpenAI API 地址 |
| `OPENAI_DEFAULT_MODEL` | `gpt-4o-mini` | 默认模型 |
| `ANTHROPIC_API_KEY` | - | Anthropic API Key |

### Channel 路由配置

| 变量名 | 默认值 | 说明 |
|--------|--------|------|
| `CHANNEL1_MAX_LENGTH` | `50` | 简单问答最大字符数 |

### CORS 配置

| 变量名 | 默认值 | 说明 |
|--------|--------|------|
| `CORS_ORIGINS` | - | 逗号分隔的允许域名列表 |

### Adapter 超时配置

| 变量名 | 默认值 | 说明 |
|--------|--------|------|
| `ADAPTER_TIMEOUT` | `30.0` | Adapter 请求超时（秒）|
| `ADAPTER_MAX_RETRIES` | `2` | Adapter 最大重试次数 |

---

## 下游服务依赖

Gateway 依赖以下下游服务：

| 服务 | 端口 | 依赖说明 |
|------|------|----------|
| **Platform Runtime** | 8011 | Agent 执行引擎，处理复杂对话 |
| **Platform Control** | 8010 | 配置管理，Spec Lifecycle 持久化 |
| **AppBuilder** | 8030 | Agent/Workflow/Trigger CRUD |
| **Infrastructure** | 8020 | 认证、LLM 调用、审计日志 |

### 健康检查

```bash
# Gateway 健康检查（包含下游服务状态）
curl http://localhost:8000/health

# 返回示例
{
  "gateway": "ok",
  "status": "healthy",
  "services": {
    "platform_runtime": {"status": "ok", "response_time_ms": 12},
    "platform_control": {"status": "ok", "response_time_ms": 8},
    "agentbuilder": {"status": "ok", "response_time_ms": 15},
    "infrastructure": {"status": "ok", "response_time_ms": 10},
    "direct_llm": {"status": "ok", "response_time_ms": null}
  }
}
```

---

## API 文档

Gateway 在 `/docs` 提供完整的 OpenAPI 文档。

### 核心端点

| 端点 | 说明 |
|------|------|
| `POST /api/v1/chat` | 智能体对话（自动路由）|
| `POST /api/v1/chat/stream` | 流式对话 |
| `GET/POST /api/v1/platform/agents` | Agent CRUD |
| `GET/POST /api/v1/platform/workflows` | Workflow CRUD |
| `GET/POST /api/v1/platform/triggers` | Trigger CRUD |

---

### Spec Lifecycle API

Agent 规范生命周期管理，支持草稿、保存、验证、发布、回滚。

#### 保存草稿

```bash
POST /api/v1/platform/agents/spec/draft
Content-Type: application/json

{
  "agent_id": "agent_001",
  "spec": {
    "name": "My Agent",
    "description": "An example agent",
    "version": "1.0.0"
  }
}
```

#### 验证规范

```bash
POST /api/v1/platform/agents/spec/validate
Content-Type: application/json

{
  "agent_id": "agent_001",
  "spec": {
    "name": "My Agent",
    "description": "An example agent"
  }
}

# 返回
{
  "agent_id": "agent_001",
  "status": "validated",
  "validated": true,
  "errors": [],
  "validated_at": "2026-08-17T10:00:00Z",
  "message": "Validation passed"
}
```

#### 发布规范

```bash
POST /api/v1/platform/agents/spec/publish
Content-Type: application/json

{
  "agent_id": "agent_001",
  "spec": {...},
  "operator_id": "user_123",
  "changelog": "Initial release"
}
```

#### 回滚规范

```bash
POST /api/v1/platform/agents/spec/rollback
Content-Type: application/json

{
  "agent_id": "agent_001",
  "target_version": "v1.0.0",
  "reason": "Bug in v2.0.0"
}
```

#### 获取当前版本

```bash
GET /api/v1/platform/agents/{agent_id}/spec/current
```

#### 获取版本历史

```bash
GET /api/v1/platform/agents/{agent_id}/spec/history
```

---

### External Adapter API

外部系统集成适配器，支持 Data、Ops、CRM 三大类。

#### Data Adapter（数据平台）

```bash
POST /api/v1/adapters/data/query
Content-Type: application/json

{
  "query": "SELECT * FROM users LIMIT 10",
  "timeout": 30.0
}

# 返回
{
  "success": true,
  "data": [...],
  "row_count": 10
}
```

#### Ops Adapter（运营分析）

```bash
POST /api/v1/adapters/ops/metrics
Content-Type: application/json

{
  "metric_names": ["active_users", "conversion_rate"],
  "time_range": "1h"
}
```

#### CRM Adapter（客户管理）

```bash
POST /api/v1/adapters/crm/leads
Content-Type: application/json

{
  "name": "张三",
  "company": "示例公司",
  "email": "zhangsan@example.com",
  "source": "api"
}
```

---

### Trigger API

#### 手动触发

```bash
POST /api/v1/platform/triggers/{trigger_id}/invoke
Content-Type: application/json

{
  "payload": {"key": "value"},
  "operator_id": "user_123"
}

# 返回
{
  "trigger_id": "trigger_001",
  "run_id": "run_abc123",
  "status": "completed",
  "invoked_at": "2026-08-17T10:00:00Z",
  "message": "Trigger trigger_001 invoked successfully"
}
```

#### Webhook 回调

```bash
POST /api/v1/platform/triggers/webhook/{trigger_id}
Content-Type: application/json
X-Hub-Signature-256: sha256=xxx  # 可选签名

{
  "event": "push",
  "data": {"ref": "refs/heads/main"}
}
```

#### 查看 Trigger 运行记录

```bash
GET /api/v1/platform/triggers/{trigger_id}/runs
GET /api/v1/platform/triggers/{trigger_id}/runs/{run_id}
```

---

### Run Management API

#### 获取 Run 步骤详情

```bash
GET /api/v1/platform/agents/{agent_id}/runs/{run_id}/steps?page=1&page_size=20

# 返回
{
  "run_id": "run_abc123",
  "agent_id": "agent_001",
  "total": 5,
  "steps": [
    {
      "step_id": "step_0",
      "step_type": "agent_execute",
      "status": "completed",
      "started_at": "2026-08-17T10:00:00Z",
      "finished_at": "2026-08-17T10:00:05Z",
      "duration_ms": 5000
    }
  ]
}
```

#### 重试失败的 Run

```bash
POST /api/v1/platform/agents/{agent_id}/runs/{run_id}/retry

# 返回
{
  "original_run_id": "run_abc123",
  "new_run_id": "run_def456",
  "status": "pending",
  "created_at": "2026-08-17T10:01:00Z",
  "message": "Run run_abc123 retry queued as run_def456"
}
```

#### 取消运行中的 Run

```bash
POST /api/v1/platform/agents/{agent_id}/runs/{run_id}/cancel

# 返回
{
  "run_id": "run_abc123",
  "status": "cancelled",
  "cancelled_at": "2026-08-17T10:00:30Z",
  "message": "Run run_abc123 has been cancelled"
}
```

---

### Metrics API

#### Runtime 运行指标

```bash
GET /api/v1/platform/metrics/runtime?agent_id=agent_001&time_range=24h

# 返回
{
  "total_runs": 1500,
  "success_rate": 94.5,
  "avg_duration_ms": 2500,
  "pending_count": 12,
  "failed_count": 45,
  "completed_count": 1410,
  "running_count": 33,
  "period_start": "2026-08-16T10:00:00Z",
  "period_end": "2026-08-17T10:00:00Z",
  "by_agent": {
    "agent_001": {
      "total_runs": 500,
      "success_rate": 95.2,
      "avg_duration_ms": 2300,
      "completed": 476,
      "failed": 15
    }
  },
  "by_status": {
    "completed": 1410,
    "failed": 45,
    "running": 33,
    "pending": 12
  }
}
```

---

## 架构图

```
用户请求 → Gateway (8000) → Infrastructure (8020) [Auth/Model/Audit]
                              ↓
                          AppBuilder (8030) [Agent/Workflow CRUD]
                              ↓
                          Platform-Runtime (8011) [执行引擎]
                              ↓
                          Infrastructure (8020) [LLM 调用]
```

Gateway 采用三层架构：
1. **入口层（Gateway）**：统一入口，负责路由、限流、认证
2. **服务层（AppBuilder/Runtime/Control）**：业务逻辑处理
3. **基础设施层（Infrastructure）**：认证、模型调用、审计

---

## 相关项目

- [account/fipai-account](file://../account/fipai-account) - 账号系统 (account.fipai.cn)
- [home/unified-portal](file://../home/unified-portal) - 统一门户 (home.fipai.cn)
- [datacognis](file://../datacognis) - 数据认知平台
- [website](file://../website) - 官网前端
- [cms-admin](file://../cms-admin) - CMS 管理后台
- [fipai-console](file://../fipai-console) - 管理控制台
