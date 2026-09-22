# 规模化沙箱设计（Phase 3）

## 概述

本文档描述 **per-user / per-tenant 沙箱** 的目标架构：在现有 Exec Orchestrator（共享 execd + proot）之上，增加 Kubernetes 侧的实例路由、0→1 唤醒与只读运行时注入。

当前仓库默认运行时仍是 **单 execd + 每请求 proot**，见 [agent-exec-orchestrator-design.md](./agent-exec-orchestrator-design.md)。本文不改变 Chat / Partner / `configurable` 契约，只替换沙箱后端，并引入 **Ceph（或等价）技能盘** 挂到 per-user Pod。

相关文档：[request-context-readonly.md](./request-context-readonly.md)、[project-roadmap.md](./project-roadmap.md)、[saas-agent-platform-design.md](./saas-agent-platform-design.md)。

## 为何拆分

共享沙箱适合私有化与小规模 SaaS：资源占用低，Orchestrator 无用户级 Pod 状态。当需要进程级隔离、独立配额、或 `req.json` 内核只读挂载时，再切换 `sandbox.mode=per_user`。

## 架构图

```mermaid
flowchart TD
    U[用户] --> EO[Exec Orchestrator]
    RESP[SSE 最终响应] --> U

    subgraph M3[执行编排层 已实现]
        EO[agent_gateway / deepagents]
        SL[技能加载]
        EO --> SL
    end

    subgraph M4[K8s 沙盒接入层 目标态]
        GW[K8s 沙盒网关 会话路由]
        MAP[用户标识到服务映射]
        WAKE[创建 / 唤醒沙盒]
        GW --> MAP
        GW --> WAKE
    end

    subgraph M5[用户沙盒执行层 目标态]
        SVC[用户专属 Service]
        POD[沙盒 Pod]
        EX[execd 命令运行器]
        SD[挂载的技能脚本]
        ART[stdout / stderr / 产物]
        SVC --> POD
        POD --> EX
        EX --> SD
        SD --> ART
    end

    EO --> GW
    WAKE --> SVC
    ART --> RESP
```

**三层分工（规模化模式）**：

- **执行编排层**：与现网相同——选技能、`execute`、收集日志。不直接调 K8s API。
- **K8s 沙盒接入层**：按 `user_id` 找到或拉起专属工作间；闲置可缩到 0。
- **用户沙盒执行层**：每用户独立 execd；命令语义仍是 `POST /command`。

## 设计目标

- 复用现有（或将建设的）K8s 沙盒网关的 `userId -> Service/Pod` 路由、0→1 唤醒，而不是把状态塞进 Ingress 规则。
- Agent 与 API 契约不变：仍传 `configurable.user_id`、`owned_skills`；仅 `LocalCommandSandbox` 的 `base_url` 改为该用户的 service URL。
- 业务 token、`req.json` 在执行层 / 控制面注入，不进模型上下文。
- `req.json` 用 K8s `readOnly` 卷达到防篡改（proot 无只读 bind），见 [request-context-readonly.md](./request-context-readonly.md)。

### 非目标

- 不把 Orchestrator 做成新的通用七层网关。
- 不让模型获得 K8s 控制面权限。
- 第一期仍以 `command` 执行为主，不把 notebook 当成唯一执行面。

## 配置切换

建议统一配置（**尚未在代码中落地**；`SANDBOX_MODE` 仅出现在 proot 隐藏环境变量列表中）：

```yaml
sandbox:
  mode: shared          # shared | per_user
  # shared: 当前实现，单 execd URL，proot 带 user_id
  # per_user: 本文，按 user_id 路由不同沙箱 URL / K8s Pod

  shared:
    base_url: http://execd:44772
    users_root: /var/node/users
    skills_root: /app/skills
    enable_proot: true

  per_user:
    gateway_url: http://k8s-sandbox-gateway.internal
    idle_ttl_seconds: 900
```

代码侧：`LocalCommandSandbox` / 工厂根据 `configurable.user_id` 与 `mode` 选择——shared 只改 proot bind；per_user 先 `ensure` 再把 `base_url` 换成该用户 service。

与 Phase 1 共存：同一套 `owned_skills` / `execute`；仅沙箱后端实现切换。per-user Pod 内仍可保留 proot 技能白名单，或因进程已隔离而简化 bind。

## 关键组件

### 1. K8s Sandbox Gateway / Session Router

现有（或将对接的）网关作为实例生命周期与路由控制面：

- `userId -> Service` 映射查询。
- 实例不存在时创建 Deployment/StatefulSet 与 Service。
- 缩到 0 时恢复到 1，等待 Pod Ready 再转发。
- 向 Orchestrator 返回内部地址、可用状态和可选访问令牌。

### 2. Orchestrator 适配

在现有 `execute` 路径上增加：

1. 校验 `user_id`（服务端注入，禁止客户端伪造；规模化阶段应配合 JWT）。
2. 调用 ensure/wake，拿到 `service_url`。
3. 本次 `/command` 打到该 URL（仍可带 proot `visible_skills`）。
4. 长任务期间 heartbeat，避免空闲回收。
5. 收集 stdout/stderr；Chat SSE 语义不变。

可选：对部分技能按 `manifest.json` 校验入口与 `args`（当前共享沙箱主路径不强制 manifest）。

### 3. Sandbox Pod 内执行器

与现网相同：execd `POST /command`、日志流、产物在用户工作区。notebook/代码解释器若引入，作为额外后端，不替换 command 抽象。

## 关键数据模型

### Run 任务对象（目标态，可选）

若唤醒耗时需要可观测，可在 Orchestrator 内增加 run 记录（不必先暴露为公开 REST）：

```json
{
  "run_id": "run_20260507_xxx",
  "user_id": "u_123",
  "skill_name": "sales-analysis",
  "status": "waking",
  "sandbox_id": "sbx_u_123",
  "sandbox_service": "exec-u-123-svc",
  "started_at": "2026-05-07T18:00:00Z",
  "timeout_seconds": 300
}
```

Chat 流仍以 SSE 为主；`run_id` 可用于内部追踪冷启动。

### Skill Manifest（可选约束）

宿主专用，不交给模型编辑。用于规模化阶段的入口白名单与产物路径，而非替换 `SKILL.md`。

```json
{
  "name": "sales-analysis",
  "version": "1.0.0",
  "entrypoint": "run.py",
  "runtime": "python",
  "default_timeout_seconds": 300,
  "sandbox_profile": "python-analytics",
  "allowed_args_schema": {
    "type": "object",
    "properties": {
      "start_date": { "type": "string" },
      "end_date": { "type": "string" }
    },
    "required": ["start_date", "end_date"]
  },
  "required_env_keys": ["BIZ_TOKEN"],
  "artifact_paths": [
    "/workspace/output/report.csv"
  ]
}
```

## 内部 API（目标态）

### 确保 sandbox 可用

`POST /internal/sandboxes/ensure`

```json
{
  "user_id": "u_123",
  "sandbox_profile": "python-analytics",
  "idle_ttl_seconds": 900
}
```

```json
{
  "sandbox_id": "sbx_u_123",
  "status": "ready",
  "service_name": "exec-u-123-svc",
  "service_url": "http://exec-u-123-svc.default.svc.cluster.local:8080"
}
```

### 心跳与释放

- `POST /internal/sandboxes/{sandbox_id}/heartbeat` — 长任务期间避免被空闲回收。
- `POST /internal/sandboxes/{sandbox_id}/release` — 结束后更新活跃时间或按策略回收。

### 可选：对编排层的 run API

若需要与 Chat 解耦的异步执行：

- `POST /v1/exec/runs` — 创建任务
- `GET /v1/exec/runs/{run_id}` — 状态
- `GET /v1/exec/runs/{run_id}/stream` — SSE（`waking` / stdout / complete）
- `GET /v1/exec/runs/{run_id}/artifacts` — 产物列表

默认 Chat 路径可以不经过这些 API，只在内部调用 ensure + `/command`。

## 时序

```mermaid
sequenceDiagram
    participant User as 用户
    participant Agent as Exec Orchestrator
    participant GW as K8s Gateway
    participant SVC as Sandbox Service
    participant POD as Sandbox Executor

    User->>Agent: Chat / Partner 请求
    Agent->>Agent: 校验 user_id / owned_skills
    Agent->>GW: ensure(user_id, sandbox_profile)

    alt sandbox 已存在且可用
        GW-->>Agent: ready + service_url
    else sandbox 不存在或已缩到 0
        GW->>GW: 创建或唤醒实例
        GW->>GW: 等待 Pod Ready
        GW-->>Agent: ready + service_url
    end

    Agent->>SVC: POST /command（可选 proot）
    SVC->>POD: 执行命令
    POD-->>SVC: stdout / stderr / artifacts
    SVC-->>Agent: 执行结果流
    Agent-->>User: SSE
```

### 状态机（唤醒可观测时）

```text
queued
  -> waking
  -> ready
  -> running
  -> succeeded | failed | killed | timed_out
```

`queued -> waking` 过长说明瓶颈在冷启动（现网曾观察到约 30 秒级）。共享沙箱模式没有 `waking`。

## Kubernetes 资源建议

继续用「每用户一个稳定 Service」，不要直连 Pod IP。

最小组合：

- 对外统一入口仍用现有 Gateway/Ingress。
- Session Router / Scheduler：`userId` 映射与唤醒。
- 每用户 Service，例如 `exec-u-123-svc`。
- 每用户 Deployment 或 StatefulSet。
- 可选 PVC：技能目录（**Ceph 或等价共享制品盘**，全平台一份挂到 `/app/skills/`）、工作目录、产物。
- `req.json`：独立 `readOnly` 卷挂到 `/tmp/runtime/requests`。

若每用户长期单实例且缩到 0 后仍要挂回同一块卷，Deployment + 固定 PVC 通常够用；需要更强稳定身份时再上 StatefulSet。

## 安全设计

- 模型不能直接控制 K8s API。
- 敏感 token 不进 prompt；`req.json` 由控制面注入且卷只读。
- 技能执行可见性仍可用 `visible_skills`；进程隔离后可评估是否简化 proot。
- 审计：`user_id`、技能名、命令摘要、退出码、唤醒耗时。

## 观测

规模化模式至少增加：

- `exec_runs_total` / `exec_runs_active`
- `exec_wake_latency_ms` / `sandbox_wake_failures_total`
- `exec_runtime_ms` / `exec_failures_total`
- `artifact_upload_bytes_total`

日志拆三段：`queue_wait_ms`、`sandbox_wake_ms`、`script_exec_ms`。

## 定时任务

cron 不要放在可能被缩容的用户 Pod 内。平台集中存任务定义，到点由 Orchestrator ensure sandbox 再执行。

## 实施建议

1. 落地 `SANDBOX_MODE=shared|per_user` 工厂分支；per_user 先 stub 到 ensure API。
2. 对接 K8s 网关 ensure / heartbeat / release。
3. 挂载 Ceph（或等价）技能盘到 Pod `/app/skills/`。
4. `req.json` 改为只读卷；禁止沙箱 uid 改写。
5. 指标与 `waking` 状态，定位冷启动。
6. 热池或更轻量运行时（可选）降低 0→1 延迟。

## 结论

规模化沙箱的关键是：编排层保持现有 Chat/`execute` 语义，K8s 网关只负责「目标实例可访问」，Pod 内仍用 execd 跑命令。与共享 proot 模式通过配置切换，而不是再做一套 Agent。
