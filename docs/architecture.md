# AgenticOrcha 技术架构

> 适用范围：`/Users/admin/Documents/Developer/AI_Dev/fip_platform/02AgenticOrcha`（原 `/Users/admin/nongxin/agenticorcha`，2026-08-24 品牌融合后；2026-08-28 迁入 fip_platform 前台）
>
> 本文是**当前实现状态**的参考图，不是目标态设计；目标态多租户 SaaS 拆分见 `saas-agent-platform-design.md`。

---

## 1. 一句话总览

AgenticOrcha 是一个**单租户多用户**的 LLM Agent 编排平台，对外暴露 React 前端 + 4 个 uvicorn 微服务（统一网关、Agent 网关、DirectLLM 流式通道、Mock 沙箱），主链路是 **SingleAgent（deepagents 库）**，Dify 兼容作为可选副链路。

---

## 2. 全局架构图

```
                      ┌──────────────────────────────────────────┐
                      │  Browser (React SPA, Vite :3000)         │
                      │   · zustand stores  · react-router v6    │
                      │   · SSE via fetch + AbortController      │
                      └───────────────┬──────────────────────────┘
                                      │  JSON / SSE
                                      ▼
        ┌──────────────────────────────────────────────────────┐
        │  Unified Gateway (FastAPI :9998)                     │
        │  · /api/v1/{chat,skills,agents,sessions,...}         │
        │  · UNIFIED_FORCE_ROUTE=single_agent → 强制走主链路    │
        │  · dev 数据层 SQLite (db/agenticaorcha.db)            │
        └────┬────────────────────────────────────────┬────────┘
             │ HTTP                                   │ HTTP
             ▼                                        ▼
┌────────────────────────────┐         ┌──────────────────────────────┐
│ Agent Gateway (:8081)      │         │ DirectLLM Router (:7998)     │
│  · /api/partner/chat       │         │  · POST /fast_direct_llm     │
│  · deepagents + SkillsMW   │         │  · 流式 SSE → LLM            │
│  · SQLite checkpointer     │         │  · fallback 路由             │
│    (agent/data/...db)      │         └──────────────────────────────┘
│  · skills/ 目录发现         │
│  · 真沙箱：proot+execd     │  ◀──────┐
│  · dev 沙箱：local mock    │         │ 子进程
└─────────────┬──────────────┘         │
              │  POST /command         │
┌─────────────▼────────────┐   ┌───────┴────────────────────────┐
│ Mock execd (:44772)     │   │ 真实 execd 容器 (docker)        │
│  · agent/local_execd.py │   │  · golang /bin/execd + proot    │
│  · dev 模式本地 subproc │   │  · /users/{uid}/files,/tmp 隔离  │
└─────────────────────────┘   │  · SKILL.md 路由白名单          │
                              └────────────────────────────────┘

  旁路：
  ┌────────────────────────────┐
  │ Dify bridge (dify/)        │  · /api/v1/dify/{chat,conversations/*}  挂到 :9998
  │  · DifyClient → Dify 上游 │  · AsyncSqliteSaver (dify_checkpoints.db) 落 Dify 会话
  │  · is_reachable() 探测   │  · 默认 DIFY_BASE_URL=localhost:81 (dev 不可达 → 503)
  └────────────────────────────┘
```

---

## 3. 服务清单与角色

| 服务 | 端口 (dev) | 端口 (compose) | 模块 | 角色 |
|------|-----------|----------------|------|------|
| **Frontend** | `:3000` | — | `frontend/` | React 18 + Vite 5 + Tailwind + Zustand |
| **Unified Gateway** | `:9998` | `:9998` | `gateway/unified_main.py` | 路由聚合、强制路由开关、dev DB |
| **Agent Gateway** | `:8081` (宿) | `:8080` (容器内) | `agent/agent_gateway.py` | SingleAgent（deepagents）、技能执行、checkpointer |
| **DirectLLM** | `:7998` | `:7998` | `workflow/direct_llm/main.py` | 流式 LLM 路由器（fallback） |
| **Mock execd** | `:44772` | — | `agent/local_execd.py` | dev no-sandbox，本地 subprocess 执行命令 |
| **真实 execd** | — | `:44772` | opensandbox/execd (golang) | 容器化沙箱 + proot |
| **Redis** | — | `:6379` | redis:7-alpine | 会话/锁（compose 链路） |
| **PostgreSQL** | — | compose 可选 | docker/postgres | 路由持久化、checkpointer（生产） |

> dev 模式下 `bash start.sh dev` 一次拉起 4 个 uvicorn：`execd :44772` → `unified :9998` → `agent :8081` → `direct_llm :7998`。**没有 Docker 依赖**。

---

## 4. 前端 (Vite + React)

### 4.1 技术栈
| 库 | 版本 | 用途 |
|----|------|------|
| react / react-dom | 18.2 | UI |
| react-router-dom | 6.20 | 路由 |
| zustand | 4.4 | 客户端状态（user / chat / toast） |
| tailwindcss | 3.x | 原子化样式 |
| tailwind-merge | 2.1 | class 合并 |
| vite | 5.x | dev server（HMR） |

### 4.2 目录结构
```
frontend/src/
├── App.jsx              # 路由表（见下）
├── main.jsx             # 入口 + localStorage 迁移 shim
├── pages/               # 10 个页面
│   ├── LoginPage.jsx
│   ├── ChatPage.jsx
│   ├── ConversationPage.jsx
│   ├── AgentsPage.jsx   # 智能体
│   ├── SkillsPage.jsx   # 技能
│   ├── ResourcesPage.jsx
│   ├── SessionsPage.jsx
│   ├── ArtifactsPage.jsx
│   ├── TasksPage.jsx
│   └── NotificationsPage.jsx
├── components/
│   ├── Logo.jsx + Logomark.jsx
│   ├── chat/            # 聊天相关（input、message、sse panel）
│   ├── layout/          # Sidebar / Topbar / Layout
│   └── common/          # Card / Button / ServiceStatus / Toast
├── services/
│   ├── api.js           # SSE 核心 (streamSSE) + API_BASE
│   ├── auth.js          # 登录 + 用户Storage（agenticorcha_auth_token）
│   ├── apiService.js    # 统一接口封装（chats/skills/agents/...）
│   ├── backend.js       # 历史命名兼容
│   └── mock.js          # 无后端时的纯前端 demo 数据
├── stores/              # zustand
│   ├── userStore.js     # 当前用户 + auth_token
│   ├── chatStore.js     # 会话列表 + 草稿
│   └── toastStore.js    # 全局通知
├── hooks/
│   ├── useData.js
│   └── useServiceStatus.js  # 心跳 4 个服务
└── utils/
    ├── cn.js            # tailwind-merge 包装
    └── migrateLocalStorage.js  # aosi-* → agenticorcha_* 一次性迁移
```

### 4.3 路由表
| Path | Component | 说明 |
|------|-----------|------|
| `/login` | `LoginPage` | 公开 |
| `/` | `ChatPage` | 新建对话（默认页） |
| `/chat/:convId` | `ConversationPage` | 已有会话 |
| `/agents` | `AgentsPage` | 智能体列表 |
| `/skills` | `SkillsPage` | 技能列表 |
| `/resources` | `ResourcesPage` | 资源 |
| `/sessions` | `SessionsPage` | 历史对话列表 |
| `/artifacts` | `ArtifactsPage` | 产出物 |
| `/tasks` | `TasksPage` | 任务 |
| `/notifications` | `NotificationsPage` | 通知 |
| `*` | `<Navigate to="/" />` | 404 → 首页 |

`/` 及所有子路由都被 `<RequireAuth>` 包住，未登录跳 `/login`。

### 4.4 客户端状态
- **持久化**：`localStorage` key 统一前缀 `agenticorcha_*`（`auth_token`/`auth_user`/`chat`/`user`）。启动时 `migrateLocalStorage.js` 一次性把老的 `aosi-*` 搬过来。
- **运行时**：zustand store，组件订阅 + `subscribeWithSelector` middleware（chat 实时消息）。
- **服务心跳**：`useServiceStatus.js` 周期 ping `/health` × 4，决定顶部 ServiceStatus 灯色。

### 4.5 API_BASE
```js
// frontend/src/services/api.js
const API_BASE = {
  UNIFIED:  'http://localhost:9998',
  AGENT:    'http://localhost:8081',
  DIRECTLLM:'http://localhost:7998',
}
```
直连 3 个后端，**没有 Nginx/BFF 聚合层**（dev 简单，生产应反代）。

---

## 5. 后端服务详解

### 5.1 Unified Gateway — `gateway/unified_main.py`（端口 9998）

**职责**：前端唯一 HTTPS-类入口；聚合路由、强制路由开关、dev 数据层（SQLite）、Dify 桥接。

**路由**：
| 方法 | 路径 | 说明 |
|------|------|------|
| GET | `/health` | 心跳 |
| GET | `/docs` `/redoc` `/openapi.json` | Swagger UI / ReDoc / OpenAPI 3 schema（鉴权 bypass） |
| POST | `/api/v1/chat` | SSE 主链路（强制路由后转 Agent 或 DirectLLM） |
| POST | `/api/v1/skills` | 技能列表（dev DB 优先，SkillDescriptionService fallback） |
| GET | `/api/v1/skills` | 技能列表（分页，Console FipSkillClient 用） |
| GET | `/api/v1/skills/{skill_id}` | 技能详情 |
| GET | `/api/v1/agents` | 智能体列表（分页） |
| GET | `/api/v1/agents/{agent_id}` | 智能体详情 |
| GET | `/api/v1/datasets` / `/{ds_id}` | 数据集列表/详情（filter Resource type="ds"） |
| GET | `/api/v1/knowledge` / `/{kb_id}` | 知识库列表/详情（filter Resource type="kb"） |
| GET | `/api/v1/triggers` / `/{trigger_id}` | 触发器列表/详情（用 Notification 表） |
| GET | `/api/v1/resources` | 全部资源（kb + ds，分页） |
| GET | `/api/v1/sessions` / `/{id}` / `/{id}/messages` | 会话列表/详情/消息（消息代理到 agent checkpoint） |
| GET | `/api/v1/artifacts` / `/{id}` `/tasks` / `/{id}` `/notifications` | 其他元数据（全部支持分页） |
| POST | `/api/v1/dify/chat` | Dify 旁路（is_reachable 探测后透传；Dify 未部署时 503） |
| GET | `/api/v1/dify/conversations/recent` 等 | Dify 会话（来自 `dify_conversation_router`） |

**Console 兼容 alias**（`include_in_schema=False`，隐藏）：
- `/api/agents` `/api/agents/{id}` — Console FipAgentClient 期望路径
- `/api/sessions` `/api/sessions/detail?sessionId=...` — Console FipSessionClient 期望路径

**鉴权中间件**（`_AuthMiddleware`，2026-08-30 接入）：
- 跳过路径：`/health` `/docs` `/redoc` `/openapi.json` `/docs/oauth2-redirect`
- 优先级：**JWT 优先**（`Authorization: Bearer <jwt>`，HS256 用 `OAUTH2_HS_SECRET`/`OAUTH2_JWT_SECRET`、RS256 用 `OAUTH2_JWKS_URI`/`FIP_JWT_JWKS`）→ **dev fallback**（`X-Internal-Token: <AGENTICORCHA_FIP_API_TOKEN>`，常量时间比较）→ **匿名放行**（`AUTH_REQUIRED=false` 默认）或 **401 拒绝**（`AUTH_REQUIRED=true`）
- 验证成功写到 `request.state.principal = {"auth_mode": "jwt"|"internal_token"|"anonymous", "subject": "...", "tenant_id": "...", "roles": [...], "platform_roles": [...], "product_scopes": [...] }`
- 当前依赖 `PyJWT`（HS256/RS256/RS512 + JWKS 缓存），未安装时降级到 internal_token / anonymous

**分页规约**（2026-08-30 统一 + 8-30 P0 修正）：
- 所有 list 端点接 `page`（默认 1，ge=1）和 `page_size`（默认 50，1..200）
- **默认返回裸 JSON 数组** `[{...}, {...}]`（对齐 AgenticOrcha 前端 `data?.filter()` 用法和 Console `rest.getForObject(url, List.class)`）
- opt-in 分页：加 `?paginated=true` 返回 `{"items": [...], "total": int, "page": int, "page_size": int}` 包装
- helper：`_normalize_pagination(page, page_size)` + `_paginated_payload(items, total, page, page_size)` + `_maybe_paginate(items, total, page, page_size, paginated)`

**字段对齐**（Console wiremock 期望）：
- Skill：`{id, name, type, category, ...}` — `type` 字段由 `category` 列映射（同时保留 `category` 字段，前端不感知）
- Session detail：`{id, title, agent, messages[], thread_id}` — 补 `agent` 字段（默认 `"SingleAgent"`）
- Session detail 错误：404 + `{detail: "session <id> not found"}`（让 Console `@CircuitBreaker` 走 fallback）

**双套字段规约（2026-08-30）**：每个 serializer 同时返回**前端期望字段**（id/title/desc/...）+ **Console 期望字段**（agent_id/description/owner_type/AGENT_IDENTITY_NAME/paused/disabled/updated_at，skill_id/display_name/version/author/binding_count，dataset_id/format/version/size_bytes/status，knowledge_id/description/dataset_ids/index_config/retrieval，trigger_id/schedule/agent_id/enabled）。Jackson 反序列化时多余字段被忽略，前端/Console 都不感知占位常量（owner_type=2 / version_type=2 / AGENT_IDENTITY_NAME="AgenticOrcha" / format="jsonl" / status="ready" 等），等真管理后台接入后替换为真实字段。

**强制路由**：`UNIFIED_FORCE_ROUTE=single_agent`（默认） → 所有 `/api/v1/chat` 走 Agent 网关；设为 `direct_llm` 则全走 DirectLLM。

**dev 数据层**：
- `db/database.py` + `db/models.py`：SQLite via SQLAlchemy（`agenticaorcha.db` 之类，自动建表 + seed）。
- `db/seed.py` 提供示例 agent × 8、skill × 8。

**启动流程（lifespan）**：
```
logger.info("Unified gateway starting")
  → await PgDbUtil.ensure_pool()       # 路由持久化（PG，未配则降级）
  → _init_dev_db() + seed（如空）
  → _init_dify_state_in_lifespan(app)  # aiosqlite connect → AsyncSqliteSaver
                                         → build_dify_session_graph → bind gateway
  → await gateway.startup()
yield
  → await gateway.shutdown()
  → await dify_sqlite_conn.close()      # aiosqlite 收尾
  → await PgDbUtil.close()
```

**日志**：`logger.yaml` 走 `logging.config.dictConfig`，`gateway.unified_main` 必须在 `_APP_LOGGERS` 里（否则第二次 dictConfig 会禁用）。

---

### 5.2 Agent Gateway — `agent/agent_gateway.py`（端口 8081）

**职责**：**主链路 SingleAgent**。承载 deepagents 库 + skill 系统 + checkpointer。

**核心模块**：
| 文件 | 职责 |
|------|------|
| `agent_factory.py` | 装配 create_deep_agent：model + tools + middleware + checkpointer |
| `agent_stream.py` | 把 LangGraph `astream_events` 翻译成 partner SSE |
| `agent_identity.py` | `AGENT_IDENTITY_NAME`（默认 AgenticOrcha）；role_settings 覆盖 |
| `session_checkpointer.py` | SQLite (默认) / Postgres / InMemory 三选一 |
| `session_history.py` | 会话列表 = checkpoints 元数据 + state 摘要 |
| `partner_request.py` | 解析 partner 协议（`at_general_skill_info`、`general_skills_info`、`user_chats`） |
| `partner_sse.py` | SSE 帧协议：`{type: start\|generating\|end, feedback_id, conversation_id, content, ...}` |
| `partner_sandbox.py` | 把沙箱注入 Skill 的 `req.json`（envs + 可见技能） |
| `system_prompt_middleware.py` + `tool_description_middleware.py` + `tool_time_footer_middleware.py` + `filtered_skills_middleware.py` + `history_system_prompt.py` | LangChain middleware 栈 |
| `output_guard.py` | 出参 PII/敏感词正则 |
| `skill_catalog.py` / `skill_selection.py` / `skill_paths.py` / `skill_access.py` | 技能发现 → 注入 → 可见性 |
| `scoped_skill_filesystem.py` + `filesystem_limits.py` + `guarded_filesystem.py` | 沙箱内文件系统限制 |
| `local_model.py` + `model_config.py` | LLM 客户端（`LOCAL_MODEL_*` env 走 DeepSeek） |
| `local_command_sandbox.py` | dev 本地 subprocess 执行（无 proot） |
| `partner_sandbox.py` | 真沙箱执行（POST execd `/command）` |
| `agent_data/agent_checkpoints.db` | SQLite checkpointer（dev 默认） |

**checkpointer**（由 `AGENT_CHECKPOINT_BACKEND` 切）：
- `sqlite`（dev 默认）→ `agent/data/agent_checkpoints.db`
- `postgres` → `AGENT_CHECKPOINT_POSTGRES_URL`（compose 链路）
- `memory` → 进程内（仅测试）

thread_id 格式：`{user_id}:{session_id}`，所以同一用户不同会话天然隔离。

**partner 协议字段**（来自前端 partner-chat）：
```
{
  "feedback_id": "...",
  "conversation_id": "...",
  "env": {"userId":..., "groupId":..., "enterpriseId":..., "pigFarmId":...},
  "user_chats": [{"role":"user|assistant|system","content":"..."}],
  "at_general_skill_info": {"name":"demo-echo"},
  "general_skills_info": [{"name":"...", "name_cn":"...", "owner_type":1, "owner_id":"...", "version_type":2}],
  "at_user_skill_info": ...
}
```
> ⚠️ wire-stable 字段（前端硬编码）：`version_type=2`、`owner_type=1/2` 不允许改。

---

### 5.3 DirectLLM — `workflow/direct_llm/main.py`（端口 7998）

**职责**：**纯流式 LLM 路由器**。无 workflow 编排、无 skill。把 SSE 直透给上游 OpenAI 兼容 API。

**路由**：
| 方法 | 路径 | 说明 |
|------|------|------|
| GET | `/health` | 心跳 |
| POST | `/fast_direct_llm` | 流式应答 |

**用途**：
1. Unified 的 fallback 路由（`UNIFIED_FORCE_ROUTE=direct_llm`）。
2. 用户想要"不查 skill 直接问" → 直连此端点。
3. 内部测试用。

**内部模块**：LLM 客户端、NLP、nl2dsl、entity、store 等，主要给未来扩展占位，目前主链路是简单 OpenAI ChatCompletion 调用。

---

### 5.4 Mock execd — `agent/local_execd.py`（端口 44772，dev only）

**职责**：在 dev 模式下**替代真实沙箱**。`SANDBOX_MODE=local` 启用。

**协议**：HTTP `/command`，body `{command, timeout, ...}` → 用本地 `subprocess.run` 跑（无隔离！**仅 dev**）。

**真实链路**：docker compose 启动 `execd` + `execd-skills-deploy` 两个 golang 服务，挂载 skills 卷，调用 `/command` 走 proot 隔离 + 用户家目录隔离。

---

## 6. 主链路请求流（一次对话）

```
[Browser] ChatPage
   │  POST /api/v1/chat (Unified)
   │  body = partner 协议 (user_chats + skills_info + env)
   ▼
[Unified :9998] gateway.unified_main
   │  → choose_route() 看 UNIFIED_FORCE_ROUTE
   │  → "single_agent" → 转发到 SINGLE_AGENT_URL
   ▼
[Agent :8081] agent.agent_gateway /api/partner/chat
   │  1. partner_request 解析 → EnvDict + AtSkill + UserChats
   │  2. session_checkpointer.get_or_create(thread_id={user_id}:{session_id})
   │  3. agent_factory.build() → deepagents.create_deep_agent(
   │       model=local_model.LLM,
   │       tools=[...skill_tools...],
   │       middleware=[system_prompt, history, tool_desc, filtered_skills, time_footer, output_guard],
   │       checkpointer=SqliteSaver(...)
   │     )
   │  4. astream_events(stream_mode="messages") 跑
   │  5. 每个 token / tool call → agent_stream → partner_sse → yield
   ▼  SSE frames: {type:"start"} {type:"generating", content} {type:"end", token_total}
[Unified :9998] 透传（必要时加 CORS / debug log）
   ▼
[Browser] streamSSE.onMessage → 追加到 chatStore 当前会话
```

**写入**：
- checkpointer：每次 tool call 前 `put_writes` → SQLite (`agent_checkpoints.db`)
- unified dev DB（`_Message` 表）：partner 链路**不直接写**；前端用 `/api/v1/sessions/{id}/messages` 时由 unified 代理到 agent 的 `/api/sessions/detail`，从 checkpoint events 翻译

**历史回放**：浏览器打开 `/sessions` → unified 拉 `/api/v1/sessions` → 点击进 `/chat/:convId` → unified `/api/v1/sessions/{id}/messages` → 代理 agent `/api/sessions/detail?user_id&session_id` → checkpoint events → `{id,role,content,content_type,created_at}`。

---

## 7. 状态 / 持久化

| 数据 | 介质 | 路径 | 写入者 |
|------|------|------|--------|
| 会话 checkpoint | SQLite | `agent/data/agent_checkpoints.db` | Agent Gateway（partner chat /api/chat 每次写） |
| 会话 checkpoint (prod) | Postgres | `AGENT_CHECKPOINT_POSTGRES_URL` | Agent Gateway |
| 路由持久化 | Postgres | `PG_URL`/`PG_USER`/`PG_DB` | Unified Gateway（`PgDbUtil`） |
| dev 业务数据 (agent/skill/...) | SQLite | `db/agenticaorcha.db` | Unified lifespan seed + API |
| Dify 会话 | SQLite | `agent/data/dify_checkpoints.db` | Unified lifespan AsyncSqliteSaver |
| 前端会话列表 / 草稿 | localStorage | `agenticorcha_chat`/`agenticorcha_user` | zustand persist |
| 前端 auth token | localStorage | `agenticorcha_auth_token`/`agenticorcha_auth_user` | `auth.js` |
| 链路追踪 / 实时路由 | Redis | `redis://redis:6379/0`（compose only） | gateway_proxy |

**PG 配置缺失时降级**：`shared/pg_db_util.py:initialize()` 打 WARN；`ensure_pool()` 是 no-op；checkpoint 仍走 SQLite。

---

## 8. 环境变量

### 8.1 start.sh 内联（dev）
```bash
export PYTHONPATH=".:gateway:shared:entity:config:utils:nlp:digital_human:llm_tools:workflow/direct_llm:workflow/langgraph:dify:db"
export SINGLE_AGENT_URL="http://localhost:8081"
export DIRECTLLM_URL="http://localhost:7998"
export UNIFIED_FORCE_ROUTE="single_agent"        # single_agent | direct_llm
export GATEWAY_PORT=8081
export SANDBOX_MODE=local                          # local=mock execd
export SANDBOX_BASE_URL="http://localhost:44772"
export LOCAL_MODEL_BASE_URL="https://api.deepseek.com/v1"
export LOCAL_MODEL_NAME="deepseek-chat"
export LOCAL_MODEL_API_KEY="${LOCAL_MODEL_API_KEY:-}"  # ⚠️ 必须在用户终端 export
```

### 8.2 .env.dev（已剥离密钥）
- `azure.*`、`db.*`、`ragflow.api_key=` (空)、`zsk_knowledge.api_key=` (空)、`doris.db.password=` (空)、`nl2sql.password=` (空)、`huoshan.seedream_key=` (空)、`azure.web.rtc.key=` (空)
- `UNIFIED_FORCE_ROUTE`、`SINGLE_AGENT_URL`、`DIRECTLLM_URL`、`USE_MOCK_SKILLS=true`

### 8.3 .env.local（**gitignored**，本地真实密钥）
- azure.key、db.password、ragflow.api_key、zsk_knowledge.api_key、doris.db.password、nl2sql.password、huoshan.seedream_key、azure.web.rtc.key

> Unified 启动顺序：`load_dotenv('.env.dev', override=True)` → `load_dotenv('.env.local', override=True)`（后者覆盖前者）。

### 8.4 docker/.env.example（compose）
- `AGENT_IDENTITY_NAME=AgenticOrcha`
- `AGENTICORCHA_API_TOKEN`、`AGENTICORCHA_INTERNAL_ADMIN_TOKEN`
- `AGENTICORCHA_GATEWAY_MAX_WAIT_SECONDS=300`、`AGENTICORCHA_AGENT_DRAIN_TIMEOUT_SECONDS=120`、`AGENTICORCHA_AGENT_HEALTH_TIMEOUT_SECONDS=120`
- `AGENTICORCHA_WEB_PASSWORD`、`AGENTICORCHA_DEBUG_REQUEST_LOG=1`
- `SKILL_CREATE_CALLBACK_URL`、`X_OPEN_RETRIEVE_API_KEY`
- `AGENT_CHECKPOINT_BACKEND=sqlite`（默认）/ `postgres` / `memory`
- `AGENT_CHECKPOINT_PATH=data/agent_checkpoints.db`

---

## 9. 沙箱与执行模型

| 模式 | 触发 | 沙箱 |
|------|------|------|
| dev | `SANDBOX_MODE=local` | `agent/local_execd.py` subprocess 跑（无隔离，仅 dev） |
| dev (compose) | 同 + `SANDBOX_BASE_URL=...execd:44772` | golang execd 容器（弱隔离） |
| compose (生产) | `SANDBOX_SCOPED_SKILL_FILESYSTEM=1` | golang execd + proot + `/users/{uid}/` 隔离 |

**dev 模式下关键差异**：
- 没有用户家目录隔离；
- skills 从宿主机 `./agent/skills/` 直接读；
- proot 白名单 = 宿主机全部 binary（仅 dev）。

**compose 沙箱隔离**（参考 `scaled-sandbox-design.md`）：
- `/users/{uid}/files` → `/workspace`（用户文件）
- `/users/{uid}/tmp` → `/tmp`（临时）
- `execute_managed.py` 包装器（prod 必走）；dev 可关 (`SANDBOX_EXECUTE_MANAGED=0`)
- `req.json` 运行时只读注入（`request-context-readonly.md`）

---

## 10. 旁路：Dify 桥接（`dify/`）

**独立模块**，不是主链路。允许把 Dify workflow/agent 当作后端。

```
[Browser] (前端目前不主动调用，留作企业接入)
   │  POST /api/v1/dify/chat
   ▼
[Unified :9998] dify.dify_gateway.DifyGateway.chat()
   │  1. await self.is_reachable()       # 2s probe, 缓存 60s
   │     不可达 → 503 + 中文 detail
   │  2. 解析 conversation_id / feedback_id / dify_config
   │  3. load_dify_conversation_id(session_graph, conversation_id)  # 从 SQLite 找历史 mapping
   │  4. DifyClient.stream_chat() POST DIFY_BASE_URL/chat-messages
   │  5. 把 Dify SSE 转 partner SSE 格式
   │  6. save_dify_mapping/save_dify_session → AsyncSqliteSaver
   ▼
[Dify 上游] 默认 http://localhost:81/v1（**dev 通常不可达**）
```

**会话存储**：`agent/data/dify_checkpoints.db`（SQLite via `AsyncSqliteSaver`），lifespan 内 `aiosqlite.connect(...)` 拿长效连接。

**路由挂载**：
- `/api/v1/dify/chat` — gateway/unified_main.py 内联
- `/api/v1/dify/conversations/recent` `/sessions/by-agenticorcha/{id}` `/conversations/{id}/messages` `/conversations/{id}/seed` — 来自 `dify/api/dify_conversation.py:dify_conversation_router`（需 import 成功；当前若 import 失败路由自动跳过）

---

## 11. LangGraph 副链路（孤儿代码）

`workflow/langgraph/` 目录存在（`langgraph_state.py` + `base_graph.py` + `planner.py` + `nodes/`），是 9 节点的死管道，**从未接入主链路**。

- class `LangGraphState` 保留；
- 概念上"MultiAgent 编排"= 此目录的占位文案；
- **不要在这上面写新功能**，目标态拆分见 `saas-agent-platform-design.md`。

---

## 12. 关键设计取舍

| 取舍 | 决策 | 原因 |
|------|------|------|
| SingleAgent 主链 vs 多 agent 编排 | **SingleAgent（deepagents）+ DirectLLM fallback** | 多 agent 协作是设计目标，尚未实现；`workflow/langgraph/` 是孤儿代码 |
| 进程内路由 vs 网关代理 | dev 直连 3 个后端 | 单租户，简化 dev；生产应走 `gateway_proxy` (:8080) |
| SQLite vs Postgres checkpoint | **dev SQLite，prod Postgres** | dev 无外部依赖；compose 链路切 PG |
| 真沙箱 vs mock execd | **dev mock，prod golang+proot** | dev 无 Docker；prod 用户隔离 |
| localStorage key 前缀 | **统一 `agenticorcha_*`** | 品牌融合后一致；老 `aosi-*` 一次性 shim |
| frontend 直连 backend | dev 暴露 3 个端口 | 不引 BFF 层；生产建议 nginx/网关聚合 |
| Dify 集成方式 | **同进程 lifespan 挂载** | 复用 unified 鉴权/CORS/日志 |
| 流式协议 | **SSE（fetch + AbortController）** | 不引 WebSocket，简化网关（nginx 流式友好） |

---

## 13. 启动 / 重启 / 调试

### Dev
```bash
cd /Users/admin/Documents/Developer/AI_Dev/fip_platform/02AgenticOrcha
export LOCAL_MODEL_API_KEY=sk-...   # 用户终端自己 export
bash start.sh dev                    # 拉起 4 个 uvicorn（无 Docker）
```

> uvicorn 无 `--reload`：改后端代码必须 `kill <PID>` 重启。frontend `npm run dev` 自动 HMR。

### Compose（接近生产）
```bash
cd /Users/admin/Documents/Developer/AI_Dev/fip_platform/02AgenticOrcha/docker
cp .env.example .env  # 改密码 + AGENTICORCHA_API_TOKEN
docker compose up -d
# 5 个服务起：execd / execd-skills-deploy / agent / direct_llm / unified_gateway / gateway_proxy / redis
# 端口映射：9998 → host; 8080 → host (gateway_proxy)
```

### 端到端 smoke test
```bash
curl http://localhost:9998/health
curl http://localhost:8081/healthz
curl http://localhost:7998/health
curl -N -X POST http://localhost:9998/api/v1/chat \
  -H 'Content-Type: application/json' \
  -d '{"conversation_id":"conv-arch","feedback_id":"fb-arch",
       "env":{"userId":"123","groupId":"456","enterpriseId":"789","pigFarmId":"0"},
       "user_chats":[{"role":"user","content":"用 demo-echo 回显 hello"}],
       "at_general_skill_info":{"name":"demo-echo"},
       "general_skills_info":[{"name":"demo-echo","name_cn":"回显","owner_type":1,"owner_id":"0","version_type":2}]}'
# 预期: start → generating "hello" → end

curl http://localhost:9998/api/v1/sessions | jq '.[0].agent'   # "SingleAgent"

# Dify 探测（默认不可达 → 503 + 缓存 60s）
curl -X POST http://localhost:9998/api/v1/dify/chat \
  -H 'Content-Type: application/json' \
  -d '{"query":"hello","user":"u","inputs":{},"response_mode":"streaming"}'
# 预期: HTTP 503 + "Dify 服务不可达（DIFY_BASE_URL=http://localhost:81/v1）..."

# Console 集成 smoke（确认所有 Fip* 端点都通）
curl http://localhost:9998/api/v1/agents?page=1\&page_size=3 | jq '.items | length'
curl http://localhost:9998/api/v1/datasets?page=1\&page_size=3 | jq '.items | length'
curl http://localhost:9998/api/v1/knowledge?page=1\&page_size=3 | jq '.items | length'
curl http://localhost:9998/api/v1/triggers | jq '.items | length'
curl http://localhost:9998/api/v1/skills | jq '.items | length'
curl http://localhost:9998/openapi.json | jq '.paths | keys | length'    # 应 = 26
```

---

## 14. 与 AgenticOrchaConsole 对接（2026-08-30 接入）

**目标**：让 AgenticOrchaConsole（Spring Boot 3.5.9 + JDK 21 + JWT）的 `agenticorcha-console-web` 模块直接复用 AgenticOrcha 的 unified gateway :9998 作为数据源（无需再起 agent 网关 :8081）。

**策略**：补齐缺失 GET 端点 + 统一分页 + JWT 鉴权 + OpenAPI 元数据 + 隐藏路径 alias（兼容 Console 既有 `FipAgentClient` 等硬编码路径）。

**Console 期望的 FIP 客户端与对应 endpoint**：

| Console 客户端类 | 请求路径 | AgenticOrcha 端点 |
|------------------|----------|-------------------|
| `FipAgentClient`（默认 RestTemplate→:8081） | `GET /api/agents` | `/api/agents`（hidden alias）+ `/api/v1/agents` |
| `FipAgentClient` | `GET /api/agents/{id}` | `/api/agents/{id}` + `/api/v1/agents/{id}` |
| `FipSessionClient` | `GET /api/sessions` | `/api/sessions`（hidden alias）+ `/api/v1/sessions` |
| `FipSessionClient` | `GET /api/sessions/detail?sessionId=` | `/api/sessions/detail` + `/api/v1/sessions/{id}` |
| `FipSkillClient` | `GET /api/v1/skills` | `/api/v1/skills`（分页） |
| `FipSkillClient` | `GET /api/v1/skills/{id}` | `/api/v1/skills/{id}` |
| `FipDatasetClient` | `GET /api/v1/datasets` | `/api/v1/datasets`（filter Resource type="ds"） |
| `FipKnowledgeClient` | `GET /api/v1/knowledge` | `/api/v1/knowledge`（filter Resource type="kb"） |
| `FipTriggerClient` | `GET /api/v1/triggers` | `/api/v1/triggers`（用 Notification 表，read=0 表示待触发） |
| `FipConfig` | n/a（注入 `fip.base-url`） | 配 `http://localhost:9998` |

**Console 侧要做的对应改动**（已沟通，等对方 Claude Code 完成）：
1. `application.yml` `fip.base-url` → `http://localhost:9998`（如不想引 :8081）
2. `SecurityConfig` 把 `fip.base-url` 域名加进 `permitAll`（已方 CORS 已开 `*`）
3. `FipAgentClient.fipAgentRestTemplate` → 可选改指 `:9998`（也可保留 :8081 + 隐藏 alias）
4. JWT issuer / claims 与 AgenticOrcha 端的 `OAUTH2_HS_SECRET` / `OAUTH2_JWKS_URI` 对齐（暂用 HS256 + 共享密钥）
5. 分页参数名约定统一为 `page` / `page_size`（已方使用中），如 Console 期望 `pageNum`/`pageSize` 需互相约定

**互操作矩阵**（已验证 dev）：
- ✅ `GET /api/v1/agents` / `{id}` / `/api/agents`（hidden）/ `/api/agents/{id}`（hidden） — 200 + 数据
- ✅ `GET /api/v1/datasets` / `{ds_id}` / `/api/v1/knowledge` / `{kb_id}` — 200 + 过滤后的资源
- ✅ `GET /api/v1/triggers` / `{trigger_id}` — 200 + notification 列表
- ✅ `GET /api/v1/skills`（GET）+ POST 都接 / `/{skill_id}` — 200 + 数据
- ✅ `GET /api/v1/sessions` / `/{id}` / `/{id}/messages` — 200 + checkpoint 代理
- ✅ `GET /openapi.json` `/docs` — 200，22KB schema + Swagger UI
- ✅ JWT HS256（OAUTH2_HS_SECRET=test-console-secret）→ 200 / bogus → 200(匿名) / bogus + AUTH_REQUIRED=true → 401
- ✅ `X-Internal-Token: <AGENTICORCHA_FIP_API_TOKEN>` → 200（dev fallback）
- ⚠️ Dify 路径：dify/api/dify_conversation.py 历史曾用 `from dify_session_graph import …`（缺前缀），首次启动 import 会卡 125s + 静默抛 `No module named 'dify_session_graph'`。**修复**：已改为 `from dify.dify_session_graph import …` — 启动从 125s → 2s，Dify conversation router 正常挂载

---

## 15. 文档索引

| 主题 | 文档 |
|------|------|
| 多租户 SaaS 目标态 | `docs/saas-agent-platform-design.md` |
| 阶段路线 Phase 0–4 | `docs/project-roadmap.md` |
| 当前 shared 沙箱 + deepagents 编排 | `docs/agent-exec-orchestrator-design.md` |
| K8s per-user 沙箱设计 | `docs/scaled-sandbox-design.md` |
| Skill listing / 执行 / proot | `docs/skill-governance.md` |
| 运行时 req.json 只读 | `docs/request-context-readonly.md` |
| execd 包装器 execute_managed | `docs/execute-managed-execd.md` |
| 网关 graceful shutdown | `docs/graceful-shutdown-gateway.md` |
| 启动 / 部署历史 | `HANDOVER.md` / `INTEGRATION.md` / `REVIEW.md` / `FRONTEND_INTEGRATION.md` |
