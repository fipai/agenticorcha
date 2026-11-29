# AgenticOrchaConsole ↔ AgenticOrcha(fip)集成技术文档

> 最后更新: 2026-08-31 · 适用代码版本: AgenticOrcha(unified_main.py, 1739 行) + AgenticOrchaConsole(JDK 21 / Spring Boot 3.5.9)

---

## 一、定位与边界

| 产品 | 目录 | 技术栈 | 角色 |
|------|------|--------|------|
| **AgenticOrcha**(下文简称 **fip**) | `02AgenticOrcha/` | Python 3.11 / FastAPI / SQLAlchemy / LangGraph | **执行前台**(orcha.fipai.cn)— 浏览器 React SPA 直连,SingleAgent + DirectLLM 跑对话/任务 |
| **AgenticOrchaConsole**(下文简称 **Console**) | `02AgentOrchaConsole/` | Java 21 / Spring Boot 3.5.9 / Thymeleaf / Flyway | **配置后台**(console.fipai.cn)— 配置 agent/skill/模型、查 runtime logs、平台运维 |

**核心约束(已落地)**:
1. Console **只**通过 fip 的 **Unified Gateway :9998** 与 fip 通信,**永远不直连** :8081(Agent Gateway)。
2. 写接口走 fip 的 ORM(SQLAlchemy),Console 不持有 agent/skill 业务表,只持有自己的鉴权/审计/用户绑定表。
3. 用户登录走 `account.fipai.cn` 颁发 JWT(RS256),Console 作为 resource-server 验签,不重做账号体系。
4. runtime 日志留在 fip(`agent_checkpoints.db`),Console 通过 `/api/v1/sessions/{id}/messages` 只读代理。

---

## 二、网络拓扑

### 2.1 Dev(本机直跑,`02AgenticOrcha/start.sh`)

```
┌────────────────────┐   ┌─────────────────────────────────────────────┐
│ React SPA          │   │ Console Spring Boot (JDK 21, 本地进程)     │
│ (orcha.fipai.cn)   │   │  http://localhost:8088                      │
└─────────┬──────────┘   └─────────┬─────────────────┬───────────────┘
          │                        │                 │
          │ GET 读接口(Bearer JWT)  │ X-Internal-Token │ Bearer JWT
          │                        │ (写接口 + admin) │ (用户请求)
          ▼                        ▼                 ▼
┌──────────────────────────────────────────────────────────────────────┐
│ fip Unified Gateway :9998 (FastAPI, gateway/unified_main.py)         │
│   - _AuthMiddleware  (生产 AUTH_REQUIRED=true)                       │
│   - _require_internal dependency (写/admin 永远要 X-Internal-Token)  │
└─────┬──────────────────────────────────────────┬─────────────────────┘
      │ ORM (SQLAlchemy session_scope)            │ httpx 反向代理
      ▼                                           ▼
┌──────────────────────┐               ┌──────────────────────────────┐
│ fip Dev SQLite       │               │ fip Agent Gateway :8081      │
│ 02AgenticOrcha/db/   │               │ (agent/agent_gateway.py)     │
│   agenticaorcha.db   │               │  LangGraph checkpointer     │
│  (10 表,ORM)         │               │   + SingleAgent / DirectLLM  │
└──────────────────────┘               └─────┬────────────────────────┘
                                             │
                                             ▼
                                    ┌────────────────────┐
                                    │ fip runtime SQLite │
                                    │ agent/data/        │
                                    │  agent_checkpoints │
                                    │  .db               │
                                    │  (LangGraph state) │
                                    └────────────────────┘

其它并行服务:
  :44772  Local mock execd (no-sandbox)
  :7998   DirectLLM (SimpleChatGraph fallback)
```

### 2.2 Prod(docker-compose 覆盖)

```
                    ┌───────────────────────────────┐
   浏览器 admin ───►│  console:8088 (Console)        │
                    │  镜像: registry.fipai.cn/      │
                    │         agenticorcha-console:  │
                    │         <12-char-git-sha>      │
                    └──────────┬─────────────────────┘
                               │ AGENTICORCHA_FIP_API_TOKEN
                               │ (共享 dev token 或 openssl rand)
                               ▼
┌──────────────────────────────────────────────────────────┐
│ docker compose -f docker-compose.yml                     │
│              -f 02AgentOrchaConsole/docker-compose.prod.yml│
│                                                          │
│  unified_gateway  :9998  (fip, 在 orcha-net 内网)        │
│  agent            :8081  (fip, 在 orcha-net 内网)        │
│  local_execd      :44772 (dev only, prod 可去)           │
│  direct_llm       :7998                                 │
│  postgres         :5432  (Console 业务表,prod)          │
│  redis            :6379                                 │
└──────────────────────────────────────────────────────────┘
```

prod 关键差异:
- Console 容器不再 `build:`,而是 `image: ${AGENTICORCHA_CONSOLE_IMAGE}` + `pull_policy: always`,由 CI(`.github/workflows/prod-image.yml`)提前 build+push 到 `registry.fipai.cn`。
- `SPRING_PROFILES_ACTIVE=prod`,`AGENTICORCHA_FIP_API_TOKEN` 必填(`application-prod.yml` 用 `${VAR:?msg}` fail-fast)。
- Console 业务表迁到 Postgres(`SPRING_DATASOURCE_URL=...` override);fip 端仍持 SQLite(本期范围,留 PG 迁移给后续 Phase)。

---

## 三、对接接口清单(以 fip Unified Gateway :9998 为锚点)

文件:`02AgenticOrcha/gateway/unified_main.py`。所有接口分三类:① 读接口(GET,生产强制 Bearer JWT；仅 health/metrics/OpenAPI 绕过)、② 写接口(POST/PUT/DELETE,强制 `X-Internal-Token`)、③ admin 代理(强制 token,转发 :8081)。

### 3.1 读接口(GET)— 开发环境可通过 `AUTH_REQUIRED=false` 兼容匿名，生产必须 `AUTH_REQUIRED=true`

| 路径 | 用途 | Console 客户端 | 返回 schema |
|------|------|----------------|-------------|
| `/health` | 健康检查(bypass auth) | liveness probe | `{status, service, timestamp}` |
| `/api/v1/skills` | 技能列表 | `FipSkillClient.listSkills` | `_serialize_skill` 双套字段 |
| `/api/v1/skills/{id}` | 单个技能 | `FipSkillClient.getSkill` | 同上 |
| `/api/v1/agents` | agent 列表 | `FipAgentClient.listAgents` | `_serialize_agent` 双套字段 |
| `/api/v1/agents/{id}` | 单个 agent | `FipAgentClient.getAgent` | 同上 |
| `/api/agents` *(legacy alias,OpenAPI 不暴露)* | 同 `/api/v1/agents` | `FipAgentRawClient`(旧代码) | 同上 |
| `/api/agents/{id}` *(legacy alias)* | 同 `/api/v1/agents/{id}` | `FipAgentRawClient` | 同上 |
| `/api/v1/resources?type=kb\|ds\|metric` | 资源列表(统一) | 内部用 | `_serialize_resource` 双套字段 |
| `/api/v1/datasets` | 数据集列表(Console wiremock 路径) | `FipDatasetClient.listDatasets` | 同 ds 类型资源 |
| `/api/v1/datasets/{id}` | 单个数据集 | `FipDatasetClient.getDataset` | 同上 |
| `/api/v1/knowledge` | 知识库列表 | `FipKnowledgeClient.listKnowledge` | 同 kb 类型资源 |
| `/api/v1/knowledge/{id}` | 单个知识库 | `FipKnowledgeClient.getKnowledge` | 同上 |
| `/api/v1/triggers` | 触发器列表(暂以 notification 表存) | `FipTriggerClient.listTriggers` | `_serialize_trigger` 双套字段 |
| `/api/v1/triggers/{id}` | 单个触发器 | `FipTriggerClient.getTrigger` | 同上 |
| `/api/v1/sessions` | 会话列表 | `FipSessionClient.listSessions` | `_serialize_session` |
| `/api/sessions` *(legacy alias)* | 同 `/api/v1/sessions` | `FipSessionClient` | 同上 |
| `/api/v1/sessions/{conv_id}` | 会话详情(经 :8081 代理) | `FipSessionClient.getSession` | `{id, title, agent, messages[], thread_id}` |
| `/api/sessions/detail?sessionId=...` *(legacy alias)* | query 版本的会话详情 | `FipSessionClient.getSessionDetail` | 同上 |
| `/api/v1/sessions/{conv_id}/messages` | 会话消息列表 | `FipSessionClient.getMessages` | `[{id, role, content, content_type, created_at}]` |
| `/api/v1/artifacts` | 产出物列表 | (未接 Console) | `_serialize_artifact` |
| `/api/v1/artifacts/{id}` | 单个产出物 | (未接 Console) | 同上 |
| `/api/v1/tasks` | 任务列表 | (未接 Console) | `_serialize_task` |
| `/api/v1/tasks/{id}` | 单个任务 | (未接 Console) | 同上 |
| `/api/v1/notifications` | 通知列表 | (未接 Console) | `_serialize_notification` |

**通用规约**:
- 列表默认返回 **裸 JSON 数组**(`List[...]`),与 `rest.getForObject(url, List.class)` 期望一致;需要分页信息时 `?paginated=true` opt-in,返回 `{items, total, page, page_size}` 包装。
- 时间字段:列表用 `_fmt_dt` 输出 `"YYYY-MM-DD HH:MM"`(前端展示);详情用 `_fmt_iso` 输出 ISO-8601 UTC(Console 端 `Instant.parse` 解析)。
- DB 空时回落:`GET /api/v1/skills` 若 0 行,fallback 到 `SkillDescriptionService.query_user_skill_descriptions()`。

### 3.2 写接口(POST/PUT/DELETE)— 全部 `dependencies=[Depends(_require_internal)]`

| 路径 | 方法 | Body | Console 客户端 | ORM 模型 | 响应 |
|------|------|------|----------------|----------|------|
| `/api/v1/agents` | POST | `{name*, description?, icon?, bg?, color?, category?, status?, sort_order?}` | `FipAgentWriteClient.createAgent` | `_Agent` | 200 + 完整 agent(`_serialize_agent`) |
| `/api/v1/agents/{id}` | PUT | partial,字段同 POST | `FipAgentWriteClient.updateAgent` | `_Agent` | 200 + 完整 agent |
| `/api/v1/agents/{id}` | DELETE | — | `FipAgentWriteClient.deleteAgent` | `_Agent` | 204 |
| `/api/v1/skills` | POST | `{name*, name_cn?, description?, icon?, bg?, color?, category?, status?, usage_count?}` | `FipSkillWriteClient.createSkill` | `_Skill` | 200 + 完整 skill |
| `/api/v1/skills/{id}` | PUT | partial | `FipSkillWriteClient.updateSkill` | `_Skill` | 200 |
| `/api/v1/skills/{id}` | DELETE | — | `FipSkillWriteClient.deleteSkill` | `_Skill` | 204 |
| `/api/v1/models` | GET | — | `FipModelWriteClient.listModels` | `_LlmConfig` | 200 + `[{id, model_id, display_name, base_url, model_name, api_key, is_default, created_at}]` |
| `/api/v1/models` | POST | `{model_id*, display_name?, base_url?, model_name?, api_key?, is_default?}` | `FipModelWriteClient.createModel` | `_LlmConfig` | 200 + 完整 model(默认唯一,创建/置默认时清旧) |
| `/api/v1/models/{model_id}` | PUT | partial | `FipModelWriteClient.updateModel` | `_LlmConfig` | 200 |
| `/api/v1/models/{model_id}` | DELETE | — | `FipModelWriteClient.deleteModel` | `_LlmConfig` | 204 |
| `/api/v1/datasets` | POST | `{title* (或 name), meta?}` | `FipDatasetWriteClient.createDataset` | `_Resource`(type=`ds`) | 200 + 完整 dataset |
| `/api/v1/datasets/{id}` | PUT | partial | `FipDatasetWriteClient.updateDataset` | `_Resource` | 200 |
| `/api/v1/datasets/{id}` | DELETE | — | `FipDatasetWriteClient.deleteDataset` | `_Resource` | 204 |
| `/api/v1/knowledge` | POST | `{title*, meta?}` | `FipKnowledgeWriteClient.createKnowledge` | `_Resource`(type=`kb`) | 200 + 完整 knowledge(`index_config` 从 meta 的 `[index]{json}` 行解析,缺省默认 `{type:dense, chunk_size:512, overlap:50}`) |
| `/api/v1/knowledge/{id}` | PUT | partial | `FipKnowledgeWriteClient.updateKnowledge` | `_Resource` | 200 |
| `/api/v1/knowledge/{id}` | DELETE | — | `FipKnowledgeWriteClient.deleteKnowledge` | `_Resource` | 204 |
| `/api/v1/knowledge/{id}/index-config` | PUT | `{type, chunk_size, overlap, embedding_model}` | `FipKnowledgeWriteClient.updateIndexConfig` | 改写 `meta` 字段(追加 `[index]{json}` 行) | 200 |
| `/api/v1/triggers` | POST | `{title*, description?, icon?, color?, time_label?, read?}` | `FipTriggerWriteClient.createTrigger` | `_Notification` | 200 + 完整 trigger |
| `/api/v1/triggers/{id}` | PUT | partial | `FipTriggerWriteClient.updateTrigger` | `_Notification` | 200 |
| `/api/v1/triggers/{id}` | DELETE | — | `FipTriggerWriteClient.deleteTrigger` | `_Notification` | 204 |

**约定**:
- `name` 必填,trim 后非空;否则 400。
- `_serialize_*` 双套字段返回,所以 PUT 后 GET 不需要。
- `_require_internal` 与 `AUTH_REQUIRED` **正交**:`X-Internal-Token` 永远要,`AUTH_REQUIRED` 只控读接口的 JWT 路径。
- `_Skill.name` 唯一;重复 409。`_LlmConfig.model_id` 唯一;重复 409。

### 3.3 Admin 代理(转 :8081)— 强制 token

| 路径 | 方法 | 下游 | Console 客户端 | 用途 |
|------|------|------|----------------|------|
| `/api/admin/reload-config` | POST | `POST {SINGLE_AGENT_URL}/api/admin/reload-config` | `FipAdminClient.reloadConfig` | 触发 Agent Gateway 重读配置(改 agent/skill 后用) |
| `/api/admin/drain/start` | POST | `POST .../api/admin/drain/start` | `FipAdminClient.drainStart` | 拒接新 chat 请求(平滑停服前) |
| `/api/admin/drain/stop` | POST | `POST .../api/admin/drain/stop` | `FipAdminClient.drainStop` | 取消 drain |
| `/api/admin/drain/status` | GET | `GET .../api/admin/drain/status` | `FipAdminClient.drainStatus` | 当前 drain 状态 |

下游 URL 由 env `AGENTICORCHA_AGENT_BASE_URL` 控制(默认 fallback 到 `SINGLE_AGENT_URL=http://localhost:8081`)。下游请求头加 `Authorization: Bearer ${AGENTICORCHA_INTERNAL_ADMIN_TOKEN}`(env 缺则空串,下游会拒绝)。

### 3.4 Chat 与 Dify(不在本期 Console 集成范围)

| 路径 | 方法 | 用途 | 备注 |
|------|------|------|------|
| `/api/v1/chat` | POST | 主对话入口(SingleAgent + DirectLLM fallback) | 由 `UNIFIED_FORCE_ROUTE=single_agent` 强制路由;Console 不直接调,用户走前端 SPA |
| `/api/v1/dify/chat` | POST | Dify 工作流对话 | 灰度路由,本期 Console 不集成 |

---

## 四、对接方式(Console 侧)

文件:`02AgentOrchaConsole/agenticorcha-console-web/src/main/java/com/fip/agenticorcha/console/integration/fip/`。

### 4.1 三个 RestTemplate Bean(`FipConfig.java`)

```java
@Bean(name = "fipAgentRestTemplate")    // → :8081  (legacy,本期 Console 不直连)
@Bean(name = "fipUnifiedRestTemplate")  // → :9998  (本期主路径,所有 Fip*Client 走这个)
@Bean(name = "fipDirectLlmRestTemplate")// → :7998  (DirectLLM fallback)
```

公共拦截器:
- **`TraceIdInterceptor`**:每次调用从 `X-Trace-Id`/`traceparent` 读,生成/透传 traceId,写 MDC 便于日志串联。
- **`InternalTokenInterceptor`**:从 `FipInternalTokenProvider` 读 token,自动加 `X-Internal-Token: <token>` 到每个请求。`@PostConstruct` 启动时若 token 空 → WARN 日志(不是 fail-fast,允许 mock 模式启动)。

base URL 配置在 `application.yml`:
```yaml
agenticorcha.fip:
  agent-base-url:     ${FIP_AGENT_BASE_URL:http://localhost:8081}
  unified-base-url:   ${FIP_UNIFIED_BASE_URL:http://localhost:9998}
  directllm-base-url: ${FIP_DIRECTLLM_BASE_URL:http://localhost:7998}
  connect-timeout-ms: 3000
  read-timeout-ms:    5000
```

### 4.2 Resilience4j 三层防护

```yaml
resilience4j:
  circuitbreaker:
    instances:
      fip-agent:     { slidingWindowSize: 10, failureRateThreshold: 50, ignoreExceptions: [HttpClientErrorException, HttpStatusCodeException] }
      fip-unified:   { slidingWindowSize: 10, failureRateThreshold: 50, ignoreExceptions: [HttpClientErrorException, HttpStatusCodeException] }
      fip-directllm: { slidingWindowSize: 10, failureRateThreshold: 50, ignoreExceptions: [HttpClientErrorException, HttpStatusCodeException] }
  retry:            # 配在每个 Fip*Client 的 @Retry(name = "fip-unified") 上,fallbackMethod 接住
```

**关键点(踩过的坑)**:breaker `ignoreExceptions` **只**忽略统计,**不**跳过 `@CircuitBreaker` 的 fallback 调用。所以必须配 `FipFallbacks.translate()`:

```java
@CircuitBreaker(name = "fip-unified", fallbackMethod = "createAgentFallback")
@Retry(name = "fip-unified")
public Map<String, Object> createAgent(Map<String, Object> body) { ... }

private Map<String, Object> createAgentFallback(Map<String, Object> body, Throwable t) {
    throw FipFallbacks.translate("createAgent", t);
}
```

`FipFallbacks.translate(op, t)` 策略(`FipFallbacks.java:39-52`):
- **4xx**(`HttpClientErrorException`)→ rethrow 原样,让 `ApiV1ControllerAdvice` 翻译为 `RESOURCE_NOT_FOUND` / `RESOURCE_CONFLICT` / `VALIDATION_ERROR`。**不计 breaker 失败**。
- **5xx**(`HttpStatusCodeException`)→ 包成 `BizException(FIP_UNREACHABLE)`。**计 breaker 失败**(下游病了正是 breaker 要响应的)。
- **IO/其他** → 同上,`FIP_UNREACHABLE`。

### 4.3 Console 端到 fip 的字段归一

`FipAgentClient` / `FipSkillClient` 等读侧客户端拿到 fip 的双套字段后,在 `*Service.toXxxDto(...)` 里转成 Console 内部 `AgentDto` / `SkillDto`(单一字段集,Java 驼峰)。这样 Controller / View 一律走 Console 自家 DTO,**不再处理 fip 双套字段**。

---

## 五、鉴权(三层正交)

### 5.1 浏览器 ↔ Console(`Bearer JWT`)

- 用户从 `account.fipai.cn` 登录拿 JWT(RS256),浏览器访问 Console 时 header 带 `Authorization: Bearer <jwt>`。
- Console 用 `application.yml:agenticorcha.auth.jwt` 配置的 JWKS 验签（推荐用 `FIP_JWT_JWKS=https://account.fipai.cn/.well-known/jwks.json`；兼容 `AGENTICORCHA_JWT_JWKS`）。
- 校验项:`required-issuer`、`required-audience=fip-api`、`required-product-scope=agenticorcha`、`required-token-type=access`、`clock-skew-seconds=60`。
- dev 模式 `AGENTICORCHA_AUTH_MOCK_ENABLED=true` 时跳过 JWT,默认用户 `dev_admin`。
  ⚠️ 2026-11-11:`mode=MOCK` 与 `mock.enabled=true` **两条必须同时成立**,少一条服务直接拒绝启动
  (`AuthModeGuard`,端口从不打开)。dev profile 里 `mock.enabled` 默认 false ——
  「落进 dev profile」本身不构成「MOCK 是有意的」,必须显式 opt-in。

### 5.2 Console ↔ fip(`X-Internal-Token`)

- Console 启动读 `agenticorcha.fip.api-token`(`application.yml` 已配 `${AGENTICORCHA_FIP_API_TOKEN:?msg}` 在 prod profile 下强制)。
- dev:`dev-internal-123`(与 `02AgenticOrcha/start.sh` export 的值一致)。
- prod:`openssl rand -hex 32` 生成,fip 端 env `AGENTICORCHA_FIP_API_TOKEN` 与 Console 端必须**相同**。
  prod profile 下 `ProdAuthGuard` 会在启动时拒绝:空值 / 仓库里公开过的弱口令
  (`dev-internal-123` 等) / 短于 32 字符的 token —— 进过仓库的值不再是秘密。
  gateway 侧同口径:`AUTH_REQUIRED=true` 时 `_assert_internal_token_strength()` 拒绝弱口令启动。
- `InternalTokenInterceptor` 自动注入到每个出站请求。
- fip 端 `_require_internal`(`unified_main.py:367-381`)用 `secrets.compare_digest` 常数时间比较。

### 5.3 浏览器 ↔ fip(`AUTH_REQUIRED` env,读接口)

- dev 默认 `false`(前端 SPA 匿名读);
- prod **必须** `true`。
- 401 body shape(`unified_main.py:332-342`):
  ```json
  {"error": "unauthorized",
   "detail": "Provide `Authorization: Bearer <jwt>` (validated via OAUTH2_JWKS_URI) or `X-Internal-Token: <AGENTICORCHA_FIP_API_TOKEN>` for dev."}
  ```
- bypass 列表(`_AUTH_BYPASS_PATHS`):`/health`、`/docs`、`/redoc`、`/openapi.json`、`/docs/oauth2-redirect`。

**正交性表(2026-08-31 实测)**:

| 场景 | AUTH_REQUIRED=false | AUTH_REQUIRED=true |
|------|--------------------|--------------------|
| 浏览器 GET 读接口(无 token) | 200 | 401 |
| 浏览器 GET 读接口(带 Internal-Token) | 200 | 200 |
| 浏览器 GET `/health` | 200 | 200(bypass) |
| Console POST 写接口(无 token) | 401(`_require_internal` 强制) | 401 |
| Console POST 写接口(带 token) | 200 | 200(无关) |
| Console POST `/api/admin/reload-config`(带 token) | 200 | 200 |

---

## 六、数据结构(双套字段 + 占位)

### 6.1 fip ORM(`02AgenticOrcha/db/models.py`,10 表)

| 表 | 模型 | 关键字段 | 用途 |
|----|------|----------|------|
| `users` | `User` | `id, username(unique), display_name, email, role, avatar, avatar_color, created_at` | 简化用户表(dev 用,生产走 account.fipai.cn) |
| `agents` | `Agent` | `id, name(idx), description, icon, bg, color, status(active/paused/inactive), category, sort_order, created_at` | agent 配置 |
| `skills` | `Skill` | `id, name(unique,idx), name_cn, description, icon, bg, color, usage_count, category, status, created_at` | 技能配置 |
| `resources` | `Resource` | `id, title, meta, type(idx)∈{kb,ds,metric}, created_at` | 知识库/数据集/指标的**统一**存储,`type` 区分 |
| `sessions` | `Session` | `id(str PK), title, agent_name, status, user_id(FK), last_message_at, created_at` | 会话(简化,实时数据走 agent_checkpoints) |
| `messages` | `Message` | `id, session_id(FK idx), role, content, content_type, tool_calls(JSON), ex_id, created_at` | 消息(dev fallback;真消息走 checkpoint) |
| `tasks` | `Task` | `id, type(auto/manual), name, description, status, schedule, created_at` | 定时/手动任务 |
| `notifications` | `Notification` | `id, title, description, time_label, read(idx), icon, color, created_at` | 通知,**临时**兼触发器存储(`read=0` = 待触发) |
| `artifacts` | `Artifact` | `id, title, type, time_label, icon, color, session_id(FK), created_at` | 对话产出物 |
| `llm_configs` | `LlmConfig` | `id, model_id(unique,idx), display_name, base_url, model_name, api_key, is_default, created_at` | LLM 模型配置 |

### 6.2 双套字段(`_serialize_*` 在 `unified_main.py:530-660`)

`/api/v1/*` 响应同时返回 **前端 SPA 字段** + **Console wiremock 字段**,命名差异主要是驼峰/下划线 + 别名映射。原因:Console 是 2026 年后接入的,字段集与原 fip SPA 不一致。

| 资源 | 前端字段 | Console wiremock 字段 | 占位/映射 |
|------|----------|----------------------|-----------|
| `_Skill` | `id, name, name_cn, description, type(=category), category, icon, bg, color, usage(=usage_count), status` | `skill_id(=str(id)), display_name(=name_cn), version="", author="system", binding_count(=usage_count), created_at(ISO), updated_at(=created_at)` | `version`/`author` 等留真管理后台接入后再填;`agent_id=""` 因无 binding 表 |
| `_Agent` | `id, name, desc(=description), icon, bg, color, status, category` | `agent_id(=str(id)), description, owner_type=2(PLATFORM 占位), owner_id="0", version_type=2, AGENT_IDENTITY_NAME="AgenticOrcha", paused=(status=="paused"), disabled=(status in inactive/disabled), updated_at(=created_at)` | `owner_*`/`version_*`/`identity` 全部占位 |
| `_Resource`(ds) | `id, title, meta, type, name(=title), created_at, updated_at` | `dataset_id(=str(id)), format="jsonl", version="", size_bytes=0, status="ready"` | 全占位,真实数据集元数据接入后填 |
| `_Resource`(kb) | 同上 | `knowledge_id, description="", dataset_ids=[], index_config{type,chunk_size,overlap,embedding_model}(从 meta `[index]{json}` 行解析), retrieval{strategy,top_k,min_score} 默认` | `dataset_ids` 等关联表接入后填 |
| `_Notification`(暂作 trigger) | `id, title, body(=description), type(=icon), read, time` | `trigger_id, name(=title), schedule="", agent_id="", enabled=(not read), created_at, updated_at` | `schedule`/`agent_id` 占位;真 trigger 表接入前用 notification 表凑数 |
| `_Session` | `id, title, time, agent, status` | (同) | — |
| `_Message` | `id, role, content, content_type, created_at` | (同) | — |
| `_LlmConfig` | — | `id, model_id, display_name, base_url, model_name, api_key, is_default, created_at` | Console wiremock 直读 |

### 6.3 Console 端自有表(本期不存业务数据)

Console 只存:**用户绑定、审计、Apollo 配置、Job 调度**,**不存** agent/skill/模型。Flyway 迁移目录 `core/src/main/resources/db/migration/`(仅 schema,业务表 0 张对接)。Prod 迁 Postgres(`SPRING_DATASOURCE_*` override,H2 仍 dev 默认)。

---

## 七、运行时存储

| 存储 | 路径 | 引擎 | 内容 |
|------|------|------|------|
| fip 业务库 | `02AgenticOrcha/db/agenticaorcha.db` | SQLite(SQLAlchemy ORM,10 表) | agent/skill/dataset/knowledge/trigger/user/session/message/task/artifact/llm_config |
| fip runtime checkpointer | `02AgenticOrcha/agent/data/agent_checkpoints.db` | SQLite(`langgraph.checkpoint.sqlite.aio.AsyncSqliteSaver`) | LangGraph 会话 state + 消息 event 流 |
| fip Dify checkpointer | `02AgenticOrcha/agent/data/dify_checkpoints.db` | SQLite(同上) | Dify workflow state(灰度路由时用) |
| fip 工作区 | `02AgenticOrcha/agent/data/workspace/` | 文件系统 | 单 agent 执行的中间产物(文件读写) |
| Console dev DB | H2 in-memory(`jdbc:h2:mem:...`)+ Flyway | H2 | Console 自家表(用户绑定/审计/调度) |
| Console prod DB | Postgres(`SPRING_DATASOURCE_URL`) | Postgres 14+ | 同上 |
| Console Redis | `localhost:6379`(prod 在 compose) | Redis | 缓存/schedule ZSet-Stream/限流 |

**Checkpoint → 消息列表的翻译**(Console 拿 runtime 日志的链路,`unified_main.py:1158-1203`):
1. Console `GET /api/v1/sessions/{conv_id}/messages` → fip Unified
2. Unified 调 `httpx` → `:8081/api/sessions/detail?user_id=...&session_id=...`
3. Agent Gateway 读 `agent_checkpoints.db` 返回 `events: [{event, payload, at}, ...]`
4. Unified 过滤 `event ∈ {user, assistant}`,重写成 `[{id, role, content, content_type:"text", created_at}, ...]`
5. 失败 fallback:读 dev DB `messages` 表

---

## 八、部署差异(Dev vs Prod)

| 项 | Dev | Prod |
|----|-----|------|
| fip 启动 | `bash 02AgenticOrcha/start.sh`(4 个 uvicorn) | `docker compose -f 02AgenticOrcha/docker/docker-compose.yml up -d` |
| Console 启动 | 本地 `./gradlew bootRun`(JDK 21) | `docker compose ... -f 02AgentOrchaConsole/docker-compose.prod.yml up -d`(只覆盖 console 服务) |
| Console 镜像 | `build:` context(源码) | `image: registry.fipai.cn/agenticorcha-console:<git-sha>` + `pull_policy: always` |
| 镜像 build | — | CI:`.github/workflows/prod-image.yml`(push main 或 workflow_dispatch) → `docker/setup-buildx-action@v3` + `docker/login-action@v3` |
| 镜像构建脚本 | — | `scripts/build-prod-image.sh` + `scripts/lib-image.sh`(共享 IMAGE_REGISTRY/REPO/TAG 解析) |
| 镜像推送 | — | CI 自动或本地 `PUSH=1 ./scripts/build-prod-image.sh` |
| `AGENTICORCHA_FIP_API_TOKEN` | `dev-internal-123`(仅本地) | `openssl rand -hex 32`,**两端一致**;prod 拒绝弱口令启动 |
| `AUTH_REQUIRED` | `false`(默认) | `true`(**强制**) |
| `SPRING_PROFILES_ACTIVE` | `dev` | `prod`(触发 `${VAR:?msg}` 校验) |
| Console DB | H2 in-memory | Postgres(`SPRING_DATASOURCE_URL/USER/PASSWORD`) |
| `AGENTICORCHA_AUTH_MODE` | `MOCK`(dev 显式声明) | `JWT`(必须,关 `AGENTICORCHA_AUTH_MOCK_ENABLED=false`)<br>2026-11-11:`CAS` 枚举已删除 —— 代码从未实现它(行为等同 `JWT`),继续写会让服务启动失败 |
| `AGENTICORCHA_AUTH_MOCK_ENABLED` | `true`(必须显式 opt-in;dev profile 默认 false) | `false`(必须) |
| 健康检查 | — | `wget -qO- http://localhost:8088/actuator/health`,30s interval |

---

## 九、关键代码索引

### fip 侧(`02AgenticOrcha/`)

| 文件 | 行数 | 作用 |
|------|------|------|
| `gateway/unified_main.py` | 1739 | Unified Gateway(全部 REST + admin 代理 + chat + Dify 路由) |
| `db/database.py` | 98 | `session_scope()` `@contextmanager`(自动 commit/rollback) |
| `db/models.py` | 234 | 10 张表 ORM 定义 |
| `db/seed.py` | — | dev seed(8 agent + 8 skill + ...) |
| `agent/agent_gateway.py` | — | :8081 Agent Gateway(LangGraph + checkpointer + admin/drain/reload-config) |
| `start.sh` | — | dev 一键拉起 4 uvicorn |
| `docker/docker-compose.yml` | — | 5 服务编排(fip 端) |
| `docker/.env.example` | — | env 模板(含 `AUTH_REQUIRED=false`,prod 必翻 true) |

### Console 侧(`02AgentOrchaConsole/`)

| 文件 | 作用 |
|------|------|
| `agenticorcha-console-web/src/main/java/com/fip/agenticorcha/console/integration/fip/FipConfig.java` | 3 个 RestTemplate Bean + 3 个 CircuitBreaker |
| `.../integration/fip/InternalTokenInterceptor.java` | 注入 `X-Internal-Token` |
| `.../integration/fip/TraceIdInterceptor.java` | 注入/透传 traceId |
| `.../integration/fip/FipInternalTokenProvider.java` | 读 token + 启动 WARN |
| `.../integration/fip/FipFallbacks.java` | 4xx vs 5xx 错误翻译 |
| `.../integration/fip/Fip{Agent,Skill,Dataset,Knowledge,Trigger,Model}{Client,WriteClient}.java` | 6 资源 × 读/写 共 12 个客户端 |
| `.../integration/fip/FipAdminClient.java` | admin/drain/reload-config |
| `.../integration/fip/FipSessionClient.java` | 会话/消息(读) |
| `.../integration/fip/FipErrorNormalizer.java` + `FipErrorCode.java` | fip 错误 → Console 业务错误的归一化 |
| `core/src/main/resources/application.yml` | `agenticorcha.fip.*` + `agenticorcha.auth.*` 配置 |
| `agenticorcha-console-web/src/main/resources/application.yml` | Spring/Resilience4j/Flyway 配置 |
| `agenticorcha-console-web/src/main/resources/application-prod.yml` | prod profile,`${AGENTICORCHA_FIP_API_TOKEN:?msg}` 强校验 |
| `scripts/{lib-image,build-prod-image,push-prod-image}.sh` | 镜像 build/push 三件套 |
| `.github/workflows/prod-image.yml` | CI(镜像 build+push) |
| `docker-compose.prod.yml` | prod overlay |

---

## 十、未在本期范围 / 已知占位

| 项 | 现状 | 后续 |
|----|------|------|
| agent↔skill 真实 binding 表 | `agent_id=""` 占位(`_serialize_skill` 注释) | Phase 5: 新建关联表,`FipSkillClient` 拿真实 bindings |
| 真 trigger 表 | 临时用 `Notification` 表存 | Phase 5: 新建 `triggers` 表,`schedule`/`agent_id` 字段实化 |
| `_Agent` 的 `owner_*` / `version_*` / `identity` | 全部占位常量 | 等真管理后台接入后,改 `_serialize_agent` 读真实字段 |
| `_Resource` 的 `dataset.format/version/size_bytes` / `kb.dataset_ids` | 全占位 | 上传管线接入后填 |
| `AGENTICORCHA_STATELESS_USERS=false` 还原 `/api/users` | 关闭中(本期不动) | 用户体系迁移完成时打开 |
| fip 端 PG 迁移 | 仍 SQLite | Phase 4 后续 |
| Console 真管理后台接入 | — | 计划中,届时需收敛双套字段 |

---

## 附:回归测试速查

```bash
# 1. fip 端冒烟(读/写/admin,详见 scripts + Phase 1 plan 末尾)
curl -H "X-Internal-Token: dev-internal-123" http://localhost:9998/api/agents
curl -X POST -H "X-Internal-Token: dev-internal-123" -H "Content-Type: application/json" \
  -d '{"name":"e2e","description":"test"}' http://localhost:9998/api/v1/agents
curl -X POST -H "X-Internal-Token: dev-internal-123" http://localhost:9998/api/admin/reload-config

# 2. Console 测试
cd 02AgentOrchaConsole
./gradlew :agenticorcha-console-web:test -Pskip.docker.tests=true
# 预期: 275 tests, 0 failures, 1 skipped

# 3. AUTH_REQUIRED=true 验证
#    AUTH_REQUIRED=true 就是"生产模式":token 必须是强随机值,
#    弱口令(仓库里公开过的)会让 gateway 直接拒绝启动。
cd 02AgenticOrcha
STRONG_TOKEN=$(openssl rand -hex 32)
AUTH_REQUIRED=true AGENTICORCHA_FIP_API_TOKEN=$STRONG_TOKEN \
  uvicorn gateway.unified_main:app --host 0.0.0.0 --port 9998 &
sleep 2
curl -o /dev/null -w "%{http_code}\n" http://localhost:9998/api/agents           # 401
curl -o /dev/null -w "%{http_code}\n" -H "X-Internal-Token: $STRONG_TOKEN" \
  http://localhost:9998/api/agents                                                # 200
```
