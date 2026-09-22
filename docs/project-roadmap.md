# agenticorcha 项目路线

本文档汇总 **已落地能力** 与 **各阶段交付目标**。编排层现状见 [agent-exec-orchestrator-design.md](./agent-exec-orchestrator-design.md)；SaaS 目标架构见 [saas-agent-platform-design.md](./saas-agent-platform-design.md)；K8s 多沙箱见 [scaled-sandbox-design.md](./scaled-sandbox-design.md)。

## 文档索引


| 文档                                                                       | 范围                                       |
| ------------------------------------------------------------------------ | ---------------------------------------- |
| [HANDOVER.md](./HANDOVER.md)                                                 | 项目交接：职责、目录、部署、排查、未完成项               |
| 本文档                                                                      | 阶段划分、已实现清单、每阶段交付                         |
| [execute-managed-execd.md](./execute-managed-execd.md)                   | execute 输出管控现状、execd 迁移 TODO             |
| [saas-agent-platform-design.md](./saas-agent-platform-design.md)         | SaaS 目标架构、API/技能契约                       |
| [skill-governance.md](./skill-governance.md)                             | 技能 listing / 执行、proot 白名单                |
| [agent-exec-orchestrator-design.md](./agent-exec-orchestrator-design.md) | **当前**共享沙箱编排（deepagents + execd + proot） |
| [scaled-sandbox-design.md](./scaled-sandbox-design.md)                   | Phase 3：K8s per-user 沙箱、Ceph 技能盘      |
| [request-context-readonly.md](./request-context-readonly.md)             | 运行时 `req.json` 只读注入（K8s 卷挂载，目标态）         |
| [graceful-shutdown-gateway.md](./graceful-shutdown-gateway.md)           | 前置 gateway、drain、重启缓冲                    |


---

## 阶段总览

```
Phase 0  POC（已完成）           单沙箱 + 本地 skills volume，验证 Agent/沙箱/技能链路
    │
    ▼
Phase 1  最简多租户（已完成）     单沙箱 + proot 隔离用户目录；演示/Partner 网关
    │
    ▼
Phase 2  SaaS 核心能力（已完成）  Partner 传身份与技能；本仓库 Chat/SSE/会话/Checkpointer
    │
    ▼
Phase 3  规模化多沙箱            per-user K8s 沙箱 + Ceph 技能盘
    │
    ▼
Phase 4  平台增强                静态扫描、可观测/限流等（意图与推荐在前置服务）
```


| 阶段    | 定位       | 沙箱形态                   | 典型部署              | 状态            |
| ----- | -------- | ---------------------- | ----------------- | ------------- |
| **0** | 技术验证     | 单 execd                | 本地 docker-compose | 已完成           |
| **1** | 最简多租户    | **单沙箱 + proot 用户目录隔离** | 私有化备选、当前默认        | **已完成**（余量见下） |
| **2** | SaaS MVP | 仍为 Phase 1 沙箱 + Partner 控制面 | 公有云试点             | **已完成**        |
| **3** | 规模隔离     | **多沙箱**（K8s）+ Ceph 技能盘     | 公有云正式             | 未开始           |
| **4** | 能力完善     | 同 Phase 3              | 生产                | 未开始           |


---

## Phase 0：POC（已实现）

目标：在**单沙箱**上跑通 deepagents + 技能 + 流式日志，不做多租户与 Redis。

### 已实现模块


| 模块         | 文件                                        | 能力                                                                           |
| ---------- | ----------------------------------------- | ---------------------------------------------------------------------------- |
| Agent 工厂   | `agent_factory.py`                        | `create_deep_agent` + `CompositeBackend`（沙箱 execute + 本地 `/skills/` catalog） |
| 本地沙箱       | `local_command_sandbox.py`                | HTTP `POST /command`、超时毫秒、NDJSON 流、`envs`、probe / `SANDBOX_UNAVAILABLE`      |
| 技能 catalog | `skill_catalog.py`                        | 宿主机 `skills/` 发现 `SKILL.md`                                                  |
| 流式执行       | `agent_stream.py`                         | `[user]` `[assistant]` `[tool_call:*]` `[tool_result:*]`、`stdout`/`stderr`   |
| 流式日志       | `stream_log.py`                           | 事件标签、截断、`AGENT_STREAM_DEBUG`                                                 |
| Prompt 调试  | `prompt_log.py`                           | `[debug:llm_input#N]` 全量/增量 system prompt                                    |
| 输出防护       | `output_guard.py`、`guarded_filesystem.py` | 抑制 base64 stdout、拦截二进制 `read_file`                                           |
| 示例         | `example/run_*_example.py`                | 画图、hello world                                                               |
| 部署         | `docker/docker-compose.yml`               | execd + skills volume + proot 二进制                                            |
| 测试         | `test/test_*.py`                          | 沙盒、proot 包装、output_guard、prompt_log 等                                        |


### 已实现：proot 技能白名单

- `SANDBOX_ENABLE_PROOT`、`SANDBOX_VISIBLE_SKILLS`
- 隐藏 `/app/skills` 后仅 bind 白名单技能目录（见 [skill-governance.md](./skill-governance.md)）

### Phase 0 刻意未做（后续阶段已补或已改职责）

- 多租户 `user_id` 目录隔离 → Phase 1 已做
- 身份与技能列表 → Phase 2：由 Partner 前置鉴权后经接口传入（本仓库不解析用户 JWT）
- Redis 技能 meta → **取消**，listing 继续读 `SKILL.md`
- Ceph 技能盘 → 挪到 Phase 3，与 K8s 一起做
- Gateway HTTP API、SSE → Phase 1 已做
- PostgreSQL Checkpointer → Phase 2 已做（与 SQLite 并存）；权益/购买在前置服务

---

## Phase 1：最简多租户（已完成）

目标：在**一个 execd 沙箱进程**内，用 **proot 绑定**区分租户/用户工作区，实现最小多租户。该形态作为**当前默认运行时**和**私有化部署备选**（资源占用低、运维简单）。通过配置切换到 Phase 3 多沙箱的工厂分支**尚未落地**。

### 架构要点

```
                    ┌─────────────────────────────────┐
                    │  单 execd 沙箱（共享实例）         │
                    │  技能卷 → /app/skills/（执行只读）  │
                    └───────────────┬─────────────────┘
                                    │
          execute/read_file 时 proot 绑定：
                    ┌───────────────┴───────────────┐
                    │ -b /var/empty/users:/var/node/users │
                    │ -b /var/node/users/{uid}/files:/workspace │
                    │ -b /var/empty/tmp:/var/node/tmp     │
                    │ -b /var/node/tmp/{uid}:/tmp         │
                    │ -b /var/empty/skills:/app/skills    │
                    │ -b /app/skills/{skill}:...          │  visible_skills
                    └─────────────────────────────────────┘
```


| 隔离对象           | Phase 1 手段                                                                     |
| -------------- | ------------------------------------------------------------------------------ |
| 用户文件/workspace | proot 仅 bind `/var/node/users/{user_id}/files` → `/workspace`                  |
| 用户 tmp         | proot 仅 bind `/var/node/tmp/{user_id}` → `/tmp`                                |
| 技能制品           | 共享卷 `/app/skills/` + `visible_skills` 白名单；主 execd 只读，下发走 `execd-skills-deploy` |
| 技能 listing     | `FilteredSkillsMiddleware` 按请求 `owned_skills` 读 `SKILL.md`（默认宿主机目录，不启沙箱）       |
| 跨用户访问          | 不 bind 其他用户的 `files` / `tmp`                                                   |


### 配置切换：沙箱部署模式

建议统一配置项（**代码未实现** `shared` / `per_user` 分支；`SANDBOX_MODE` 仅被列入 proot 隐藏环境变量）：

```yaml
sandbox:
  mode: shared          # shared | per_user
  # shared: Phase 1，单 execd URL，proot 带 user_id 绑定
  # per_user: Phase 3，按 user_id 路由不同沙箱 URL / K8s Pod

  shared:
    base_url: http://execd:44772
    users_root: /var/node/users
    skills_root: /app/skills
    enable_proot: true

  per_user:
    gateway_url: ...          # 见 scaled-sandbox-design.md
```

### Phase 1 交付清单


| 项                                  | 说明                                                                                   | 状态                                                                 |
| ---------------------------------- | ------------------------------------------------------------------------------------ | ------------------------------------------------------------------ |
| proot 用户目录绑定                       | `build_proot_user_bind_args(user_id)`，与技能 bind 组合                                    | **已实现** `local_command_sandbox.py`                                 |
| 用户目录初始化                            | 首次 `execute` 经 execd `mkdir -p`（`/var/node/users/{uid}/files`、`/var/node/tmp/{uid}`） | **已实现** `build_ensure_user_dirs_command`                           |
| `user_id` / `visible_skills` 每请求注入 | `agent_request_scope` → `execute` / proot；禁止依赖 `set_visible_skills`                  | **已实现** `skill_access.py`、`agent_stream.py`、`agent_gateway.py`      |
| 用户根目录约定                            | `/var/node/users/{user_id}/files/` 与 tmp；compose 挂载 `docker/users`、`docker/tmp`      | **已实现**                                                            |
| 最简 Gateway                         | `user_id` + `owned_skills` + SSE；生产身份由 Partner 传入                                   | **已实现** `agent_gateway.py`                                          |
| 多模型配置                              | `config/models.json`；按 `model_id` 缓存 Agent                                      | **已实现** `model_config.py`、`agent_factory.py`                        |
| 技能勾选                               | `GET /api/skills`；请求带 `owned_skills`+`selected_skills`                               | **已实现** `skill_selection.py`、前端双列勾选                                    |
| 无状态用户                              | `AGENTICORCHA_STATELESS_USERS=1`：不加载 `users.json`                               | **已实现** `gateway_config.py`                                        |
| 演示前端                               | 多用户、多轮 `session_id`                                                                  | **已实现** `web/`                                                     |
| 多轮对话                               | SQLite（默认）或 `MemorySaver`；`thread_id={user_id}:{session_id}`                    | **已实现** `session_checkpointer.py`                                  |
| 按用户过滤 listing                      | `FilteredSkillCatalog` / `FilteredSkillsMiddleware` + proot                          | **已实现**                                                            |
| Partner 对接                         | `POST /api/partner/chat`、写 `req.json`、AICore 通道                                      | **已实现**（超出原清单）                                                     |
| 双 execd 技能卷                        | 执行只读 + `execd-skills-deploy` 可写；`POST /files`                                        | **已实现**（超出原清单）                                                     |
| 前置 gateway                         | `gateway_proxy` + Redis 请求缓冲 + drain/重启                                              | **已实现**（超出原清单）                                                     |
| 共享 API Token / 演示登录                | `AGENTICORCHA_API_TOKEN`，非 JWT                                                       | **已实现**（超出原清单）                                                     |
| `SANDBOX_MODE` 配置                  | `shared` / `per_user` 工厂分支                                                           | **未做**（挪到 Phase 3 前置）                                              |
| 两用户隔离集成测试                          | 并发 execute，不可见对方路径                                                                   | **未做**（有 `test_proot_wrap.py` 单测，无 `test_proot_user_isolation.py`） |


### 会话 Checkpointer 演进策略（重要）

Phase 1 已通过 **`session_checkpointer.py` + SQLite**（`AsyncSqliteSaver`，默认 `data/agent_checkpoints.db`）实现多轮会话持久化。**该实现为长期保留能力，不得在后续 Phase 中被删除或“整体替换”。**


| 原则                  | 说明                                                                                   |
| ------------------- | ------------------------------------------------------------------------------------ |
| **保留 SQLite**       | 私有化、本地演示、单节点部署继续默认或可选使用 SQLite；行为与现有 `AGENT_CHECKPOINT_`* 环境变量保持一致。                  |
| **PostgreSQL 另起实现** | PG Checkpointer 在同一模块的工厂分支中实现，与 SQLite 路径并列，**不要**用 PG 覆盖或删掉 SQLite 逻辑。              |
| **配置切换**            | `AGENT_CHECKPOINT_BACKEND`：`memory` / `sqlite` / `postgres`；未配置 PG 连接时不得隐式变成“只有 PG”。 |
| **统一契约**            | 各后端均实现 LangGraph `BaseCheckpointSaver`；Gateway / `agent_stream` 不感知具体存储。             |


**已支持**：`memory`  `sqlite`（默认） `postgres`；`AGENT_CHECKPOINT_PATH`；`AGENT_CHECKPOINT_POSTGRES_URL` 与连接池（`AGENT_CHECKPOINT_POSTGRES_POOL`*）。SQLite → PG 迁移脚本见 README。

### 私有化部署说明

- **推荐 Phase 1**：一台（或少量）execd + 共享技能盘 + `/var/node/users` 与 tmp 卷。
- **不推荐早期上 Phase 3**：除非强合规要求进程级隔离。
- 客户若日后需要强隔离，将 `sandbox.mode` 改为 `per_user` 并部署 K8s 网关，**Agent 与 API 契约不变**（见 [scaled-sandbox-design.md](./scaled-sandbox-design.md)）。

### Phase 1 余量（不阻塞宣布本阶段完成）

1. **两用户隔离集成测试**：并发 execute，`ls` 不可见对方 `/workspace` 与用户根。
2. **execd 侧 execute 输出管控**：将 `execute_managed.py` 下沉到 execd `/command`（见 [execute-managed-execd.md](./execute-managed-execd.md)）；过渡期 `SANDBOX_EXECUTE_MANAGED=0` 可跳过 Agent 侧包装。
3. **`SANDBOX_MODE`**：作为 Phase 3 开关实现，当前运行时固定为 shared。

---

## Phase 2：SaaS 核心能力（已完成）

目标：在 **Phase 1 单沙箱** 上对外提供可对接前置服务的控制面。身份、权益、购买、意图与推荐 **不在本仓库实现**，由 Partner 前置完成后再经接口传入。

### 职责边界

```
前置服务（Partner）                         本仓库（agenticorcha）
─────────────────                         ─────────────────────
JWT 鉴权、解析 user / 企业                    信任请求中的 env.userId 等
权益表、购买、owned 技能列表                    接收 general_skills_info → owned_skills
意图识别、推荐 skill                          不实现推荐中间件
用户指定 1 个 skill（@技能）                   at_general_skill_info → selected_skills
                                            FilteredSkillsMiddleware：owned 全量 listing
                                            + 指定技能预加载 SKILL.md
会话/对话请求                                 Chat / Partner SSE、Checkpointer
```

本仓库 Redis 只用于 `gateway_proxy` 请求缓冲，**不做技能 meta**。listing 继续按 `owned_skills` 读各目录 `SKILL.md`。

### 交付对照


| 项 | 说明 | 状态 |
|----|------|------|
| Chat API | `owned_skills`、`selected_skills`、流式 SSE | **已实现** `POST /api/chat` |
| Partner 身份 | 前置 JWT 鉴权后，经 `POST /api/partner/chat` 传 `env.userId`、`datasetToken` 等；本仓库不解析用户 JWT | **已实现**（身份在前置） |
| Gateway | HTTP 入口、无状态用户、`AGENTICORCHA_API_TOKEN` | **已实现** `agent_gateway.py` + `gateway_proxy` |
| 会话持久化 | Checkpointer | **已实现** SQLite + PostgreSQL |
| 技能注入 | owned 全量进 prompt；用户指定 1 个 skill 预加载（Partner：`at_general_skill_info`；演示 API 允许最多 5 个） | **已实现** `FilteredSkillsMiddleware` |
| 意图 / 推荐 skill | 前置服务负责，本仓库不实现 `SkillRoutingMiddleware` 推荐段 | **不在本仓库** |
| Redis 技能 meta | 原计划 `skill:{user_id}:*` listing | **取消** |
| PostgreSQL 权益 / 购买 | 前置服务实现；本仓库 PG 仅 Checkpointer | **不在本仓库**（前置已实现） |
| Ceph 技能盘 | 制品卷挂载 `/app/skills/` | **挪到 Phase 3**（与 K8s 一起） |
| 多模型 / AICore | `models.json`、Partner `model_type=2` | **已实现** |
| 技能下发 | `POST /files` + `execd-skills-deploy` | **已实现** |

### 本仓库工程余量（不阻塞宣布 Phase 2 完成）

- 按技能 `required_env_keys` / 额外挂载过滤透传 env（见 [skill-governance.md](./skill-governance.md)）。
- Phase 1 余量：两用户隔离集成测试、`execute_managed` 下沉 execd。

---

## Phase 3：规模化多沙箱

目标：配置 `sandbox.mode=per_user`，对接 [scaled-sandbox-design.md](./scaled-sandbox-design.md)。编排层设计仍见 [agent-exec-orchestrator-design.md](./agent-exec-orchestrator-design.md)。


| 项                   | 说明                                                                   |
| ------------------- | -------------------------------------------------------------------- |
| `SANDBOX_MODE` 工厂   | `shared` 走现网 execd；`per_user` 先 ensure 再改 `base_url`                 |
| K8s Sandbox Gateway | `userId` 路由、0→1 唤醒、heartbeat / release                               |
| per-user Pod        | 进程级隔离；`POST /command` 语义不变                                           |
| Ceph 技能盘            | 全平台一份制品卷挂到 Pod `/app/skills/`（当前 compose volume 模拟）                 |
| `req.json` 只读卷      | 控制面注入，见 [request-context-readonly.md](./request-context-readonly.md) |
| 与 Phase 1 共存        | 同一套 `configurable`；仅 Sandbox 后端切换                                    |


---

## Phase 4：平台增强


| 项                  | 说明 |
| ------------------ | ---- |
| 意图识别 / 推荐 skill    | **前置服务**负责，本仓库只接收已选 `owned_skills` + 指定 skill |
| 技能市场审核发布           | 前置 / 市场服务；本仓库 `POST /files` 收制品 |
| Exec 前静态扫描         | allowlist / 禁止嵌套脚本 |
| 用户记忆 Redis         | `memory:{user_id}`（若需要再评估，非技能 meta） |
| 可观测性 / 计费 / 限流     | 生产级 Gateway |
| 热池 / 降低冷启动         | 配合 Phase 3 唤醒 |


---

## 与优先级 backlog 的对应关系

原 [saas-agent-platform-design.md §11](./saas-agent-platform-design.md) 中的 P0/P1/P2 条目已按阶段收入上文：


| 原标记                                  | 建议阶段      | 现况 |
| ------------------------------------ | --------- | ---- |
| P0 JWT、`SkillRoutingMiddleware`      | Phase 2   | JWT 在前置；本仓库 Partner 传身份。owned 全量 + 指定 1 个 skill 已做；推荐在前置 |
| P1 Redis meta、Gateway `owned_skills` | Phase 2   | owned 已做；**Redis meta 取消** |
| P1 Ceph + proot 技能白名单                | 0–1 / 3   | 白名单与用户目录已做；Ceph 随 Phase 3 K8s |
| P2 Orchestrator / K8s                | Phase 3   | 共享编排已做；K8s 未做 |
| P3 静态扫描、语义推荐                         | 前置 / 4    | 推荐与意图在前置；静态扫描仍可放本仓库 Phase 4 |


---

## 当前建议的下一步（Phase 3）

**Phase 0–2 已完成**（本仓库侧）。启动方式见 README：`docker compose` 或 `uvicorn agent_gateway:app`。

**进入规模化沙箱（Phase 3）**

1. `SANDBOX_MODE=shared|per_user` 工厂分支。
2. 对接 K8s Sandbox Gateway（ensure / 唤醒 / heartbeat）。
3. Ceph（或等价）技能盘挂到 per-user Pod；`req.json` 只读卷。

**可并行的工程项（不挡 Phase 3 设计）**

- 两用户 proot 隔离集成测试。
- execute 输出管控下沉 execd。
- 按技能 `required_env_keys` 过滤透传 env。

