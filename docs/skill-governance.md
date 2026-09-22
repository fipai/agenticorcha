# Skill 治理说明

本项目对 Skill 的处理分为两层：**发现（读文档）** 与 **执行（跑命令）**。二者可以独立配置，从而实现「Agent 知道哪些 Skill」与「沙盒里实际能访问哪些 Skill」的分离。

## 两层模型

| 层级 | 职责 | 实现位置 | 默认路径 |
|------|------|----------|----------|
| listing | 拼 system prompt 的技能表（name/description） | 按请求 `owned_skills` 读 `SKILL.md`（不实现 Redis meta） | 默认不启沙箱（宿主机 `skills/`） |
| 发现（全文） | 模型 `read_file` 读 `SKILL.md` | 沙箱 backend 读技能卷 | `/app/skills/` |
| 执行层 | `execute` 跑命令 | `local_command_sandbox.py`（proot） | 容器内 `/app/skills/` |

**listing** 与 **read_file/execute** 分离：拼 prompt 按 `owned_skills` 读 `SKILL.md` 元数据（默认宿主机目录，不启沙箱）；读全文与执行才走沙箱。**不实现 Redis 技能 meta。** 执行层 proot：未列入 `visible_skills` 的目录不可见。

**Phase 1（已实现）**：在技能 bind 之外，proot 绑定当前用户 `/var/node/users/{user_id}/files` → `/workspace`、`/var/node/tmp/{user_id}` → `/tmp`，并隐藏其他用户目录（见 [project-roadmap.md](./project-roadmap.md)、[agent-exec-orchestrator-design.md](./agent-exec-orchestrator-design.md)）。

与路线图职责边界一致：

- 技能**制品**当前为 compose 卷 `/app/skills/`；**Ceph 与 K8s 一起**在 Phase 3。
- **system prompt listing** 按请求 `owned_skills` 读 `SKILL.md`。
- `owned_skills` 决定注入哪些技能；`selected_skills` 为用户指定（Partner 通常 1 个）；意图识别与推荐 skill 在前置服务。

```
技能卷  ──挂载──►  容器 /app/skills/   （当前: ./skills volume；Phase 3: Ceph）

拼 prompt:  owned_skills → SKILL.md 元数据  （不启沙箱）

read_file:  /app/skills/...  ──沙箱──►  同路径

execute:    proot 白名单 visible_skills  ──►  /app/skills/{name}/
```

运行时请求上下文 `req.json` 的只读注入（K8s 目标态，与 proot 正交）见 [request-context-readonly.md](./request-context-readonly.md)、[scaled-sandbox-design.md](./scaled-sandbox-design.md)。

## 平台技能制品只读（执行沙箱 vs 部署沙箱）

proot 的 `-b` 绑定**不支持**只读（见 [request-context-readonly.md](./request-context-readonly.md) §3.4），因此平台技能目录 `/app/skills` 的不可篡改须靠 **卷挂载** 分离读写：

| 角色 | 服务 | `/app/skills` 挂载 | 用途 |
|------|------|-------------------|------|
| 执行 | 主 `execd` | **只读** | Agent `execute`、`read_file`、`ls` |
| 部署 | `execd-skills-deploy` | **可写** | 控制面 `POST /files` 下发平台技能 |

两服务共享宿主机 `skills/` 目录（POC）或 Ceph 制品卷（目标态）。网关按 `SANDBOX_SKILLS_DEPLOY_PATH_PREFIXES`（默认 `/app/skills`，可扩展）路由到部署 execd；`/var/node/users/.../files/skills/...` 仍走主 execd（用户卷可写）。

设置 `SANDBOX_SKILLS_READONLY=1` 时，Agent 文件工具的 `write`/`edit` 会先探测目标沙箱里 `/app/skills` 是否可写：只读则直接拒绝，可写（如 `execd-skills-deploy`）则放行。内核 RO 挂载仍是第二道防线。

```
POST /files  path 匹配 skills-deploy 前缀  ──► execd-skills-deploy (rw)
POST /files  path=/var/node/users/...       ──► execd (rw users 卷)
Agent execute/read_file                      ──► execd (/app/skills ro)
```

## 执行层：proot 如何隐藏 / 暴露 Skill

启用 `enable_proot=True` 后，每条 `execute` 命令会被包进固定模板（见 `wrap_command_in_proot`）：

1. **环境前缀**：`env -u LD_PRELOAD`，`HOME=/workspace`，`TMPDIR=/tmp`（分别 bind 自 `/var/node/users/{uid}/files` 与 `/var/node/tmp/{uid}`）。
2. **基础绑定**：`-r /`，透传 `/dev`、`/sys`、`/tmp`，但用空目录覆盖 `/proc`（默认 `-b /var/empty/proc:/proc`），避免用户命令读取宿主进程 argv。
3. **Skill 治理（核心）**：
   - 用**独立**空目录 hide：`-b /var/empty/skills:/app/skills`。
   - 再按白名单挂回：`-b /app/skills/<name>:/app/skills/<name>`。
   - hide 源必须与 `users`/`tmp` 分开（勿三处共用同一个 `/var/empty`），否则 skill 名会泄漏到 `/var/node/users`。
4. **用户目录**：`-b /var/empty/users:/var/node/users`、`-b /var/empty/tmp:/var/node/tmp`，再 bind 当前用户至 `/workspace` 与 `/tmp`（勿用 empty 盖住整棵 `/var/node`）。
5. **用户命令**：经 `/bin/sh -lc '...'` 执行（支持 `cd`、`&&`、管道等 shell 语法）。

示例：白名单为 `["fast-search"]`、用户 `alice` 时，绑定片段等价于：

```text
-b /var/empty/users:/var/node/users
-b /var/node/users/alice/files:/workspace
-b /var/empty/tmp:/var/node/tmp
-b /var/node/tmp/alice:/tmp
-b /var/empty/skills:/app/skills
-b /app/skills/fast-search:/app/skills/fast-search
```

部署时在 `./empty/` 下准备 `skills/`、`users/`、`tmp/` 三个空目录（compose 挂载为 `/var/empty/...`）。

## 配置方式

### 1. 环境变量（推荐用于部署）

```bash
export SANDBOX_ENABLE_PROOT=1
export SANDBOX_VISIBLE_SKILLS=fast-search,generate-charts-skills
```

由 `agent_factory.create_sandbox_backend()` 读取并传给 `LocalCommandSandbox`。

按用户 `owned_skills` 创建 agent 时，`FilteredSkillsMiddleware` 仅下载对应目录的 `SKILL.md` 元数据（不 `ls` 全量 `skills/`），与 proot `visible_skills` 对齐。

### 2. 代码（实例级，长期生效）

```python
from local_command_sandbox import LocalCommandSandbox

sandbox = LocalCommandSandbox(
    enable_proot=True,
    visible_skills=["fast-search"],
)
sandbox.execute("ls /app/skills")
```

运行中可更新白名单：

```python
# Per-request (preferred): agent_request_scope(..., selected_skills=[...]) in agent_stream
# Legacy instance field: sandbox.set_visible_skills([...])  # deprecated for concurrent use
```

### 3. 单次调用覆盖

```python
sandbox.execute(
    "python /app/skills/fast-search/run.py",
    visible_skills=["fast-search"],  # 仅本次生效
)
```

## 路径约定

| 用途 | 路径 |
|------|------|
| 当前技能制品（compose 卷） | `<项目根>/skills/<skill-name>/` → 容器 `/app/skills/<skill-name>/` |
| 模型 read_file / execute | `/app/skills/<skill-name>/...` |
| Phase 3 Ceph 技能盘 | `/skills-repo/<skill-name>/` 挂到 Pod `/app/skills/` |

`visible_skills` 填的是 **skill 文件夹名**（如 `fast-search`），不是完整路径。名称不能包含 `/`、`:` 或空格。

## 前置条件

- 用户卷：`./users` → `/var/node/users`，每用户仅 `mkdir -p .../{uid}/files`。
- 临时卷：`./tmp` → `/var/node/tmp`，每用户仅 `mkdir -p .../{uid}`（proot 绑定为 Agent 可见的 `/tmp`）。
- 空目录：`./empty/skills|users|tmp|proc` → `/var/empty/skills|users|tmp|proc`（四者分开，勿共用同一 inode）。
- execd 以 **`user: 1000:1000`**（镜像内 `node`）运行；不在请求中创建 hide mount 目录。
- 技能 proot 仍可用 `SANDBOX_HIDE_MOUNT`（默认 `/var/empty`）盖住 `/app/skills`，由镜像/部署提供，不由 orchestrator `mkdir`。

## 与 Agent 工厂的配合

`create_sandbox_agent()` / `create_sandbox_backend()` 支持：

- `enable_proot`：是否启用 proot 包装（默认读 `SANDBOX_ENABLE_PROOT`，未设置时开启）。
- `visible_skills`：默认暴露的 skill 列表（默认读 `SANDBOX_VISIBLE_SKILLS`）。

发现层仍通过 `skills=[/skills/]` 注册，并应按 **`owned_skills`** 过滤元数据（目标态）；执行层由 **`visible_skills`** 控制 proot。业务侧应保证：`owned_skills` 为注入列表，`visible_skills` 为执行白名单，且 `selected_skills ⊆ owned_skills`。

## 相关文件

| 文件 | 说明 |
|------|------|
| `local_command_sandbox.py` | proot 模板、`wrap_command_in_proot`、`build_proot_skill_bind_args` |
| `agent_factory.py` | 环境变量与 sandbox 创建 |
| `skill_catalog.py` | 宿主机 skill 发现 |
| `test_proot_wrap.py` | 包装逻辑单元测试 |
| `docker-compose.yml` | 主 execd（skills ro）+ execd-skills-deploy（skills rw） |

## 按技能元数据控制挂载与环境变量（TODO）

现状：Agent 侧 `SANDBOX_PASSTHROUGH_ENV_NAMES`（如 `DATAHUB_QUERY_URL`、`X_OPEN_RETRIEVE_API_KEY`）会经 `resolve_sandbox_envs` **全量**注入每次 `/command` 的 `envs`；proot 仅按 `visible_skills` 控制技能目录可见性。密钥与额外挂载尚未按「当前执行的技能」收窄。

目标：用技能元数据声明本技能需要什么，执行时只暴露声明项。

| 维度 | 元数据字段（草案） | 行为 |
|------|-------------------|------|
| 环境变量 | `required_env_keys` / `env`（`SKILL.md` frontmatter 或 `manifest.json`） | 从 Agent 透传全集中按技能过滤后写入本次 `envs`；未声明的 key 不进入沙盒 |
| 文件挂载 | `mounts` / `binds`（路径、只读标记） | 在 `visible_skills` 之外按声明追加 proot `-b`；未声明路径不可见 |
| 技能目录 | 现有 `visible_skills` | 保持：仅白名单技能目录 bind 到 `/app/skills/{name}` |

实现落点（建议）：

1. 解析技能元数据 → 得到 `env_keys` 与 `extra_binds`。
2. `resolve_sandbox_envs`（或 execute 前一层）按当前 skill 过滤 passthrough。
3. `wrap_command_in_proot` / `build_proot_*_bind_args` 合并技能声明挂载。
4. 与 [project-roadmap.md](./project-roadmap.md) Phase 2 余量「按技能过滤 env」对齐；规模化阶段的 `required_env_keys` 见 [scaled-sandbox-design.md](./scaled-sandbox-design.md)。

## 调试

本地可用 curl 对比（需 execd 已启动）：

```bash
# 未启用 proot 包装时，由 LocalCommandSandbox 直接发原始 command
# 启用后，等价于带 env + proot + visible_skills 的完整命令

curl -H "Content-Type: application/json" \
  --data-binary '{"command":"ls /app/skills"}' \
  http://localhost:44772/command
```

开启 `enable_proot` 且 `visible_skills=["fast-search"]` 时，`ls /app/skills` 应只输出 `fast-search`。
