# 多租户 SaaS 智能体平台概要设计

## 文档索引

| 文档 | 范围 |
|------|------|
| 本文档 | 多租户 SaaS 目标架构、API/Agent 技能契约、执行与安全 |
| [project-roadmap.md](./project-roadmap.md) | **阶段路线**：POC 清单、Phase 1–4 交付、私有化备选 |
| [agent-exec-orchestrator-design.md](./agent-exec-orchestrator-design.md) | 当前共享沙箱编排（deepagents + execd + proot） |
| [scaled-sandbox-design.md](./scaled-sandbox-design.md) | Phase 3：K8s per-user 沙箱、ensure/wake |
| [skill-governance.md](./skill-governance.md) | 技能 listing / 执行、proot 白名单 |
| [request-context-readonly.md](./request-context-readonly.md) | 运行时 `req.json` 只读注入（K8s 卷挂载） |

---

## 0. POC 实现现状（Phase 0）

当前仓库 `agenticorcha` 已验证的能力与目标态差异如下。**勿将下文未标注「已实现」的章节当作已上线能力。**

| 维度 | 目标态（本文档后续章节） | POC 现状 |
|------|-------------------------|----------|
| Agent | `ModelRouter` + 自定义 `UserSkillMiddleware` | **deepagents** `create_deep_agent` + 内置 `SkillsMiddleware` |
| 技能仓库 | 统一 **Ceph** 技能盘挂载（全平台一份） | POC：宿主机 `./skills/` volume 模拟 Ceph |
| 技能元数据 | Redis `skill:{user_id}:*` 的 **meta**（§2.3） | POC：扫描本地目录代替 Redis |
| 技能发现/注入 | `owned_skills` + Redis 元数据拼 system prompt，**不启沙箱**（§2.6） | `SkillsMiddleware` 扫目录；**待** Redis 元数据 |
| 技能注入 | 已拥有全量 + 推荐 2–5 + 用户指定（§4.2） | 当前 POC 为仓库内**全量** listing；`owned_skills` 过滤 **待实现** |
| 沙箱 | golang `/sandbox/execute` + stdin JSON | **execd** `POST /command`（`LocalCommandSandbox`），NDJSON 流式 stdout/stderr |
| 执行可见性 | `execute` 显式 `visible_skills` + proot（§2.1.2、§4.2.4） | `agent_request_scope` → ContextVar → `execute`（已实现） |
| 用户文件隔离 | `/users/{uid}/files`→`/workspace`，`/users/{uid}/tmp`→`/tmp`（§2.1.1） | `build_proot_user_bind_args`（已实现；宿主机目录需部署创建） |
| Orchestrator 用户态 | 进程内无用户注册表；鉴权网关传 `user_id`+技能 | `AGENTICORCHA_STATELESS_USERS=1`；演示仍可用 `users.json` |
| Agent 缓存 | 按**模型套餐**复用编译图，不按用户 | 按 `model_id` 缓存（`AgentPool`） |
| 模型/租户 | JWT + `ModelRouter` + PostgreSQL Checkpointer | 多模型 `models.json`；checkpoint SQLite/PG；无 JWT |
| 输出安全 | 平台统一策略 | **output_guard** + **guarded_filesystem**（禁止 base64/读二进制） |
| 可观测性 | SSE 事件流 | `stream_log` / `agent_stream` / `prompt_log`（`AGENT_STREAM_DEBUG=1`） |

POC 本地拓扑（`docker-compose.yml`，用 volume 模拟 Ceph 技能盘）：

```
execd :44772
  volumes: ./skills → /app/skills（≈ Ceph /skills-repo 挂载）
  目标态 listing: Redis meta → system prompt（无需沙箱）
  执行层: /app/skills/...（Ceph 挂载进沙箱，proot 白名单）
```

---

## 1. 整体架构

```
                           ┌──────────────────────┐
                           │    API Gateway        │
                           │  (认证 / 限流 / 路由)   │
                           └──────────┬───────────┘
                                      │ tenant_id + user_id（服务端从 token 解析）
                                      │
           ┌──────────────────────────┼──────────────────────────┐
           │                          │                          │
     ┌─────▼─────┐            ┌──────▼──────┐           ┌───────▼──────┐
     │  意图识别   │            │  技能市场     │           │  文件服务     │
     │ (前置服务)  │◄──────────►│  (管理后台)   │           │  (产物上传)   │
     └─────┬─────┘            └─────────────┘           └───────┬──────┘
           │                                                    │
           │ model_override + thinking_effort                    │
           │ (写入 configurable)                                  │
           ▼                                                    │
     ┌──────────────────┐                                       │
     │  Agent 层 (单实例) │                                       │
     │                  │                                       │
     │  ModelRouter     │                                       │
     │  ┌────────────┐  │                                       │
     │  │ default     │  │                                       │
     │  │ multimodal  │  │                                       │
     │  │ heavy       │  │                                       │
     │  │ light       │  │                                       │
     │  └────────────┘  │                                       │
     └─────┬────────────┘                                       │
           │                                                    │
     ┌─────┼──────────────────────────────────────┐            │
     │     │            Redis                     │            │
     │  ┌──▼──────────┐  memory:{uid} 等          │            │
     │  │ skill:{uid} │  仅存 meta（拼 prompt）    │            │
     │  │  * /meta    │  不存 script/SKILL 全文   │            │
     │  └─────────────┘                            │            │
     └────────────────────────────────────────────┘            │
           │                                                    │
           │            ┌────────────────────┐                  │
           ├───────────►│  PostgreSQL（可选）  │                  │
           │            │  - 权益/购买记录 only  │                  │
           │            │  - Checkpointer       │                  │
           │            │  - LangGraph Store     │                  │
           │            └────────────────────┘                  │
           │                                                    │
     ┌─────▼──────────────────────┐              ┌──────────────▼──────┐
     │  执行层                     │              │  存储层               │
     │  visible_skills (proot)   │              │  ┌─────────────────┐  │
     │  仅 execute/read 时启沙箱  │              │  │ Ceph 技能盘       │  │
     │  ┌──────────────────────┐  │              │  │ /skills-repo/    │  │
     │  │ Sandbox Executor     │  │              │  │ → /app/skills/   │  │
     │  │ POST /command        │  │              │  └─────────────────┘  │
     │  │ proot 白名单可见目录   │  │              │  ┌─────────────────┐  │
     │  └──────────────────────┘  │              │  │ 用户文件卷（可选）  │  │
     └────────────────────────────┘              │  │ /users/{uid}/files│  │
                                                  │  ┌─────────────────┐  │
                                                  │  │ 公共运行时 /shared│  │
                                                  │  └─────────────────┘  │
                                                  └──────────────────────┘
```

---

## 2. 用户隔离策略

> **本章修订说明（相对初稿）**  
> 下列表格标明 §2 中哪些是**目标态细化/改写**、哪些仍**未设计**、POC **已实现**什么。未改动的章节（§2.3 Redis、§2.4 PostgreSQL 等）仍描述 SaaS 目标，不在此表重复。

| 标记 | 内容 |
|------|------|
| **【修改】** | Orchestrator **进程内无用户状态**：不按 `user_id` 创建 `LocalCommandSandbox`；按 `model_id` 复用 Agent；用户差异靠请求 `configurable` + 沙箱内目录。 |
| **【修改】** | `visible_skills` / `user_id` 在**每次** `execute`（及由沙箱衍生的 read/write）时显式进入 proot，**禁止**依赖共享实例上的 `set_visible_skills`（并发会互相覆盖）。 |
| **【修改】** | 用户持久态落在沙箱视图：`/workspace`（用户文件卷）+ `/tmp`（用户私有 tmp），而非 Orchestrator 内存。 |
| **【已实现 · POC】** | 请求体 `owned_skills` / `selected_skills`；`skill_access` ContextVar 过滤 `ls`/`read`/`glob`/`grep`；`execute(visible_skills=)` API；`AGENTICORCHA_STATELESS_USERS`；按 `model_id` 的 `AgentPool`。 |
| **【未设计 / 待实现】** | `SANDBOX_MODE=per_user`、Ceph 技能盘（Phase 3，与 K8s 一起）。JWT / 权益 / 购买 / 意图推荐在 **Partner 前置**，本仓库经接口接收。**不实现** Redis 技能 meta。 |

### 2.1 隔离总览

隔离分三层：**鉴权与权益（Gateway）**、**Orchestrator 进程（无用户注册表）**、**沙箱视图（proot + 磁盘目录）**。

```
                      请求进入
                         │
         ┌───────────────┴───────────────┐
         │  tenant_id + user_id          │
         │  owned_skills / selected_skills │
         │  (JWT 网关解析并校验；POC 可由可信网关直传) │
         └───────────────┬───────────────┘
                         │
    ┌────────────────────┼────────────────────┐
    │                    │                    │
┌───▼────────┐   ┌───────▼────────┐   ┌───────▼──────────────┐
│ Gateway    │   │ Orchestrator   │   │ 沙箱 / 存储           │
│ 权益/元数据 │   │ 无用户注册表     │   │ 用户态在磁盘+proot   │
│ Redis meta │   │ Agent 按 model  │   │ /users/{uid}/files   │
│ PG 权益表  │   │ checkpoint 按   │   │ /users/{uid}/tmp     │
│ (目标态)   │   │ thread_id 会话  │   │ Ceph /app/skills/    │
└────────────┘   └────────────────┘   └──────────────────────┘
      │                  │                      │
      │                  │    每次 execute 传入:  │
      │                  └──► visible_skills     │
      │                       user_id (proot)   │
      └─ 拼 prompt 用 meta，不启沙箱 ────────────┘
```

| 隔离维度 | 机制 | 安全保证 | POC |
|---------|------|---------|-----|
| API 入口 | JWT 解析 `tenant_id` + `user_id`，写入 `configurable` | 客户端不可篡改身份 | 演示：请求体 `user_id` + `AGENTICORCHA_STATELESS_USERS` |
| Orchestrator 进程 | **不**维护用户表；不按 `user_id` 缓存 Sandbox | 无「加用户要 reload」 | 已实现无状态模式；`users.json` 仅演示 UI |
| Agent 运行时 | 按**模型套餐**编译并缓存 Agent（实例数 = 模型种类） | 与用户解耦 | `AgentPool` 按 `model_id` |
| Agent 会话 | `thread_id = "{tenant}:{user}:{session}"` | 跨用户不可枚举，跨模型共享同一会话上下文 | `{user_id}:{session_id}` + SQLite |
| 技能 listing | Redis meta + `owned_skills`（目标）；POC 扫本地目录 | 拼 prompt **不启沙箱** | `FilteredSkillsMiddleware` + 请求 `configurable` |
| 技能路径（文件工具） | `selected_skills` → ContextVar 过滤 catalog 路由 | 并发按 asyncio 任务隔离 | `skill_access_scope` **已实现** |
| 技能可见性（执行） | **每次** `execute(..., visible_skills=...)` → proot | 不依赖共享实例字段 | **已实现**：`agent_request_scope` → 每次 `execute` |
| 用户 workspace | proot `-b /var/node/users/{uid}/files:/workspace`，`HOME=/workspace` | 看不到其他用户目录 | **已实现** |
| 用户 tmp | proot `-b /var/node/tmp/{uid}:/tmp`，`TMPDIR=/tmp` | `/tmp` 不全局共享 | **已实现** |
| 用户记忆 | Redis `memory:{user_id}`（可选） | 按 user_id 分区 | **未设计** |
| 技能仓库 | Ceph `/skills-repo/` → `/app/skills/` | 不按用户拷贝技能 | POC：`./skills/` |
| 沙箱部署 | §2.1.1 `shared` / `per_user` | Phase 1 单 execd + proot | 仅 shared 路径在开发 |

### 2.1.1 沙箱部署模式（可配置）

多租户执行层支持两种模式，**同一套 API / `configurable`**，由配置切换（详见 [project-roadmap.md](./project-roadmap.md) Phase 1 / Phase 3）。

| 模式 | 配置值 | 说明 | 适用 |
|------|--------|------|------|
| **共享沙箱** | `sandbox.mode=shared` | **Phase 1**：单 execd；**每次 execute** 组 proot：`user_id` 目录 + `visible_skills`；**不**按用户创建 Python Sandbox 实例 | 私有化、小规模 SaaS |
| **多沙箱** | `sandbox.mode=per_user` | **Phase 3**：按 `user_id` 路由独立 execd Pod | 强隔离、公有云规模化 |

```
shared（Phase 1 目标 — 单 LocalCommandSandbox 客户端，参数随请求）:

  所有租户 ──► 同一 SANDBOX_BASE_URL
  Orchestrator ──► 一个（每 model_id）LocalCommandSandbox 客户端，无用户字段

  每次 execute(command, visible_skills=..., user_id=...) 时 proot:
      -b /var/empty:/users              # 隐藏其他用户根（稳定路径，非 /tmp）
      -b /users/{uid}/files:/workspace
      -b /users/{uid}/tmp:/tmp          # 用户私有 tmp
      -b /var/empty:/app/skills
      # 首次 execute 前：execd mkdir -p /var/empty /users/{uid}/files /users/{uid}/tmp
      -b .../skills/{name}:/app/skills/{name}   # visible_skills 白名单
      env: HOME=/workspace, TMPDIR=/tmp

per_user（Phase 3 — 未设计实现细节）:

  租户 A ──► sandbox 实例 A（仅 A 的用户卷 + 共享技能盘）
  租户 B ──► sandbox 实例 B
```

**私有化部署**：优先 `shared` + 显式 execute 参数 + 用户目录；强隔离再切 `per_user`，**不改** Chat API / `configurable` 契约。

### 2.1.2 Orchestrator 无状态与并发（【修改】）

**设计原则**：Orchestrator 不在进程内保存「用户配置」；用户差异仅来自：

1. **请求级**：`configurable.user_id`、`owned_skills`、`selected_skills`（及 Gateway 计算的 `visible_skills`）。
2. **会话级**：LangGraph checkpoint（`thread_id`），属于对话状态，不是用户注册表。
3. **沙箱级**：宿主机 `/users/{user_id}/files`、`/users/{user_id}/tmp` 经 proot 映射为 `/workspace`、`/tmp`。

**禁止（初稿 POC 反模式）**：

```text
# 并发不安全：同一 model_id 下多用户共享一个 Sandbox 实例时
sandbox.set_visible_skills(selected)   # 后到的请求覆盖先前的
sandbox.set_stream_log(sse_log)      # execute 输出可能进错用户的 SSE
```

**目标写法**：

```text
execute(command, visible_skills=visible_skills, user_id=user_id, ...)
# 或由 Sandbox 包装层从 ContextVar（当前请求的 configurable）自动填入上述参数
# stream_log 同样走 ContextVar，不在共享实例上 set_stream_log
```

**与「按 user_id  new LocalCommandSandbox」对比**：不为每个用户建 Python 客户端；共享 HTTP 客户端 + **每次调用的 proot 参数** 即可无状态，内存更低。隔离靠 proot bind，不靠对象池分用户。

**仍共享、需注意**：

| 对象 | 共享范围 | 风险缓解 |
|------|----------|----------|
| 编译后的 Agent 图 | 每 `model_id` 一份 | `config` / ContextVar 按请求注入；高并发可评估 per-invoke 锁 |
| `LocalCommandSandbox` 客户端 | 每 `model_id` 一份 | execute 显式参数 + ContextVar |
| Checkpointer 连接 | 全局 | `thread_id` 含 `user_id` |
| 磁盘 `/users/{uid}/` | 不共享 | proot 只 bind 当前 uid |

### 2.1.3 POC 与目标态对照

| 能力 | 目标态（§2） | POC 仓库现状 |
|------|-------------|--------------|
| 用户注册表 | 无；Gateway + DB/Redis | 可选 `users.json`；`AGENTICORCHA_STATELESS_USERS=1` 关闭 |
| `visible_skills` | 每次 execute 显式传入 | `agent_request_scope` + `_resolve_visible_skills` |
| 用户 workspace/tmp proot | §2.1.1 | `build_proot_user_bind_args` |
| 文件工具技能 ACL | ContextVar | `scoped_skill_filesystem` + `skill_access_scope` 已实现 |
| Agent 缓存 | 按 model | 已实现 |
| JWT / Redis meta / Ceph | JWT 与权益在前置；Redis meta **取消**；Ceph 随 Phase 3 |

### 2.2 API 层：用户身份注入

**【职责修订】** JWT、权益、购买在 **Partner 前置**；本仓库经 `POST /api/partner/chat` 接收已鉴权的 `userId` 与技能列表，不解析用户 JWT。下文 §2.2–§2.6 中 Redis meta / 本仓库 JWT 网关为**旧目标草稿，已取消或外置**。  
**【已实现】** `agent_gateway` / Partner：请求携带 `user_id` + `owned_skills`（全量）+ `selected_skills`（指定，Partner 通常 1 个）。

```
客户端请求：
  Authorization: Bearer <JWT>
  Body: {"message": "帮我翻译...", "owned_skills": [...], "selected_skills": [...]}

Gateway 解析（目标态）：
  tenant_id = jwt.claims["tenant_id"]   ← 服务端解析，禁止客户端直传
  user_id   = jwt.claims["sub"]

注入 configurable（与 §4.2 技能字段统一，由 Gateway 写入）：
  config = {
      "configurable": {
          "thread_id": f"{tenant_id}:{user_id}:{session_id}",
          "tenant_id": tenant_id,
          "user_id": user_id,

          # 技能（见 §2.6、§4.2；元数据 Redis，制品 Ceph，不按用户拷贝技能目录）
          "owned_skills": [...],          # 本请求用户已拥有 skill_name（请求体或 Gateway 校验后填入）
          "selected_skills": [...],       # 请求体：用户 UI 指定（可为空）
          "recommended_skills": [...],    # 意图/语义服务：本轮推荐 2–5 个
          "visible_skills": [...],        # 沙箱 proot 白名单 = f(owned, 指定, 推荐)

          # 模型（见 §3）
          "model_override": "...",
          "thinking_effort": "...",
      }
  }

⚠️ 绝对禁止客户端直接传入 tenant_id、user_id；selected_skills ⊆ owned_skills；owned_skills 由 Gateway 校验（可对照 DB 权益表，但不触发技能文件拷贝）
```

### 2.2.1 Chat API 请求体（与 Agent 统一）

```json
{
  "message": "帮我画一张存栏趋势图",
  "session_id": "sess_abc",
  "owned_skills": ["generate-charts-skills", "upload"],
  "selected_skills": ["generate-charts-skills"],
  "user_model": null,
  "user_thinking": null
}
```

| 字段 | 来源 | 说明 |
|------|------|------|
| `message` | 客户端 | 用户输入 |
| `session_id` | 客户端 | 会话 ID，参与 `thread_id` |
| `owned_skills` | **请求体（必填）** 或 Gateway 根据 JWT/DB **填充到本请求** | 决定 Redis 取哪些 meta、沙箱 proot 白名单范围；**不**触发 per-user 技能目录拷贝 |
| `selected_skills` | 客户端（可选） | UI 置顶技能；须 ⊆ `owned_skills` |
| `user_model` / `user_thinking` | 客户端（可选） | 覆盖意图识别（§3.5） |

Gateway 处理顺序：

1. JWT → `tenant_id`、`user_id`
2. 解析 `owned_skills`（请求体；若为空可由 Gateway 查 DB 权益表生成，**仅写 configurable，不拷贝技能文件**）
3. 校验 `selected_skills ⊆ owned_skills`
4. 意图服务 → `recommended_skills`（2–5，候选集 = `owned_skills`）
5. 计算 `visible_skills`（沙箱 proot 白名单，见 §4.2.4）
6. 写入 `configurable`，调用 `agent.astream(..., config=config)`

### 2.3 Redis 隔离（技能名称 + 用户记忆）

```
Key 命名规范：

  技能元数据（按用户，仅 meta，用于拼 system prompt）:
    skill:{user_id}:{skill_name}
        meta  → JSON（name、description、version、runtime、timeout、path 等）
        # 不存 SKILL.md 全文、不存 script.py；制品在 Ceph

  用户记忆:    memory:{user_id}         → 用户偏好、历史摘要
  技能版本指纹: skill:etag:{user_id}    → 可选，检测 Ceph 仓库版本变更后刷新 meta
```

**拼 system prompt 时**：`SkillRoutingMiddleware` / `SkillsMiddleware` 从 Redis 批量读取 `owned_skills` 对应条目的 **meta**，组装 Available / Recommended / User-selected 段。**此阶段不连接沙箱、不 probe execd。**

**不通过 Redis 下发的内容**：`SKILL.md` 全文、脚本二进制、requirements 文件——均在 Ceph，经沙箱挂载或 `read_file` 经沙箱访问。

### 2.4 PostgreSQL 隔离（权益记录，非文件分发）

```sql
CREATE TABLE user_skills (
    id           BIGSERIAL PRIMARY KEY,
    tenant_id    VARCHAR(64) NOT NULL,
    user_id      VARCHAR(64) NOT NULL,
    skill_name   VARCHAR(64) NOT NULL,
    version      VARCHAR(16) NOT NULL,
    status       VARCHAR(16) DEFAULT 'active',
    purchased_at TIMESTAMP DEFAULT NOW(),
    UNIQUE (user_id, skill_name)
);
CREATE INDEX idx_user_skills_user ON user_skills (user_id);
```

表 `user_skills` 仅表示**权益**（是否允许使用某技能名）。Gateway 可将查询结果填入请求的 `owned_skills`，**不会**因此向用户卷复制 `SKILL.md` / `script.py`。

### 2.5 Ceph 技能盘与沙箱挂载

```
Ceph 统一技能盘（全平台一份，市场发布时写入）:
  /skills-repo/                    ← Ceph 卷（或等价对象存储挂载路径）
  ├── translate/
  │   ├── SKILL.md
  │   ├── script.py
  │   └── requirements.txt
  └── generate-charts-skills/
      └── ...

市场发布时:
  ├─ 制品写入 Ceph /skills-repo/{skill_name}/
  └─ Redis: HSET skill:{user_id}:{skill_name} meta  ← 对该用户已购条目更新元数据（非拷贝文件）

沙箱内挂载（execute / read_file 访问制品时）:
  /app/skills/   → Ceph /skills-repo/ (ro，所有用户同一挂载源)
  /shared/       → 公共 Python/Node 运行时（只读）
  /users/{user_id}/files/  → 用户文件卷（与技能盘分离）
  /users/{user_id}/tmp/    → 【修改】映射为沙箱内 /tmp（非全局 tmpfs）

虚拟路径约定:
  /skills/{name}/SKILL.md  → 模型 read_file 时由沙箱 backend 读 Ceph 挂载下的同名路径
  listing 用 Redis meta 中的 path/description，无需为拼 prompt 挂载 Ceph

执行可见性（shared 模式）:
  每次 execute：visible_skills → proot 技能白名单（§2.1.2）
  每次 execute：/users/{user_id}/files → /workspace，/users/{user_id}/tmp → /tmp（待实现，见 [project-roadmap.md](./project-roadmap.md)）

per_user 模式: 沙箱实例仅挂载该用户卷，proot 规则可简化
```

### 2.6 技能分发模型（请求驱动 + Redis 元数据 + Ceph 制品）

```
        POST /chat
  owned_skills ──► Gateway 校验 → configurable
  selected_skills?

  ┌─ 拼 system prompt（不启沙箱）────────────────────────────┐
  │  Redis: skill:{user_id}:* / meta                         │
  │  过滤 owned_skills → Available + Recommended + Selected   │
  └──────────────────────────────────────────────────────────┘

  ┌─ 模型 tool call（按需启沙箱）─────────────────────────────┐
  │  read_file(/skills/.../SKILL.md)  → Ceph via /app/skills/ │
  │  execute(...)                      → Ceph + proot 白名单   │
  │  visible_skills 控制 proot 可见子目录                      │
  └──────────────────────────────────────────────────────────┘

                    ┌─────────────────────────┐
                    │  Ceph /skills-repo/    │
                    └───────────┬─────────────┘
                                │ 挂载到沙箱 /app/skills/（非拼 prompt 阶段）

❌ 不向 /users/{user_id}/skills/ 按用户拷贝技能包
❌ Redis 不存 SKILL.md 全文 / script 内容
```

| 环节 | 控制方式 | 是否需沙箱 |
|------|----------|------------|
| system prompt 技能列表 | Redis **meta** + `owned_skills` | **否** |
| 模型优先哪些技能 | `selected_skills`、`recommended_skills` | 否 |
| 读 SKILL.md 全文 | `read_file` → 沙箱读 Ceph 挂载 | 是 |
| 执行脚本 | `execute` → Ceph + `visible_skills` proot | 是 |
| 制品版本 | 市场发布写 Ceph；meta 写 Redis | 发布流程 |

---

## 3. 模型切换机制

### 3.1 核心问题

`create_deep_agent` 在编译时将模型实例绑定到 LangGraph 图中。单实例意味着所有用户用同一个模型，这在 SaaS 多租户平台上是不可接受的——不同租户有不同套餐、不同模型需求，同一会话内还可能涉及多模态和普通模型的切换。

### 3.2 方案：按模型缓存编译实例 + ModelRouter 运行时切换

两层机制协同工作：

**第一层：Agent 实例按模型套餐缓存**

```python
_agents: dict[str, CompiledStateGraph] = {}
_lock = threading.Lock()

def get_agent(config: AgentConfig) -> CompiledStateGraph:
    """按模型套餐 key 缓存编译实例"""
    key = config.cache_key()
    if key not in _agents:
        with _lock:
            if key not in _agents:
                _agents[key] = create_deep_agent(
                    model=ModelRouter(config.models),
                    middleware=[...],
                    checkpointer=PostgresSaver(...),
                )
    return _agents[key]
```

实例数量 = 平台支持的套餐种类（3-5 个），不是用户数。10 万用户如果只有 3 种模型套餐，就只编译 3 个实例。

**第二层：ModelRouter 在同一实例内按请求切换模型**

```python
class ModelRouter(BaseChatModel):
    """
    对 LangGraph 表现为单一模型，编译不受影响。
    内部根据 configurable 中的意图识别结果动态选择实际模型。
    """

    def __init__(
        self,
        models: dict[str, BaseChatModel],
    ):
        """
        models: {
            "default":     ChatAnthropic(model_name="claude-sonnet-4-6"),
            "multimodal":  ChatGoogleGenerativeAI(model="gemini-2.5-flash"),
            "heavy":       ChatAnthropic(model_name="claude-opus-4-7"),
            "light":       init_chat_model("openai:gpt-4o-mini"),
        }
        """
        super().__init__()
        self._models = models

    def _select_model(self, messages: list[BaseMessage]) -> BaseChatModel:
        """从 configurable 读取意图识别的模型建议"""
        try:
            config = get_config()
            model_key = config["configurable"].get("model_override", "default")
        except Exception:
            model_key = "default"

        # 兜底：意图识别未覆盖但消息含图片 → 自动切多模态
        if model_key == "default":
            last = _last_human_message(messages)
            if last and _has_image(last):
                model_key = "multimodal"

        return self._models.get(model_key, self._models["default"])

    def _generate(self, messages, stop=None, **kwargs):
        model = self._select_model(messages)
        effort_params = self._get_effort_params(model)
        return model._generate(messages, stop=stop, **kwargs, **effort_params)

    async def _agenerate(self, messages, stop=None, **kwargs):
        model = self._select_model(messages)
        effort_params = self._get_effort_params(model)
        return await model._agenerate(messages, stop=stop, **kwargs, **effort_params)

    def _get_effort_params(self, model) -> dict:
        """从 configurable 读取思考深度，映射为模型厂商参数"""
        try:
            effort = get_config()["configurable"].get("thinking_effort", "medium")
        except Exception:
            return {}

        if effort == "off":
            return {}

        if _is_anthropic(model):
            budget = {"low": 1024, "medium": 4096, "high": 16000}
            return {"thinking": {"type": "enabled", "budget_tokens": budget.get(effort, 4096)}}
        if _is_openai_reasoning(model):
            return {"reasoning_effort": effort}

        return {}

    @property
    def _llm_type(self) -> str:
        return "model-router"
```

### 3.3 意图识别服务

意图识别作为前置服务，在 Agent 调用之前分析用户请求，将决策结果写入 `configurable`。它只做语义层面的分类，不涉及具体模型名：

```python
class IntentService:

    async def analyze(self, message: str, user_id: str) -> dict:
        """
        用小模型快速分类，返回语义决策：
        - model: 什么类型的模型
        - thinking: 思考深度
        """
        has_image = await self._detect_image(message)
        complexity = self._estimate_complexity(message)

        return {
            "model": "multimodal" if has_image else "default",
            "thinking": complexity,
        }

    def _estimate_complexity(self, message: str) -> str:
        """
        保守策略：只排除极简单的情况，其余一律 medium。
        不依赖模型做精确难度判断，因为模型在这方面不可靠。
        """
        if self._is_greeting(message):
            return "off"
        if self._has_attachment(message):
            return "medium"
        if len(message) > 500:
            return "medium"
        return "medium"  # 默认 medium，把调节权交给用户
```

### 3.4 请求处理链路

```python
@router.post("/chat")
async def chat(req: ChatRequest, token: Annotated[JWT, Depends(verify_token)]):
    user_id = token.claims["sub"]
    tenant_id = token.claims["tenant_id"]

    # ── 前置意图识别 ──
    intent = await intent_service.analyze(req.message, user_id)

    # ── 获取对应套餐的 Agent 实例 ──
    tenant_config = await get_tenant_config(tenant_id)
    agent = get_agent(tenant_config.model_package)

    owned = resolve_owned_skills(req, user_id)  # 请求体 owned_skills，或 Gateway 查 DB 权益后填入
    selected = validate_subset(req.selected_skills or [], owned)
    recommended = await skill_router.recommend(req.message, owned, limit=5)

    config = {
        "configurable": {
            # 会话隔离
            "thread_id": f"{tenant_id}:{user_id}:{session_id}",
            "tenant_id": tenant_id,
            "user_id": user_id,

            # ── 技能（与 §2.6、§4.2 统一；无 per-user 文件下发）──
            "owned_skills": owned,
            "selected_skills": selected,
            "recommended_skills": recommended,
            "visible_skills": merge_visible_skills(selected, recommended, owned),

            # ── 意图识别结果 ──
            "model_override": intent["model"],     # default | multimodal
            "thinking_effort": intent["thinking"],  # off | medium

            # ── 用户手动切换（优先级最高）──
            "user_model_override": req.user_model,  # 可选，用户前端传入
            "user_thinking_effort": req.user_thinking,  # 可选
        }
    }

    # 用户手动切换覆盖意图识别
    if config["configurable"]["user_model_override"]:
        config["configurable"]["model_override"] = config["configurable"]["user_model_override"]
    if config["configurable"]["user_thinking_effort"]:
        config["configurable"]["thinking_effort"] = config["configurable"]["user_thinking_effort"]

    async for event in agent.astream(
        {"messages": [("user", req.message)]},
        config=config,
    ):
        yield event
```

### 3.5 用户手动切换

前端提供两个开关，用户可随时调整：

```
┌─────────────────────────────────────────┐
│  思考模式:  [ 快速 ] [ 标准 ] [ 深度 ]    │
│  模型选择:  [ 默认 ] [ 多模态 ] [ 强推理 ]  │
└─────────────────────────────────────────┘
```

- 用户切换后，`req.user_model` / `req.user_thinking` 随下一次请求传入
- 覆盖意图识别的初始决策
- 切换在同一 thread 内生效，不影响历史消息

### 3.6 模型自我调节（后续实验特性）

当前版本不启用。待验证方向：

- Agent 在 ReAct 过程中发现需要更深思考时，调用 `set_thinking_effort` 工具自我升级
- 升级基于客观信号（文件超过 500 行、搜索结果过多、重试多次失败），而非模型主观判断
- 只允许升级不允许降级，降级由 Router 根据操作密度自动触发

**暂缓原因**：LLM 的元认知能力不可靠——模型可能在简单问题上过度反应，在复杂问题上低估难度。需要充分实验后再决定是否引入。

### 3.7 多模态检测

```python
def _has_image(message: BaseMessage) -> bool:
    if isinstance(message, HumanMessage):
        content = message.content
        if isinstance(content, list):
            return any(
                block.get("type") == "image"
                for block in content
                if isinstance(block, dict)
            )
    return False
```

### 3.8 同一轮 ReAct 内的模型一致性

当意图识别返回 `multimodal` 时，同一轮 ReAct 的首条消息包含图片。图片处理完毕后，Router 自动检测后续消息不含图片时回退到 `default`，不需要意图识别再次介入：

```python
def _select_model(self, messages: list[BaseMessage]) -> BaseChatModel:
    config = get_config()
    model_key = config["configurable"].get("model_override", "default")

    if model_key == "multimodal":
        first = messages[0] if messages else None
        last = messages[-1] if messages else None
        if not (_has_image(first) or _has_image(last)):
            model_key = "default"

    return self._models.get(model_key, self._models["default"])
```

### 3.9 模型切换决策总结

| 决策来源 | 时机 | 优先级 | 当前版本 |
|---------|------|--------|---------|
| 意图识别 | 请求进入前 | 基础值 | ✅ 启用 |
| 用户手动切换 | 请求时 | 最高，覆盖意图识别 | ✅ 启用 |
| Router 兜底（含图片） | LLM 每次调用 | 兜底 | ✅ 启用 |
| Agent 自我调节 | ReAct 循环中 | 实验特性 | ❌ 暂缓 |

---

## 4. Agent 运行时

### 4.1 全局单实例（目标态）

按模型套餐缓存编译实例（§3.2）。单实例内通过 `configurable` 区分租户/用户/会话与技能策略。

```python
# 目标态：listing 用 Redis meta（不启沙箱）；read_file/execute 用 Ceph 挂载沙箱
agent = create_deep_agent(
    model=ModelRouter({...}),
    backend=CompositeBackend(
        default=SandboxFileBackend(),           # Ceph → /app/skills/；visible_skills → proot
        routes={"/skills/": SandboxFileBackend()},  # read_file SKILL.md 走沙箱读 Ceph
    ),
    # SkillsMiddleware 替换为 RedisSkillMetadataMiddleware：wrap_model_call 只读 Redis meta
    skills=["/skills/"],
    middleware=[
        SkillRoutingMiddleware(),               # 全量列表 + 推荐 + 用户指定（§4.2）
        # deepagents 内置：TodoList, Skills, Filesystem, Summarization, ...
    ],
    checkpointer=PostgresSaver(...),
    store=PostgresStore(...),
)
```

**POC（已实现）** — `agent_factory.create_sandbox_agent()`：

```python
create_deep_agent(
    model=create_local_model(),
    backend=CompositeBackend(
        default=LocalCommandSandbox(...),       # POST /command
        routes={"/skills/": local_catalog},   # POC 本地目录模拟 Ceph；目标态 read_file 走沙箱
    ),
    skills=["/skills/"],
)
```

工具面：`read_file`、`execute`、`glob`、`grep` 等（deepagents `FilesystemMiddleware`），**无**单独 `run_skill` 工具；模型按 `SKILL.md` 指引调用 `execute`。

### 4.2 技能注入策略（全量 + 推荐 + 用户指定）

**原则**：system prompt 中展示用户 **`owned_skills` 的全量元数据**（从 **Redis `meta`** 读取，**不启动沙箱**）；在此基础上叠加「本轮推荐」与「用户指定」。`SKILL.md` 全文在模型 `read_file` 时经沙箱读 **Ceph** 挂载。三者与 Chat API、`configurable` 对齐（§2.2.1、§2.6）。

#### 4.2.1 三层信息

| 层级 | 内容 | 来源 |
|------|------|------|
| 全量列表 | name + description + path（→ `/skills/{name}/SKILL.md`） | **Redis `skill:{user_id}:*` / meta**，按 `owned_skills` 过滤 |
| 本轮推荐 | 2–5 个 skill_name，附简短理由（可选） | 意图/embedding → `recommended_skills` |
| 用户指定 | 0..N 个 skill_name，UI 置顶 | 请求体 `selected_skills` |

模型行为约定（写入 system prompt 后缀或 `SkillRoutingMiddleware`）：

1. **`owned_skills` 全量**始终出现在 Available Skills，可按需 `read_file` 对应 `SKILL.md`。
2. 若存在 **用户指定**：优先阅读并遵循这些技能的 `SKILL.md`，再考虑推荐列表。
3. 若不存在用户指定：优先尝试 **推荐 2–5** 个技能；无匹配时再在全量列表中自选。
4. 不得使用未出现在 `owned_skills` 中的技能名。

#### 4.2.2 System prompt 结构（目标态）

```
## Skills System
（deepagents SkillsMiddleware 默认段）

**Available Skills（owned_skills 全量）：**
- **translate**: ...
  -> Read `/skills/translate/SKILL.md` for full instructions
- **generate-charts-skills**: ...
  ...

**Recommended for this message（本轮推荐，2–5）：**
- generate-charts-skills — 用户请求画图
- upload — 产物需上传 CDN

**User-selected skills（用户指定，优先）：**
- generate-charts-skills
```

POC 当前仅有 **Available Skills 全量**段（`SkillsMiddleware`）；推荐段与用户指定段待 `SkillRoutingMiddleware` 实现。

#### 4.2.3 请求链路（API ↔ Agent 统一）

```
POST /chat  Body: { message, session_id, owned_skills, selected_skills? }
  │
  ├─ Gateway: JWT → user_id, tenant_id
  ├─ owned_skills ← 请求体（或 Gateway 查 DB 权益填入，不拷贝技能文件）
  ├─ 校验 selected_skills ⊆ owned_skills
  ├─ IntentSkillRouter.recommend(message, owned_skills) → recommended_skills (2–5)
  ├─ visible_skills = merge_for_execution(owned, selected, recommended)  # §4.2.4
  │
  └─ agent.astream(
        {"messages": [HumanMessage(content=message)]},
        config={"configurable": {
            "thread_id": "...",
            "user_id": ..., "tenant_id": ...,
            "owned_skills": [...],
            "selected_skills": [...],
            "recommended_skills": [...],
            "visible_skills": [...],
            "model_override": ..., "thinking_effort": ...,
        }},
     )
  │
  ├─ SkillRoutingMiddleware.wrap_model_call（目标态，无沙箱）
  │   ├─ Redis HMGET owned_skills 的 meta → SkillMetadata 全量
  │   ├─ append 推荐段、用户指定段到 system_message
  │   └─ （不在此步 mutate 共享 Sandbox 实例；见 §2.1.2）
  │
  ├─ LLM：read_file(/skills/xxx/SKILL.md) → 沙箱读 Ceph /app/skills/...
  │         execute(..., visible_skills=..., user_id=...) → proot
  │
  └─ stream_agent → SSE/日志（§4.3）
```

与 [agent-exec-orchestrator-design.md](./agent-exec-orchestrator-design.md) 的关系：当前主路径为 `read_file` + `execute`，与实现一致。规模化阶段若增加可选 `exec_skill` / run API，见 [scaled-sandbox-design.md](./scaled-sandbox-design.md)；`skill_name` 必须落在 `visible_skills` 内。

#### 4.2.4 执行层白名单 `visible_skills`

**listing（Redis）与执行（Ceph + 沙箱）分离**：拼 prompt 不启沙箱；`read_file` / `execute` 才挂载 Ceph。见 [skill-governance.md](./skill-governance.md)。

```
visible_skills =
  if selected_skills:
      selected_skills ∪ recommended_skills    # 用户指定时：保证指定必可执行，并保留推荐
  else:
      recommended_skills                      # 未指定时：仅推荐技能在 /app/skills/ 下可见
      （或策略 B：owned_skills 全量 proot 绑定 — 宽松，需评估安全）

物理路径: Ceph 已挂载到 /app/skills/；proot 先 hide 全目录再按 visible_skills 逐条 bind（见 skill-governance.md）

POC：`agent_request_scope`（`user_id`、`owned_skills`、`selected_skills`、`stream_log`）→ 每次 `execute` 自动 proot（§2.1.2）
```

**一致性要求**：`owned_skills` 出现在 system prompt 且允许 `execute` 的技能，应包含在 `visible_skills` 中（或标注仅文档、不可执行）。

### 4.3 可观测性与流式输出（POC 已实现）

面向 Gateway SSE 的事件命名（`stream_log.py` / `agent_stream.py`）：

| 事件 | 说明 |
|------|------|
| `[user]` | 用户输入 |
| `[assistant]` | 模型文本流式输出（真流式，非逐 token JSON） |
| `[tool_call:{name}]` | 工具调用 |
| `[tool_result:{name}]` | 工具结果（execute 成功时可摘要） |
| `[stdout]` / `[stderr]` | 沙箱命令流式输出 |
| `[debug:llm_input#N]` | `AGENT_STREAM_DEBUG=1`：首轮全量、后续增量 LLM 上下文 |
| `[debug:*]` | 其余调试（graph_update、model_output 等；debug 时 stderr 不打断 assistant 流） |

环境变量：`AGENT_STREAM_DEBUG=1`、`SANDBOX_BASE_URL`、`SANDBOX_ENVS`（JSON）、`SANDBOX_ENABLE_PROOT`、`SANDBOX_VISIBLE_SKILLS`。

---

## 5. 执行层：沙箱模型

执行统一经沙箱；技能**制品**来自 **Ceph** 挂载到 `/app/skills/`，可见性由 **proot + `visible_skills`** 控制。POC 用本地 volume 模拟 Ceph（§0）。

### 5.1 执行流程（目标态 + SKILL.md 工作流）

```
Agent: read_file(/skills/generate-charts-skills/SKILL.md)
  → execute("python ... /app/skills/generate-charts-skills/...")
  → read_file / upload skill → fileUrl
  → 回复用户（仅 URL，禁止 base64）
```

市场技能亦可提供 **stdin/stdout JSON** 的 `script.py`（§7），由 `execute` 调用，Orchestrator 校验 manifest。

### 5.2 沙箱接口

**POC（已实现）** — execd HTTP：

```
POST {SANDBOX_BASE_URL}/command
  Body: {
    "command": "python3 /app/skills/.../run.py",
    "timeout": 120000,          // 毫秒，非秒
    "envs": { "KEY": "value" }  // 合并 SANDBOX_ENVS、MPLCONFIGDIR 等
  }
  Response: NDJSON 流式 stdout/stderr 行，最终 exit_code

连通性: LocalCommandSandbox.probe()；失败标记 SANDBOX_UNAVAILABLE，exit 503，中止 agent
```

**目标态（K8s）** — 经 Orchestrator 转发至 per-user Pod，语义与上一致；`user_id` 由服务端注入，不由客户端传递。参见 [scaled-sandbox-design.md](./scaled-sandbox-design.md)。Partner 请求上下文 `req.json` 的只读注入见 [request-context-readonly.md](./request-context-readonly.md)。

### 5.3 技能发现 vs 执行（双路径）

| 路径 | 虚拟路径 | 物理来源 | 治理 | 需沙箱 |
|------|----------|----------|------|--------|
| listing | system prompt 技能表 | **Redis meta** | `owned_skills` 过滤 | **否** |
| 发现（全文） | `/skills/{name}/SKILL.md` | **Ceph** → 沙箱 `/app/skills/` | `read_file` | 是 |
| 执行 | `/app/skills/{name}/...` | **Ceph** 同一挂载 | `visible_skills` + proot | 是 |

### 5.4 输出防护（POC 已实现）

| 风险 | 措施 |
|------|------|
| stdout 大段 base64 / 二进制 | `output_guard` 抑制并返回明确错误 |
| `read_file` / `cat` 图片、upload-bin | `guarded_filesystem` + sandbox `read()` 拦截 |
| 图表交付 | `/tmp/*.png` → upload skill → 仅返回 `fileUrl` |

### 5.5 Exec 前脚本静态扫描（设计草案，低优先级）

> **状态**：未实现，记入 §11 后续工作。在沙箱真正 `fork`/`execute` 之前，对即将运行的脚本与 Agent 拼出的命令做静态检查，作为市场审核与运行时沙箱之间的补充防线。

#### 5.5.1 目标

| 检查项 | 规则 | 失败处理 |
|--------|------|----------|
| Python 第三方库 | `import` / `from ... import` 仅允许平台 **allowlist**（与 `/shared/python/` 或 `python-lib` venv 一致） | 拒绝执行，返回可读错误码 |
| 命令行工具 | 仅允许调用平台 **命令白名单**（如 `python3`、`curl` 等由镜像/技能 manifest 声明的工具） | 拒绝执行 |
| 禁止嵌套脚本 | 脚本内不得 `exec`/`eval` 执行另一脚本；不得 `os.system`/`subprocess` 拉起未白名单解释器或任意 `.py`/`.sh` | 拒绝执行 |
| 动态代码 | 限制 `eval`/`exec`/`compile`/`__import__` 等（按策略可完全禁止） | 拒绝执行 |

allowlist 建议由平台统一维护（如 `platform_allowed_python_modules.yaml`、`platform_allowed_bins.yaml`），技能 `skill.json` 仅声明 **额外** 依赖的子集，且必须为 allowlist 的子集。

#### 5.5.2 扫描时机（建议）

```
Agent 发起 execute(command)
  │
  ├─ [低优先级] Exec Orchestrator / LocalCommandSandbox
  │   ├─ 解析 command：定位入口 script 路径（如 /app/skills/{name}/run.py）
  │   ├─ 静态扫描 script 及同目录被引用文件（AST / 正则 + 可选 bandit）
  │   ├─ 扫描 command 中的可执行名是否在命令白名单
  │   └─ 通过 ──► 现有沙箱 POST /command
  │
  └─ 不通过 ──► 403 + 违规明细（不向模型返回脚本全文）
```

**市场发布时**（§6.2）可做同规则 **预检**，避免坏技能入库；**运行时 exec 前**再扫一次，防止仓库被篡改或 Agent 拼出非预期命令。

#### 5.5.3 实现要点（备忘）

- **Python**：`ast` 遍历 `import`/`ImportFrom`；`subprocess`、`os.system`、`open(..., 'w')` 写可执行路径等模式
- **Shell**：若允许 `sh -c`，需解析管道与重定向；优先约束技能为「单入口 `python3 script.py`」，降低 shell 注入面
- **嵌套脚本**：禁止 `python3 other.py`、`bash helper.sh` 除非 `other.py`/`helper.sh` 在同技能包内且已在发布时扫描过
- **性能**：结果按 `(skill_name, version, content_hash)` 缓存；未变更脚本跳过重复扫描
- **与 POC 关系**：当前仅 `output_guard` + proot；本项为 Exec Orchestrator / execd 侧增强

---

## 6. 技能市场

### 6.1 技能元数据

**命名（Agent Skills 规范）**：`name` 仅小写字母、数字、单连字符；必须与技能目录名一致（如目录 `cost-indicator-analysis/` → `name: cost-indicator-analysis`）。发布与同步时校验，避免 deepagents 加载告警。

```json
// skill.json — 市场发布时生成
{
  "name": "translate",
  "version": "1.0.0",
  "runtime": "python3",
  "timeout_sec": 30,
  "dependencies": ["deepl>=1.0"]
}
```

### 6.2 发布流程

```
技能开发者
  │
  ├─ 提交 script.py + SKILL.md + skill.json + requirements.txt
  │
  ├─ 自动校验
  │   ├─ 协议检查（stdin/stdout JSON）
  │   ├─ 依赖安全扫描
  │   ├─ 执行测试用例
  │   └─ [低优先级] 静态扫描（§5.5）：Python 库 allowlist、命令白名单、禁止嵌套脚本
  │
  ├─ 审核通过
  │   ├─ 写入 Ceph /skills-repo/{skill_name}/{version}/
  │   ├─ 写入市场存储（归档，可与 Ceph 同源）
  │   │   /market/{skill_name}/{version}/
  │   │   ├── SKILL.md
  │   │   ├── skill.json
  │   │   ├── script.py
  │   │   └── requirements.txt
  │   │
  │   └─ 写入 DB marketplace_skills 表
  │
  └─ 上线
```

### 6.3 购买与权益（Redis meta + Ceph 制品，无 per-user 文件拷贝）

```
用户购买技能
  │
  ├─ 扣费
  │
  ├─ DB: INSERT INTO user_skills（权益记录）
  │
  └─ Redis: HSET skill:{user_id}:{skill_name} meta
        （name、description、path、version、runtime…，不含 SKILL.md/script 全文）

后续 Chat:
  owned_skills → 读 Redis meta 拼 system prompt（不启沙箱）
  read_file/execute → 沙箱读 Ceph /app/skills/

❌ Redis 不存 prompt/script 全文
❌ 不向 /users/{user_id}/skills/ 拷贝脚本
```

技能**制品**在「市场发布」时写入 **Ceph**（§6.2）；购买写入 **DB 权益 + Redis meta**，不拷贝文件到用户目录。

### 6.4 版本升级

```
市场发布新版本
  │
  ├─ 更新 Ceph /skills-repo/{skill_name}/（制品）
  │
  ├─ 批量刷新已购用户的 Redis meta（skill:{user_id}:{name}）
  │
  └─ DB: UPDATE user_skills SET version = '2.0.0'（可选）

沙箱挂载同一 Ceph 源，升级后 execute/read_file 自动读到新文件
```

---

## 7. 脚本编写规范

### 7.1 主路径：SKILL.md + execute（与 POC 一致）

技能以 `SKILL.md` 描述工作流；模型 `read_file` 后通过 `execute` 运行脚本或 CLI。产物经 upload 类技能返回 URL，禁止在对话中输出 base64。

### 7.2 可选路径：stdin/stdout JSON（市场强类型技能）

技能开发者的 `script.py` 可遵守统一协议——stdin JSON 进，stdout JSON 出（Exec Orchestrator / manifest 校验）：

```python
# script.py
import json, sys

def main():
    params = json.loads(sys.stdin.read())

    text = params.get("text", "")
    target = params.get("target_language", "en")

    # ... 翻译逻辑 ...

    print(json.dumps({
        "translated": result_text,
        "source_language": detected_lang,
    }))

if __name__ == "__main__":
    main()
```

---

## 8. 数据流全景

```
技能制品:   Market 发布 ──► Ceph /skills-repo/ ──► 沙箱挂载 /app/skills/

技能元数据: 购买/发布 ──► Redis skill:{uid}:{name} / meta

购买权益:   DB user_skills + Redis meta（无 per-user 文件拷贝）

Chat API:   owned_skills + selected_skills? + message
             └── Gateway ──► owned / recommended / visible_skills ──► configurable

技能注入:   Redis meta + owned_skills ──► system prompt（不启沙箱）
             recommended 2–5 ──► system prompt（Recommended）
             selected ──► system prompt（User-selected，优先）

执行技能:   Agent ──► read_file(/skills/.../SKILL.md) ──► execute(/app/skills/...)
             │         ├─ visible_skills → proot 白名单
             │         ├─ 库: /shared/python/ 或 POC python-lib venv
             │         └─ 产物: upload skill ──► fileUrl（非 base64）

模型切换:   意图识别 ──► configurable ──► ModelRouter ──► 实际模型（Phase 2+）

会话持久:   Agent ◄──► Checkpointer（Phase 1: SQLite，默认保留；
             Phase 2+: 可选 PostgreSQL，与 SQLite 并列实现，AGENT_CHECKPOINT_BACKEND 切换）

用户记忆:   Agent ◄──► Redis memory:{user_id}（Phase 2+）

可观测性:   agent.astream ──► stream_log 事件 ──► Gateway SSE
```

---

## 9. 安全边界

| 攻击面 | 防护措施 |
|--------|---------|
| 客户端伪造 user_id | JWT 服务端解析，configurable 由服务端注入 |
| 客户端指定未拥有技能 | `selected_skills` 须 ⊆ `owned_skills` |
| 访问未授权技能目录 | proot `visible_skills`；Redis meta 仅加载 `owned_skills` |
| 拼 prompt 强依赖沙箱 | listing 只读 Redis meta，wrap_model_call 不 probe 沙箱 |
| 沙箱逃逸 | 独立实例 / proot，资源限制，网络隔离 |
| 窥视仓库内其他技能 | proot 隐藏 `/app/skills` 后仅 bind 白名单子目录 |
| 技能脚本恶意代码 | 市场审核 + 沙箱隔离执行 |
| 跨用户会话访问 | thread_id 含 user_id 前缀，不可猜测 |
| 用户文件泄露 | 用户文件卷与技能仓库分离（可选） |
| 模型泄露二进制/base64 | output_guard 抑制 stdout；禁止 read 二进制路径（POC） |
| 沙箱不可用时无限重试 | probe + `SANDBOX_UNAVAILABLE` 快速失败（POC） |
| 恶意/越权 import 与嵌套脚本 | [低优先级] exec 前静态扫描（§5.5）；市场发布预检 |

---

## 10. 关键决策记录

1. **Agent 编译一次，全局复用** —— 通过 `configurable` 注入 user_id / 技能策略实现隔离
2. **按模型套餐缓存 Agent 实例** —— 实例数 = 套餐种类（3-5 个），非用户数（Phase 2+）
3. **ModelRouter 运行时切换模型** —— 对 LangGraph 透明（Phase 2+）
4. **意图识别做初始决策，用户手动切换做覆盖** —— default / multimodal + thinking_effort
5. **思考深度由意图识别初始设定** —— 保守策略：只排除极简单情况，其余 medium
6. **模型自我调节为后续实验特性** —— 暂不启用
7. **所有技能统一走沙箱** —— `execute`；发现层 `read_file` 读 `/skills/`
8. **Ceph 制品 + Redis 元数据** —— 技能文件在 Ceph；listing 用 Redis `meta`；**不**在 Redis 存 SKILL/script 全文
9. **拼 prompt 不启沙箱** —— `wrap_model_call` 只读 Redis；沙箱仅在 `read_file`/`execute` 时连接 Ceph
10. **技能注入：owned 全量 + 推荐 2–5 + 用户指定** —— 与 Chat API / `configurable` 统一（§4.2）
11. **执行层** —— Ceph 挂载 `/app/skills/` + `visible_skills` proot（POC 已验证）
12. **存储** —— Ceph 技能盘与用户文件卷分离；公共运行时 `/shared/` 只读
13. **deepagents + CompositeBackend 为 Agent 主栈** —— POC 已验证；非单独 `run_skill` 为主路径
14. **输出防护** —— 禁止 base64/二进制进模型上下文；图表走 upload（POC）
15. **Agent Skills 命名** —— `name` 小写连字符且与目录名一致（治理见市场发布校验）
16. **Phase 1 共享沙箱多租户** —— 单 execd + 每次 execute 的 proot（用户 workspace/tmp + `visible_skills`）；Orchestrator 无用户注册表（§2.1.2）；`sandbox.mode=per_user` 为 Phase 3 开关（尚未落地，见 [scaled-sandbox-design.md](./scaled-sandbox-design.md)）
17. **会话 Checkpointer 多后端并存** —— SQLite（`session_checkpointer.py`）**保留不替换**；PostgreSQL 已在同一工厂分支接入，经 `AGENT_CHECKPOINT_BACKEND` 在 `memory` / `sqlite` / `postgres` 间切换（详见 [project-roadmap.md](./project-roadmap.md)「会话 Checkpointer 演进策略」）

---

## 11. 阶段路线（摘要）

完整 POC 清单与各阶段交付见 **[project-roadmap.md](./project-roadmap.md)**。

| 阶段 | 重点 |
|------|------|
| **0** | POC 已落地：deepagents、execd、proot 技能白名单、output_guard、stream_log |
| **1** | **最简多租户（已完成）**：单沙箱 + proot 用户目录 + 技能白名单；私有化备选 |
| **2** | **已完成**：Partner 传身份与技能；Chat/SSE/Checkpointer；Redis meta 取消；Ceph 随 Phase 3 |
| **3** | `sandbox.mode=per_user`，K8s + Ceph 技能盘（[scaled-sandbox-design.md](./scaled-sandbox-design.md)） |
| **4** | 静态扫描、可观测/限流等（意图与推荐在前置服务） |

### 11.1 低优先级 backlog

| 项 | 阶段 |
|----|------|
| Exec 前脚本静态扫描（§5.5） | 4 |
| 市场依赖 allowlist 校验 | 4 |
| `IntentSkillRouter` 语义推荐 | 前置服务（不在本仓库） |
| 技能元数据控制 env / 额外挂载可见性 | 2（见 [skill-governance.md](./skill-governance.md)、[project-roadmap.md](./project-roadmap.md)） |
