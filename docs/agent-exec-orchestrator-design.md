# Exec Orchestrator 设计文档

## 概述

本文档描述 **agenticorcha 当前已落地的执行编排架构**，并与仓库实现保持一致。

本仓库本身就是执行编排层：HTTP 网关接收对话请求，deepagents 负责推理与 toolcall，模型通过 `SKILL.md` 了解技能，再经统一的 `execute` 工具在 **共享 execd 沙箱** 中跑命令。用户隔离不靠每用户一个 Pod，而是在同一 execd 进程内用 **proot 按请求绑定** 用户工作区与技能白名单。

规模化 per-user K8s 沙箱（`sandbox.mode=per_user`、0→1 唤醒、只读卷注入 `req.json`）不在本文展开，见 [scaled-sandbox-design.md](./scaled-sandbox-design.md)。SaaS 目标架构见 [saas-agent-platform-design.md](./saas-agent-platform-design.md)。阶段划分见 [project-roadmap.md](./project-roadmap.md)。

相关文档：

- [skill-governance.md](./skill-governance.md) — listing / 执行分离、proot 白名单
- [request-context-readonly.md](./request-context-readonly.md) — `req.json` 防篡改（当前为可写注入；K8s 只读卷为目标态）
- [execute-managed-execd.md](./execute-managed-execd.md) — execute 输出管控
- [graceful-shutdown-gateway.md](./graceful-shutdown-gateway.md) — 前置 gateway 与 agent 优雅重启

## 架构图

```mermaid
flowchart TD
    U[用户 / 前置服务] --> GP[gateway_proxy]
    GP --> AG[agent_gateway Agent HTTP]
    RESP[SSE 最终响应] --> U

    subgraph M3[执行编排层]
        AG[agent_gateway]
        AF[agent_factory / deepagents]
        SL[FilteredSkillsMiddleware]
        SK[技能说明 SKILL.md]
        CP[Checkpointer SQLite 或 PostgreSQL]
        RUN[agent_stream 日志与产物]
        AG --> AF
        AF --> SL
        SL --> SK
        AF --> CP
        AF --> RUN
    end

    subgraph M4[共享沙箱接入]
        SB[LocalCommandSandbox]
        EXD[execd POST /command]
        EXD2[execd-skills-deploy POST /files]
        SB --> EXD
        AG --> EXD2
    end

    subgraph M5[proot 用户视图]
        WS["/workspace = 当前用户 files"]
        TMP["/tmp = 当前用户 tmp"]
        SKV["/app/skills = visible_skills 白名单"]
        ART[stdout / stderr / 工作区产物]
        EXD --> WS
        EXD --> TMP
        EXD --> SKV
        SKV --> ART
    end

    AF --> SB
    ART --> RESP
```

### 整体说明

系统可理解成「一位会看说明书、会派活的智能助手，加上一间多人共用、每次进门只打开自己工位的工作间」。

**用户侧体验**：用户用自然语言提出需求（演示页 `POST /api/chat`，或前置服务 `POST /api/partner/chat`）。Agent 先按本请求的 `owned_skills` 加载 `SKILL.md` 元数据，再按技能说明 `read_file` 全文并用 `execute` 跑脚本。完成后把结论、报表或图表整理成流式答复返回。

**三层分工**：

- **接入层**（`gateway_proxy` + `agent_gateway`）：对外 HTTP / SSE；可选共享 API Token；Partner 请求映射；文件下发。前置 gateway 负责重启时缓冲请求，见 [graceful-shutdown-gateway.md](./graceful-shutdown-gateway.md)。
- **执行编排层**（deepagents + 技能中间件 + Checkpointer）：选技能、拼 prompt、发起 `execute` / 文件工具、维护多轮会话。
- **共享沙箱执行层**（execd + proot）：一条 `execute` 对应一次 proot 视图——只露出当前 `user_id` 的 `/workspace`、`/tmp` 和 `visible_skills` 目录。平台技能制品由主 execd **只读**挂载；写入 `/app/skills` 走独立的 `execd-skills-deploy`。

**与初稿的差异（按实现修订）**：

| 初稿设想 | 当前实现 |
|----------|----------|
| 独立 SingleAgent 服务 + `exec_skill` 结构化入口 | 本仓库即编排层；主路径是 deepagents 的 `read_file` + `execute` |
| K8s 网关按 `userId` 唤醒 per-user Pod | 单 execd + 每请求 proot 绑定；K8s 多沙箱见规模化设计 |
| 宿主按 `manifest.json` 生成命令，模型不拼 shell | 模型按 `SKILL.md` 选择命令；宿主只做 proot / 超时 / 输出管控，不解析 manifest 入口 |
| `/v1/exec/runs` 任务 API | 对外是 Chat / Partner SSE，没有独立 run 资源 |
| 敏感参数只进单次执行环境 | Partner 业务上下文写入 `/tmp/runtime/requests/req.json`（当前可写）；密钥可经 `SANDBOX_PASSTHROUGH_ENV_NAMES` 透传 |

**安全设计（已落地部分）**：

1. **AI 不能直接碰宿主机**：命令只进 execd；proot 隐藏其他用户目录与未授权技能。
2. **敏感信息不进模型 prompt**：`req.json`、datasetToken、透传 env 只在沙箱运行时出现。
3. **每人一套工作区视图**：`/var/node/users/{uid}/files` → `/workspace`，`/var/node/tmp/{uid}` → `/tmp`。
4. **技能制品只读**：主 execd 挂载 `/app/skills:ro`；Agent 写技能目录会被拒绝或改走部署 execd。
5. **AI 不操控基础设施**：无 K8s API；无任意创建 Pod。
6. **可审计**：入站请求日志、流式事件、checkpoint、token 用量。

## 设计目标

### 目标

- 让 Agent 的 `execute` 成为技能脚本与受控命令的统一执行入口（另有 `read_file` / `write` / `ls` / `glob` / `grep` 走同一沙箱 backend）。
- 在**单沙箱**上用 proot 实现多用户工作区与技能白名单隔离，作为私有化与当前 SaaS 试点的默认形态。
- 将业务 token、Partner 上下文放在执行层注入（`req.json` / `envs`），不写入模型对话正文。
- 按 `model_id` 复用 Agent 编译图，按请求注入 `user_id`、`owned_skills`、`selected_skills`，进程内不维护用户注册表（无状态模式）。
- 为后续切换 per-user 沙箱保留同一套 Chat / `configurable` 契约。

### 非目标

- 不把本服务做成通用七层网关；TLS、域名、上游鉴权仍由现有接入层负责。
- 不把模型暴露为无限制 shell 代理；可见文件系统由 proot 与 `skill_access` 约束。
- 当前阶段不实现 per-user K8s Pod、ensure/wake API、独立 `exec_skill` 任务状态机。
- 不强依赖 notebook / Jupyter；执行面是 execd `POST /command`。

## 架构总览

### 分层

| 层级 | 组件 | 主要职责 |
|---|---|---|
| 接入层 | `gateway_proxy.py` | 对外 8080、重启缓冲（Redis 队列）、转发至 agent |
| 接入层 | `agent_gateway.py` | Chat / Partner / 文件下发 / 演示 API |
| 推理编排层 | deepagents + `agent_factory.py` | 规划步骤、发起 toolcall、按 `model_id` 缓存 Agent |
| 技能描述层 | `FilteredSkillsMiddleware`、`skill_catalog.py` | 按 `owned_skills` 加载 `SKILL.md` 元数据 |
| 请求作用域 | `skill_access.py`、`agent_stream.py` | 每请求注入 `user_id`、技能列表、proot 白名单 |
| 执行层 | `LocalCommandSandbox` | HTTP `POST /command`、超时、NDJSON、proot 包装、输出管控 |
| 沙箱进程 | execd + proot | 跑命令；用户目录与技能 bind |
| 技能部署 | `execd-skills-deploy` | `POST /files` 写入平台技能卷 |
| 会话层 | `session_checkpointer.py` | `memory` / `sqlite` / `postgres` |

### 核心原则

1. 模型负责「选技能、读说明书、填参数、调用 `execute`」；宿主负责隔离、超时、输出截断，不替模型拼业务命令行。
2. 技能可见性以本请求的 `owned_skills` 为准；`selected_skills` 须为其子集，用于预加载说明，不单独扩大执行白名单。
3. Orchestrator **不按用户创建** `LocalCommandSandbox` 实例；`user_id` / `visible_skills` 必须随每次 `execute` 传入，禁止依赖实例上的 `set_visible_skills`。
4. 拼 prompt 默认扫宿主机 `skills/`（`SANDBOX_SCOPED_SKILL_FILESYSTEM=0`）；`read_file` / `execute` 才进沙箱。不实现 Redis 技能 meta；listing 按请求 `owned_skills` 读 `SKILL.md`。
5. 运行时敏感参数单次注入；不修改 execd 全局环境变量。

## 关键组件设计

### 1. 接入：gateway 与 Agent HTTP

Compose 默认拓扑：外部 → `gateway`（`gateway_proxy`）→ 内部 `agent`（`agent_gateway`）。本地开发也可只起 `agent_gateway`。

主要对外接口（细节见 [README.md](../README.md)）：

| 接口 | 作用 |
|------|------|
| `POST /api/chat` | 演示 / 通用对话，SSE |
| `POST /api/partner/chat` | 前置服务协议，SSE `start` / `generating` / `caption` / `end` |
| `POST /files` | 向沙箱写文本或 tar（平台技能走 deploy execd） |
| `GET /api/skills`、`GET /api/models` | 商店目录与模型列表 |
| `POST /api/admin/reload-config` | 刷新演示用户与 Agent 缓存 |

鉴权现状：生产由 **Partner 前置**完成 JWT 鉴权后，经 `POST /api/partner/chat` 传入 `env.userId`、技能列表与业务 token；本仓库不解析用户 JWT。可选共享 `AGENTICORCHA_API_TOKEN` 防止沙箱回打网关。无状态模式下演示 API 的 `user_id` 来自请求体。权益、购买、意图与推荐 skill 均在前置服务。

### 2. deepagents / LangGraph

`agent_factory.create_shared_sandbox_agent` 按 `model_id` 编译并缓存一张图。工具面来自 deepagents Filesystem + `execute`，中间件包括：

- `FilteredSkillsMiddleware` — 按请求 `owned_skills` 注入技能列表
- `SystemPromptMiddleware` — 身份与系统提示
- `ToolDescriptionMiddleware`、`ToolTimeFooterMiddleware` — 工具说明与耗时

**没有**独立的 `load_skill` / `exec_skill` / `get_run_status` 工具。技能执行就是模型调用 `execute`。

Chat 请求体（概念模型，字段以代码为准）：

```json
{
  "user_id": "alice",
  "session_id": "s1",
  "model_id": "default",
  "message": "按渠道做销售分析",
  "owned_skills": ["generate-charts-skills", "fast-search"],
  "selected_skills": ["generate-charts-skills"]
}
```

`configurable` 中写入 `user_id`、`owned_skills`、`selected_skills`、`thread_id`。会话键统一为 `{user_id}:{session_id}`（Partner 仍为 `partner:` 前缀）。

### 3. Skill Loader

当前加载路径：

1. **Listing**：`FilteredSkillsMiddleware` 按 `owned_skills` 读各目录 `SKILL.md` 的 name/description（默认宿主机 `skills/`）。
2. **全文**：模型 `read_file("/app/skills/<name>/SKILL.md")`，经沙箱 backend。
3. **执行**：`execute` 经 proot 只 bind `visible_skills`（实现上等于本请求 `owned_skills`）。

技能目录（仓库 `skills/` 与 `system_skill/` 部署到沙箱 `/app/skills/<name>/`）：

```text
skills/
  fast-search/
    SKILL.md
    ...
```

`manifest.json` **不是**当前执行路径的必需要素。宿主不根据 manifest 生成 `python /skills/.../run.py`；入口与参数由 `SKILL.md` 教模型。按技能声明过滤 env / 额外挂载仍为待办，见 [skill-governance.md](./skill-governance.md)。

用户私有技能（`owner_type=2`）：磁盘目录 `{owner_id}_{name}`，逻辑名仍为 `{name}`，proot 把物理目录 bind 到 `/app/skills/{name}`。

### 4. LocalCommandSandbox

职责：

- `POST {SANDBOX_BASE_URL}/command`，超时毫秒，NDJSON 流。
- 首次 execute 经 execd `mkdir -p` 用户 `files` 与 `tmp`。
- `wrap_command_in_proot`：隐藏用户根与技能根，再 bind 当前用户与白名单技能。
- 可选 `execute_managed.py` 包装大输出（计划下沉 execd，见 [execute-managed-execd.md](./execute-managed-execd.md)）。
- `probe` 失败时标记 `SANDBOX_UNAVAILABLE`。

不负责：创建 K8s 资源、按用户选不同 `SANDBOX_BASE_URL`（`SANDBOX_MODE=per_user` 尚未实现）。

### 5. 共享 execd 与 proot

主 execd：`/app/skills` 只读；用户卷 `/var/node/users`、`/var/node/tmp` 可写。

每次带 `user_id` 的 execute，proot 绑定等价于：

```text
-b /var/empty/users:/var/node/users
-b /var/node/users/{uid}/files:/workspace
-b /var/empty/tmp:/var/node/tmp
-b /var/node/tmp/{uid}:/tmp
-b /var/empty/skills:/app/skills
-b /app/skills/{skill}:/app/skills/{skill}   # 每个 visible skill
```

`HOME=/workspace`，`TMPDIR=/tmp`。空目录 hide 源必须分开（`skills` / `users` / `tmp` / `proc`），避免名称泄漏。`/proc` 用空目录覆盖，避免读到 execd 启动参数。

### 6. Partner 运行时上下文

`POST /api/partner/chat` 将 `env`、`requestParams`、`datasetToken` 等写入沙箱 `/tmp/runtime/requests/req.json`（`partner_sandbox.write_partner_req_json`）。技能脚本从该文件读业务身份，不把 token 放进 prompt。

当前实现是沙箱 uid 可写文件；K8s 目标态改为控制面注入 + `readOnly` 卷，见 [request-context-readonly.md](./request-context-readonly.md) 与 [scaled-sandbox-design.md](./scaled-sandbox-design.md)。

## 关键数据模型

### AgentRequestScope

每请求 ContextVar（`skill_access.py`），并发互不覆盖：

```text
owned_skills          逻辑技能名，listing + execute 白名单
selected_skills       owned 的子集，预加载说明
user_id               proot 用户目录
private_skill_owners  逻辑名 → owner_id（用户私有技能）
```

### 会话 Checkpoint

```text
backend: memory | sqlite | postgres
thread_id: {user_id}:{session_id}   # sqlite
           {user_id}:{session_id}        # postgres
```

SQLite 为长期保留后端，不得被 PostgreSQL「整体替换」。配置：`AGENT_CHECKPOINT_BACKEND`、`AGENT_CHECKPOINT_PATH`、`AGENT_CHECKPOINT_POSTGRES_URL`。

### Run 任务对象

当前**没有**独立的 `run_id` 资源。一次用户消息对应一次 LangGraph 调用；工具级执行由 `execute` 同步/流式完成。规模化沙箱若需要跨 Pod 的任务状态机，在 [scaled-sandbox-design.md](./scaled-sandbox-design.md) 中定义，不塞进现有 Chat API。

## API 设计

对外契约以 README 为准，此处只固定编排语义。

### Chat

`POST /api/chat` → SSE（`token`、`tool_call:*`、`tool_result:*`、`done`）。

服务端将 `user_id`、技能列表写入 `configurable` 与 `agent_request_scope`，再 `stream` Agent。

### Partner

`POST /api/partner/chat`：映射 `env.userId`、`general_skills_info`、`at_general_skill_info` 等，写 `req.json`，再走同一 Agent。

### 内部：沙箱 command

```text
POST {SANDBOX_BASE_URL}/command
Body: { "command": "...", "timeout": 120000, "envs": { } }
Response: NDJSON stdout/stderr，最终 exit_code
```

Orchestrator 在发出前完成：用户目录 ensure、proot 包装、可选 execute_managed、合并透传 env。

初稿中的 `POST /internal/sandboxes/ensure` **不属于当前实现**，见规模化沙箱设计。

## 执行命令策略

### 当前做法

- 模型根据 `SKILL.md` 给出要跑的命令（通常是 `python /app/skills/<name>/...`）。
- 宿主包装：`env ... proot <binds> /bin/sh -lc '<command>'`。
- 普通参数：命令行或脚本读 `req.json`。
- 平台级密钥：`SANDBOX_PASSTHROUGH_ENV_NAMES` 全量透传（尚未按技能 `required_env_keys` 过滤）。

### 为什么不强制 manifest 生成命令

现有技能生态以 `SKILL.md` + 脚本路径为主，deepagents 原生工具是 `execute`。强制 `exec_skill` 会与当前 Agent 主路径分叉。若未来要对部分技能做入口白名单，应作为可选约束叠加在 `execute` 之前，而不是替换 Chat 流。

## 时序设计

```mermaid
sequenceDiagram
    participant User as 用户
    participant GW as gateway_proxy
    participant AG as agent_gateway
    participant Agent as deepagents
    participant SL as FilteredSkillsMiddleware
    participant SB as LocalCommandSandbox
    participant EX as execd plus proot

    User->>GW: POST /api/chat 或 /api/partner/chat
    GW->>AG: 转发
    AG->>AG: 解析 user_id / owned_skills / thread_id
    AG->>AG: Partner 则写入 req.json
    AG->>Agent: stream（configurable + request scope）
    Agent->>SL: 按 owned_skills 加载 SKILL.md 元数据
    SL-->>Agent: 技能列表进入 system prompt
    Agent->>Agent: 模型规划；必要时 read_file SKILL.md
    Agent->>SB: execute(command, user_id, visible_skills)
    SB->>EX: ensure 用户目录；proot 包装；POST /command
    EX-->>SB: stdout / stderr / exit_code
    SB-->>Agent: 工具结果
    Agent-->>AG: 流式 token / tool 事件
    AG-->>User: SSE
```

### 状态

Chat 层：请求进行中 → SSE `done` / `error`。没有 `queued → waking → ready` 的沙箱唤醒状态机；execd 假定常驻。冷启动延迟来自 execd/compose，而不是 per-user Pod。

## 安全设计

### 原则

- 模型不能调用 K8s API（当前也没有 K8s 客户端）。
- 模型不能看到其他用户 `/workspace` 或其他用户技能私有目录。
- 敏感 token 不进入 prompt。
- 平台技能目录对执行沙箱只读。

### 控制点

1. **技能 listing**：仅 `owned_skills` 进入 prompt。
2. **文件工具 ACL**：`skill_access` 限制 `/app/skills` 下 ls/read/glob/grep。
3. **proot 白名单**：execute 只 bind `visible_skills`。
4. **用户目录**：只 bind 当前 `user_id`。
5. **输出防护**：`output_guard` / `guarded_filesystem` 抑制 base64 与二进制进模型。
6. **API Token**：可选保护 `/api/*` 与 `/files`，降低沙箱内回打网关的风险。
7. **审计**：请求 debug 日志、流式日志、checkpoint。

尚未落地：按技能过滤 env、`req.json` 内核只读（K8s）、产物路径白名单。JWT / 权益 / 购买 / 意图推荐不在本仓库。

## 观测与运维

已有：SSE 事件、`stream_log` / `prompt_log`、gateway 观测与 drain、checkpoint PG 耗时日志、token 用量。

初稿中的 `exec_wake_latency_ms` 等指标适用于 per-user 唤醒，放到规模化沙箱设计中实现。

建议继续区分：

- 网关排队 / 缓冲（gateway Redis 队列）
- Agent 推理与工具时间（`ToolTimeFooterMiddleware`）
- execd 命令耗时

## 定时任务扩展

若需要定时跑技能：不要把 cron 放进 execd 容器（共享实例会重启；未来 per-user Pod 还会被缩容）。由平台保存任务定义，到点调用现有 Chat/内部执行入口，并带上 `user_id` 与技能列表。规模化模式下先 ensure 沙箱再执行，见 [scaled-sandbox-design.md](./scaled-sandbox-design.md)。

## 实施阶段（与路线图对齐）

| 阶段 | 本文档对应 |
|------|------------|
| Phase 0–2 | 本文描述的共享沙箱编排，已大部分落地 |
| Phase 3 | [scaled-sandbox-design.md](./scaled-sandbox-design.md) |
| Phase 4 | 技能市场闭环、静态扫描、ModelRouter 等，见路线图 |

## 结论

当前 Exec Orchestrator 的职责边界是：

- **Gateway** 负责协议与流式输出，不负责创建容器。
- **deepagents** 负责决策与 `execute`。
- **Skill 中间件** 负责按请求加载 `SKILL.md`。
- **LocalCommandSandbox + execd + proot** 负责在共享实例上给出每用户视图。
- **Checkpointer** 负责多轮会话。

K8s 唤醒、per-user Pod、ensure API 与只读 `req.json` 卷属于规模化沙箱，不作为本仓库当前默认运行时。
