# AgenticOrchaConsole ↔ AgenticOrcha 集成契约（v1.0）

> 适用范围：AgenticOrchaConsole（配置后台，Java Spring Boot）通过 HTTP 调用 AgenticOrcha（执行前台，Python FastAPI），完成"配置 → 执行"链路。
>
> 关键约束：
> - AgenticOrchaConsole **不自实现智能体执行/沙箱/LLM 编排**，仅做配置 CRUD + 业务聚合
> - 所有跨服务调用走 HTTP + JSON；流式场景用 SSE（`text/event-stream`）
> - 鉴权桥接：AgenticOrchaConsole 用 JWT；调用 AgenticOrcha 时用 `AGENTICORCHA_API_TOKEN` 或 fip-issued JWT（X-Internal-Token）
> - 错误码语义：AgenticOrchaConsole 错误体 `{requestId,errorCode,errorMessage,details,timestamp}` 覆盖 fip 的 `{code,data,msg}` 归一

---

## 1. 服务清单与端口

| 服务 | dev 端口 | compose 端口 | 角色 |
|---|---|---|---|
| AgenticOrchaConsole | 8081（建议）| 8081（容器）| 配置后台入口 |
| AgenticOrcha Unified Gateway | 9998 | 9998 | 路由聚合 / Dify 桥接 |
| AgenticOrcha Agent Gateway | 8081（宿主）| 8080（容器内）| SingleAgent 主链 |
| AgenticOrcha DirectLLM | 7998 | 7998 | 流式 fallback |
| Mock execd | 44772 | — | dev 沙箱 |
| 真实 execd | — | 44772 | prod proot 沙箱 |

> ⚠️ AgenticOrchaConsole 默认端口与 Agent Gateway 宿主端口冲突，需调整为 **8081 → AgenticOrchaConsole** 与 **Agent Gateway 改 18080**（待 fip_platform 改 compose 端口映射；或 AgenticOrchaConsole 用 8082）。

---

## 2. 接口契约清单

### 2.1 Unified Gateway（`/api/v1/*`，FastAPI :9998）

| 方法 | 路径 | 用途 | AgenticOrchaConsole 是否调用 |
|---|---|---|---|
| GET | `/health` | 健康检查 | ✅ 配置后台启动时 ping |
| POST | `/api/v1/chat` | SSE 主链路（强制路由）| ❌ 用户侧调用，配置后台不直接调 |
| POST | `/api/v1/skills` | 技能列表（dev DB + SkillDescriptionService fallback）| ✅ builder-skills 详情聚合 |
| GET | `/api/v1/agents` | 智能体列表 | ✅ builder-agents 列表 |
| GET | `/api/v1/resources` | 资源 | ✅ builder-knowledge 资源聚合 |
| GET | `/api/v1/sessions` | 会话列表 | ✅ runtime-logs 关联查询 |
| GET | `/api/v1/sessions/{conv_id}` | 会话详情 | ✅ runtime-logs 详情 |
| GET | `/api/v1/sessions/{conv_id}/messages` | 会话消息 | ✅ runtime-logs 历史 |
| GET | `/api/v1/artifacts` | 产出物 | ✅ builder-workflows 关联 |
| GET | `/api/v1/tasks` | 任务列表 | ✅ runtime-overview |
| GET | `/api/v1/notifications` | 通知 | ✅ platform-audit 关联 |
| POST | `/api/v1/dify/chat` | Dify 旁路 | ❌ 用户侧调用 |
| GET | `/api/v1/dify/conversations/recent` 等 | Dify 会话 | ⚠️ 仅企业接入场景 |

### 2.2 Agent Gateway（`/api/*` + `/api/partner/chat`，FastAPI :8081/容器内 :8080）

| 方法 | 路径 | 用途 | AgenticOrchaConsole 是否调用 |
|---|---|---|---|
| GET | `/healthz`, `/readyz` | 探活 | ✅ 启动时 + 心跳 |
| GET | `/api/auth/status` | 当前鉴权状态 | ⚠️ 仅诊断 |
| POST | `/api/auth/login` | 登录 | ⚠️ 由 AgenticOrchaConsole 代理转发（统一鉴权）|
| GET | `/api/skills` | 技能（含版本/owner） | ✅ builder-skills 详情 |
| GET | `/api/users` | 用户列表 | ✅ platform-users 对齐 |
| GET | `/api/models` | 模型配置 | ✅ builder-channels/models |
| POST | `/api/admin/drain/start` | 开始 drain（优雅停机）| ⚠️ 运维调用 |
| POST | `/api/admin/drain/stop` | 停止 drain | ⚠️ 运维调用 |
| GET | `/api/admin/drain/status` | drain 状态 | ✅ runtime-overview 健康度 |
| POST | `/api/admin/reload-config` | 重载配置 | ✅ 配置变更后调用 |
| GET | `/api/sessions` | 会话列表（含 agent 维度）| ✅ runtime-overview |
| GET | `/api/sessions/detail` | 会话详情（含 checkpoint events）| ✅ runtime-logs |
| POST | `/api/sessions/fork-debug` | fork 调试会话 | ⚠️ 高级诊断 |
| GET | `/api/session-info` | 当前会话信息 | ❌ 用户侧 |
| POST | `/files` | 文件部署（skill 文件写入）| ⚠️ builder-skills 上传 |
| POST | `/api/chat` | chat 主链路 | ❌ 用户侧 |
| POST | `/api/partner/chat` | partner 协议 chat | ❌ 用户侧 |

### 2.3 DirectLLM（`/fast_direct_llm`，FastAPI :7998）

| 方法 | 路径 | 用途 | 认证 | AgenticOrchaConsole 是否调用 |
|---|---|---|---|---|
| GET | `/health` | 健康检查 | 无 | ✅ |
| POST | `/fast_direct_llm` | 流式应答（fallback 路径）| `X-Internal-Token`（`AUTH_REQUIRED=true` 时强制）| ❌ 用户侧；仅监控 |

---

## 3. 响应模型归一

### 3.1 fip_platform 当前响应（`entity/api_response.py`）

```python
class APIResponse:
    @staticmethod
    def succeed(data=None, msg=''):
        return {"code": 0, "data": data, "msg": msg or "请求成功"}

    @staticmethod
    def fail(msg=''):
        return {"code": 0, "data": None, "msg": msg or "请求失败"}
```

⚠️ 当前 fip 错误响应的 `code` 也写 0（与成功相同），仅靠 HTTP status 区分 — **这是一个已知的语义缺陷**，建议 AgenticOrcha 团队修复：失败时 `code != 0`（例如 -1 / 业务码）。

### 3.2 AgenticOrchaConsole 归一（统一对外）

```json
{
  "requestId": "req_20260829_xxx",
  "errorCode": "AUTH_INVALID_TOKEN",
  "errorMessage": "Token is invalid or expired",
  "details": { "field": "authorization" },
  "timestamp": "2026-08-29T10:30:00Z"
}
```

**成功响应**：

```json
{
  "requestId": "req_20260829_xxx",
  "data": { ... },
  "timestamp": "2026-08-29T10:30:00Z"
}
```

### 3.3 `FipErrorNormalizer` 映射表

| fip HTTP | fip msg / data.code | AgenticOrchaConsole errorCode |
|---|---|---|
| 400 | 参数校验失败 | `VALIDATION_ERROR` |
| 401 | 未登录 / token 过期 | `AUTH_INVALID_TOKEN` |
| 403 | 无权限 | `AUTH_FORBIDDEN` |
| 404 | 资源不存在 | `RESOURCE_NOT_FOUND` |
| 409 | 冲突 | `RESOURCE_CONFLICT` |
| 429 | 限流 | `RATE_LIMITED` |
| 500 | 内部错误 | `INTERNAL_ERROR` |
| 502 | 网关不可达 | `FIP_UNREACHABLE` |
| 503 | 服务不可用（Dify 等）| `FIP_UNREACHABLE` |
| 504 | 超时 | `FIP_TIMEOUT` |

---

## 4. 鉴权桥接（JWT → fip）

### 4.1 AgenticOrchaConsole 内部（对齐 FIP JWT Claims v1）

- 接受 `Authorization: Bearer <JWT>`（来自鉴权机 `https://account.fipai.cn`）
- `principal_type=user` 时必须有 `user_id`，且 `service_name` 必须为 `null`；Console 不接受 service principal 访问用户控制台。
- Gateway 对 `principal_type=service` 只接受非空 `service_name`、`user_id=null`、空 `roles` 和空 `platform_roles`。
- **强制字段**（v1 schema，commit `db2a201`，tag `contracts-v1.0.0`）：
  - `iss=https://account.fipai.cn`
  - `aud=fip-api`
  - `token_type=access`
  - `user_id`（**不**用 `sub`）
  - `tenant_id`（snake_case）
  - `product_scopes=["agenticorcha", ...]`（必须包含 `agenticorcha`）
  - `roles[]`（当前租户的角色）
  - `platform_roles[]`（平台级角色，仅 `platform_admin` 允许）
  - `iat`、`exp`
- 业务校验：`token_type == access` ∧ `product_scopes ⊇ agenticorcha` ∧ `tenant_id != null` ∧ `X-Tenant-Id == JWT.tenant_id`
- 写 `UserPrincipal{userId, username, tenantId, roles, platformRoles, productScopes, source="JWT"}` 到 `SecurityContext`

> 详见 `nxdata/chatbot-service/epics/JWT-CLAIMS-SPEC-v1.md`（实施规范，含错误码、@PreAuthorize 模板、Mock Token）。

### 4.2 调用 AgenticOrcha 时

AgenticOrchaConsole 用三种方式之一（在 `FipConfig` 中配置）：

| 模式 | 配置 | 适用 |
|---|---|---|
| Static Token | `AGENTICORCHA_API_TOKEN`（环境变量）| dev / 内网 |
| 兑换 Token | AgenticOrchaConsole POST `/api/auth/login` 拿短期 token + 缓存 | prod（更安全） |
| 透传 JWT | AgenticOrcha 校验相同 JWT（双方信任同一 issuer）| 未来统一鉴权时 |

**当前推荐**：Static Token（dev）+ 兑换 Token（prod）。

Header 注入：

```
X-Internal-Token: <AGENTICORCHA_API_TOKEN 或兑换的短期 token>
X-Request-Id: <UUID>          # 透传，用于链路追踪
X-Tenant-Id: <tenantId>        # 从 JWT claims 注入
X-User-Id: <userId>            # 审计用
```

### 4.3 AgenticOrcha 侧接入（待 fip_platform 改动）

fip_platform 当前鉴权是 **本系统登录态**（`AGENTICORCHA_WEB_PASSWORD` 环境变量 + session）；为支持 AgenticOrchaConsole 跨服务调用，需扩展：

- 新增 `X-Internal-Token` 校验逻辑（`gateway/unified_main.py` lifespan 内读取）
- `/api/admin/*`、`/api/sessions/detail`、`/api/users`、`/api/models` 等 Admin 路径需要"内部 token 通过 + 普通用户 token 也通过"双轨
- 详细 fip_platform 改动建议见 `docs/FIP-PLATFORM-INTERNAL-AUTH-DESIGN.md`（待写）

---

## 5. Resilience4j 配置（AgenticOrchaConsole 侧）

```yaml
agenticorcha:
  fip:
    connect-timeout-ms: 3000
    read-timeout-ms: 5000
    retry:
      max-attempts: 2
      backoff-ms: 200
    circuit-breaker:
      failure-rate-threshold: 50
      sliding-window-size: 10
      wait-duration-in-open-state-ms: 10000
      permitted-calls-in-half-open: 3
    timeout:
      duration-ms: 5000
```

Java 侧（`FipConfig.java`）：

```java
@Configuration
public class FipConfig {

    @Bean
    public RestTemplate fipRestTemplate(RestTemplateBuilder builder,
                                        @Value("${agenticorcha.fip.connect-timeout-ms}") int ct,
                                        @Value("${agenticorcha.fip.read-timeout-ms}") int rt) {
        return builder
            .setConnectTimeout(Duration.ofMillis(ct))
            .setReadTimeout(Duration.ofMillis(rt))
            .additionalInterceptors(new TraceIdInterceptor(), new InternalTokenInterceptor())
            .build();
    }

    @Bean
    public CircuitBreakerConfigCustomizer fipBreakerCustomizer() {
        return cb -> cb.slidingWindowSize(10).failureRateThreshold(50);
    }
}
```

---

## 6. 数据模型对齐（关键实体）

### 6.1 Agent（builder-agents）

| 字段 | fip Agent Gateway 字段 | AgenticOrchaConsole DTO |
|---|---|---|
| id | `agent_id`（path 参数）| `id: String` |
| name | `name` | `name: String` |
| description | `description` | `description: String` |
| owner_type | `owner_type: 1/2` | `ownerType: "PERSONAL"/"PLATFORM"` |
| owner_id | `owner_id` | `ownerId: String` |
| version_type | `version_type: 2`（wire-stable）| `versionType: Integer` |
| identity | `AGENT_IDENTITY_NAME` 默认 "AgenticOrcha" | `identity: String` |
| skills | `general_skills_info[]` | `skills: List<SkillRef>` |
| status | `RUNNING/PAUSED`（推断）| `status: "ENABLED"/"DISABLED"` |

⚠️ wire-stable 字段（前端/后端硬编码）：`version_type=2`、`owner_type=1/2` **不允许修改**。

### 6.2 Skill（builder-skills）

参考 `entity/chat_request.py:Skill`：

```python
class Skill(BaseModel):
    name: str
    type: str
    display_name: str
    description: Optional[str]
    in_parameters: Optional[List[InParameter]]
    out_parameters: Optional[List[OutParameter]]
```

AgenticOrchaConsole DTO 对齐（camelCase）：

```java
public record SkillDto(
    String name,
    String type,
    String displayName,
    String description,
    List<InParameterDto> inParameters,
    List<OutParameterDto> outParameters
) {}
```

### 6.3 Session（runtime-logs）

参考 `entity/message.py`：

```python
Role = 'system' | 'user' | 'assistant' | 'tool' | 'function'
class ZxhToolCall(BaseModel): id, name, arguments
class ChatTextContentPart(BaseModel): type='text', text
```

AgenticOrchaConsole DTO（camelCase + ISO 8601 UTC）：

```java
public record SessionMessageDto(
    String id,
    Role role,                          // SYSTEM|USER|ASSISTANT|TOOL|FUNCTION
    String content,
    String contentType,                 // text|markdown|json|...
    Instant createdAt,                  // UTC ISO 8601
    List<ToolCallDto> toolCalls
) {}
```

### 6.4 Env（JWT claims → fip env）

参考 `entity/env.py`：

```python
class Env(BaseModel):
    user_id: int (alias='userId')
    enterprise_id: int (alias='enterpriseId')
    group_id: int (alias='groupId')
    location_info: str
    pig_farm_id: int (alias='pigFarmId')
    deep_analysis: int (alias='expert_channel')
```

AgenticOrchaConsole 调用 fip 时，env 字段从 JWT claims + UserPrincipal 构造：

```java
public record FipEnv(int userId, int enterpriseId, int groupId, int pigFarmId) {
    public static FipEnv from(UserPrincipal p) {
        return new FipEnv(Integer.parseInt(p.userId()),
            Integer.parseInt(p.tenantId()), 0, 0);
    }
}
```

---

## 7. SSE 流式契约（仅用户侧，不在控制台范围）

⚠️ **AgenticOrchaConsole 不直接处理 SSE 流**；SSE 是用户与 AgentOrcha 之间的链路。但控制台可能需要：

- `runtime-logs` 展示流式回放（从 checkpoint 翻译，**不是流式**）
- `runtime-overview` 展示实时 token 用量（**轮询 /metrics**，不是流式）

如未来 AgenticOrchaConsole 接入流式，需遵循 fip 现有 SSE 协议（参考 `agent/partner_sse.py`）：

```
{type:"start", feedback_id, conversation_id}
{type:"generating", content, conversation_id}
{type:"tool_call", id, name, arguments}
{type:"end", token_total, conversation_id}
```

---

## 8. 集成验证清单（DoD）

### 8.1 AgenticOrchaConsole 侧

- [ ] `FipAgentClient.listAgents()` 成功调用并返回 List<Map>
- [ ] `FipSkillClient.listSkills()` 字段归一（fip 返回的字段名映射到 AgenticOrchaConsole camelCase DTO）
- [ ] Resilience4j 熔断：关闭 fip 后返回 `FIP_UNREACHABLE` 而非超时
- [ ] JWT claims → `UserPrincipal` → `FipEnv` 转换在 X-Tenant-Id 透传
- [ ] OpenAPI snapshot 包含 4 个 fip 集成接口（`/api/v1/integration/agents` 等）

### 8.2 AgenticOrcha 侧（待 fip_platform 改动）

- [ ] `/api/admin/reload-config` 支持 `X-Internal-Token` 头
- [ ] `/api/users`、`/api/models`、`/api/skills` 接受 `X-Internal-Token` + 返回 JSON（非 HTML）
- [ ] `agent_data/agent_checkpoints.db` schema 文档化（控制台只读访问）
- [ ] `db/agenticaorcha.db` schema 文档化（控制台可能读写）

### 8.3 端到端

- [ ] docker-compose 拉起全栈（AgenticOrchaConsole + fip + PG + Redis）
- [ ] curl `/health` 全 UP
- [ ] AgenticOrchaConsole → fip 跨服务调用链路追踪（traceId 一致）
- [ ] fip 不可达时 AgenticOrchaConsole 优雅降级（不返回 5xx 给用户，返回明确错误码 + 建议操作）

---

## 9. 演进路径（从 v1.0 到 v2.0）

### v1.0（Phase 1 落地）

- AgenticOrchaConsole 通过 REST 调用 fip
- Static Token（dev）+ 兑换 Token（prod）
- 字段归一在 AgenticOrchaConsole 侧做

### v1.1（Phase 2）

- fip_platform 引入 OpenAPI 自动生成（FastAPI 自带 `/openapi.json`）
- AgenticOrchaConsole 通过 OpenAPI 生成 TS/Java 客户端

### v2.0（未来）

- 双端共属一个鉴权平台（同 issuer JWT）
- fip_platform 数据迁移到 PG（AgenticOrchaConsole 共享实例）
- 删除 Static Token，统一 JWT
- 可能合并到 monorepo

---

## 10. 文档索引

| 主题 | 文档 |
|---|---|
| fip_platform 架构 | `docs/architecture.md` |
| 多租户 SaaS 目标态 | `docs/saas-agent-platform-design.md` |
| 前端集成 | `docs/FRONTEND_INTEGRATION.md` |
| 后端接口 | `docs/INTEGRATION.md` |
| Phase 1 方案 | `nxdata/chatbot-service/epics/AGENTICORCHA-CONSOLE-PHASE1-PLAN.md` |
| 27 页面 Jira CSV | `nxdata/chatbot-service/epics/csv/AGENTICORCHA-CONSOLE-27PAGES.csv` |
