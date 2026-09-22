# agenticorcha 项目交接文档

本文面向接手本仓库的同事。目标是让你在不依赖原作者口述的情况下，能部署、排查、改代码，并知道哪些事不该在本仓库做。

接口字段、环境变量清单以 [README.md](../README.md) 为准；阶段规划以 [project-roadmap.md](./project-roadmap.md) 为准。本文补充职责边界、目录约定、运维踩坑与未完成项。

**文档日期**：2026-08-14。当时 Phase 0–2 已完成；Phase 3（K8s per-user 沙箱）未开始。Phase 4 的「简单静态扫描」曾提前用 `execute_managed.py` 落地，后因性能关闭，完整静态扫描仍未开始。

---

## 1. 一句话定位

本仓库是 **Agent 执行编排层**（产品侧常称「AgenticOrcha」网关）：

- 对外提供 HTTP / SSE 对话（演示 `POST /api/chat`、前置服务 `POST /api/partner/chat`）。
- 用 **deepagents + LangGraph** 做推理与 toolcall。
- 命令在 **execd + proot** 共享沙箱里执行，按请求绑定用户工作区与技能白名单。
- **不负责** JWT 鉴权、权益、购买、意图识别、技能推荐；这些由 Partner 前置服务完成后经接口传入。

仓库名拼写是 `agenticorcha`（orchestrator 少了 r），历史原因，不要改目录名。

---

## 2. 职责边界（非常重要）

| 谁 | 做什么 | 不做什么 |
|----|--------|----------|
| **Partner 前置服务** | JWT 鉴权、解析 user / 企业、权益表、购买、owned 技能列表、意图识别、推荐 skill、技能市场审核 | 不跑 Agent、不调 execd |
| **本仓库** | Chat / Partner SSE、技能 listing 与执行、proot 隔离、文件下发、会话 Checkpointer、优雅重启 | 不解析用户 JWT；不实现推荐中间件；Redis 只做 gateway 请求缓冲，不做技能 meta |
| **execd / proot**（`opensandbox/`，git 忽略） | `POST /command` 跑命令；proot bind 用户目录与技能 | 不感知业务身份 |
| **技能制品** | `SKILL.md` + 脚本 / 二进制；模型按说明书 `execute` | 宿主不根据 `manifest.json` 拼业务命令行 |

生产流量路径：

```text
用户 / 前端
  -> Partner 前置（鉴权、权益、推荐）
    -> gateway:8080 (gateway_proxy)
      -> agent:8080 (agent_gateway)
        -> deepagents
          -> LocalCommandSandbox
            -> execd POST /command + proot
```

本仓库 Redis **只**用于 gateway 重启时缓冲 HTTP/SSE 请求，不要往里面塞技能元数据。

---

## 3. 当前阶段与下一步

详见 [project-roadmap.md](./project-roadmap.md)。

| 阶段 | 内容 | 状态 |
|------|------|------|
| Phase 0 | 单沙箱 POC | 已完成 |
| Phase 1 | 单沙箱 + proot 多租户；演示网关 | 已完成 |
| Phase 2 | Partner 对接、SSE、SQLite/PG Checkpointer | 已完成 |
| Phase 3 | `SANDBOX_MODE=per_user`、K8s 沙箱、Ceph 技能盘、`req.json` 只读卷 | **未开始**（当前私有化部署不需要） |
| Phase 4 | 静态扫描、可观测/限流增强等 | 简单静态扫描曾提前做，后因性能关闭；完整能力未开始 |

**现网结论与容易误判的条目：**

1. **两用户 proot 隔离**：行为已用手动测试验证（并发 `ls` 看不见对方 `/workspace`）。`test/test_proot_wrap.py` 只覆盖包装逻辑单测，自动化集成脚本尚未补上，**不是功能缺口**。
2. **`execute_managed.py`（提前做的简单静态扫描）**：Phase 4 静态扫描的简化版，在 Agent 侧用额外 Python 进程包装每次 `execute`（大输出落盘摘要、拦截异常 stdout 等）。上线后因**每条命令多一个 Python 子进程**，性能不可接受，现网用 `SANDBOX_EXECUTE_MANAGED=0` **关闭**。代码仍保留；compose 未设环境变量时默认仍是 `1`，私有化部署请显式关掉。若以后要重新启用扫描，应下沉到 execd，而不是再在 Agent 侧包一层，见 [execute-managed-execd.md](./execute-managed-execd.md)。
3. **按技能 `required_env_keys` 过滤透传 env**：路线图里仍有 TODO，**现网不需要做**。Partner 接口传入的 skill 已通过 owned / proot 白名单隔离；后台与演示测试也不要求把 `SANDBOX_PASSTHROUGH_ENV_NAMES` 再按技能收窄。现状是这些 env 非空时会进入每次 `/command`。
4. **`SANDBOX_MODE=shared|per_user` 工厂**：代码未实现，运行时固定 shared。这是 Phase 3 K8s 多沙箱的开关，**当前私有化部署不需要实现**。

**Checkpointer 铁律**：SQLite 是长期保留后端，禁止用 PostgreSQL「整体替换」后删掉 SQLite 路径。用 `AGENT_CHECKPOINT_BACKEND` 切换。见 `session_checkpointer.py` 模块注释与路线图「会话 Checkpointer 演进策略」。

阅读 [saas-agent-platform-design.md](./saas-agent-platform-design.md) 时：**§0 的 POC 对照表已过时**（例如「owned_skills 过滤待实现」实际已做）。以路线图与本文为准；该文档后半仍描述 SaaS **目标态**，未标注「已实现」的章节不要当现网。

---

## 4. 运行时架构

### 4.1 Docker Compose 拓扑（默认生产/联调形态）

`docker/docker-compose.yml` 五个服务：

```text
Client
  -> gateway (gateway_proxy:app, 对外 8080)
       |-- redis:6379（重启缓冲队列）
       |-- docker.sock（重启容器 agenticorcha_agent）
       -> agent (agent_gateway:app, 内部 8080, 容器名 agenticorcha_agent)
            -> execd:44772          （/app/skills 只读；用户卷可写）
            -> execd-skills-deploy  （/app/skills 可写；仅 POST /files 平台技能）
```

- 对外永远打 **gateway:8080**，不要把 agent 端口映射出去（compose 里 agent 只有 `expose`）。
- 本地只调 Agent、不测优雅重启时，可以直接 `uvicorn agent_gateway:app --port 8080`。
- 沙箱镜像：`agenticorcha-sandbox:3.13`，由 `docker/build-sandbox-image.sh` 构建。镜像只装系统库（中文字体、Pango 等）；Python 包在挂载的 `python-lib/` venv。
- execd 启动参数 `--graceful-shutdown-timeout=0s` 是刻意的：默认 1s 会导致每次 execute 空等约 1 秒。

### 4.2 一次对话怎么走

```text
POST /api/chat 或 /api/partner/chat
  -> 解析 user_id / owned_skills / selected_skills / thread_id
  -> Partner：写入沙箱 /tmp/runtime/requests/req.json
  -> agent_request_scope（ContextVar，并发互不覆盖）
  -> stream_agent
       FilteredSkillsMiddleware：按 owned_skills 读 SKILL.md 元数据进 prompt
       模型 read_file SKILL.md 全文
       execute -> proot 只 bind 当前用户 + visible_skills（= owned_skills）
  -> SSE 回客户端
```

没有独立的 `run_id` / `exec_skill` 任务 API。一次用户消息 = 一次 LangGraph 调用。

### 4.3 沙箱路径约定（必须记住）

| 宿主机 / 容器真实路径 | Agent 可见路径 | 说明 |
|----------------------|----------------|------|
| `docker/users/{uid}/files` → `/var/node/users/{uid}/files` | `/workspace` | 用户工作区，`HOME` |
| `docker/tmp/{uid}` → `/var/node/tmp/{uid}` | `/tmp` | 用户 tmp，`TMPDIR` |
| 仓库 `skills/` → `/app/skills` | `/app/skills/{name}` | 平台技能；主 execd **只读** |
| `docker/empty/{skills,users,tmp,proc}` | 用于 proot hide | **四个空目录必须分开**，勿共用同一 inode |

proot 每次 execute 等价于：

```text
-b /var/empty/users:/var/node/users
-b /var/node/users/{uid}/files:/workspace
-b /var/empty/tmp:/var/node/tmp
-b /var/node/tmp/{uid}:/tmp
-b /var/empty/skills:/app/skills
-b /app/skills/{skill}:/app/skills/{skill}   # 每个 owned skill
-b /var/empty/proc:/proc                     # 防止读 execd 启动参数
```

proot **没有**只读 bind。平台技能不可写靠主 execd 的 volume `:ro`，不靠 proot。

首次 execute 会经 execd `mkdir -p` 创建该用户的 `files` 与 `tmp`。execd 以 `user: 1000:1000` 运行。

### 4.4 双 execd 与 POST /files

- Agent 的 `execute` / `read_file` / `ls` → **主 execd**（skills 只读）。
- `POST /files` 且 path 匹配 `SANDBOX_SKILLS_DEPLOY_PATH_PREFIXES`（默认 `/app/skills`）→ **execd-skills-deploy**（skills 可写）。
- 用户私有路径（如 `/var/node/users/...`、`/workspace/...`）仍走主 execd。
- `SANDBOX_SKILLS_READONLY=1` 时，Agent 写 `/app/skills` 会先探测挂载是否可写，只读则直接拒绝。

---

## 5. 仓库目录与关键模块

### 5.1 根目录（编排层 Python）

入口与协议：

| 文件 | 职责 |
|------|------|
| `agent_gateway.py` | Agent HTTP：Chat / Partner / files / 演示 API / drain |
| `gateway_proxy.py` | 前置 gateway：转发、Redis 缓冲、Docker 重启 agent |
| `graceful_shutdown.py` | agent 进程内 drain 计数 |
| `partner_request.py` | Partner 请求体 → 内部字段；构建 `req.json` |
| `partner_sse.py` | 内部 SSE → Partner `start/generating/caption/end` |
| `partner_sandbox.py` | 把 `req.json` 写入沙箱 |
| `file_deploy.py` | `POST /files` 文本 / tar 解压 / MD5 |
| `aicore_channel.py` | Partner `model_type=2` 时动态注入 AICore token/headers |

Agent 编排：

| 文件 | 职责 |
|------|------|
| `agent_factory.py` | `create_deep_agent`、按 `model_id` 缓存、沙箱 backend、透传 env |
| `agent_stream.py` | 流式跑图、注入 request scope、压缩、token 统计 |
| `agent_identity.py` | 中文系统人设；`AGENT_IDENTITY_NAME`（compose 默认「AgenticOrcha」） |
| `filtered_skills_middleware.py` | 按 owned_skills 注入技能列表 |
| `system_prompt_middleware.py` | 路径策略、语言、身份 |
| `tool_description_middleware.py` | 工具中文说明 |
| `tool_time_footer_middleware.py` | read_file 时间脚注；剥离 vLLM 不支持的 `type:file` 块 |
| `skill_access.py` | 每请求 ContextVar：`user_id` / owned / selected / 私有技能 owner |
| `skill_selection.py` | 校验 owned/selected；去掉系统技能 `0_` 前缀 |
| `skill_paths.py` | 逻辑名 ↔ 磁盘目录（私有技能 `{owner_id}_{name}`） |
| `skill_catalog.py` | 宿主机 `skills/` 发现 SKILL.md |
| `model_config.py` | `config/models.json` |
| `user_registry.py` | 演示模式 `config/users.json` |
| `gateway_config.py` | `AGENTICORCHA_STATELESS_USERS` |
| `session_checkpointer.py` | memory / sqlite / postgres 工厂 |
| `session_history.py` | 会话列表、详情、debug fork |
| `local_command_sandbox.py` | execd HTTP、proot 包装、execute_managed、输出截断 |
| `scoped_skill_filesystem.py` | `/app/skills` 文件工具 ACL（compose 默认关闭，listing 走宿主机） |
| `output_guard.py` / `guarded_filesystem.py` | 拦截 base64 / 二进制进模型 |
| `sandbox_scripts/execute_managed.py` | 提前实现的简单静态扫描 / 大输出摘要；现网因性能关闭 |

观测与运维：

| 文件 | 职责 |
|------|------|
| `inbound_request_log.py` | `AGENTICORCHA_DEBUG_REQUEST_LOG=1` 入参落盘 |
| `stream_log.py` / `sse_stream_log.py` / `prompt_log.py` | 流式事件与 prompt 调试 |
| `api_request_log.py` | `AGENT_LOG_API_REQUEST=1` 记录打模型的 HTTP body |
| `checkpoint_pg_logging.py` | PG checkpoint 慢查询日志 |
| `token_usage.py` | token 累加 |
| `gateway_logging.py` | 日志格式 |

### 5.2 被 git 忽略、但部署必需的旁路目录

`.gitignore` 里这些**不会进仓库**，机器上必须另有一份：

| 路径 | 用途 |
|------|------|
| `opensandbox/execd`、`opensandbox/proot` | 二进制，compose 挂进容器 `/bin/execd`、`/bin/proot` |
| `python-lib/` | 沙箱 Python venv（matplotlib、技能脚本依赖、中文字体） |
| `skills/` | **运行时技能盘**（compose 挂到 `/app/skills`） |
| `config/models.json`、`config/users.json` | 真实密钥与演示用户，从 `*.example` 复制 |
| `docker/.env` | compose 密钥 |
| `data/` | SQLite checkpoint、request-debug 日志 |
| `docker/users`、`docker/tmp`、`docker/empty` | 用户卷与 proot hide 空目录 |
| `log/` | 容器内 debug 日志 |

`system_skill/` **在仓库内**，是平台技能的**源码树**。运行时 Agent 读的是 `skills/`（或经 `POST /files` 下发后的同内容）。开发改完技能后，需要同步到 `skills/` 或走 `agent-file-sync` / `POST /files`，否则沙箱里还是旧制品。

### 5.3 技能源码 `system_skill/`

沙箱内路径一律是 `/app/skills/<逻辑名>/...`（注意：目录名经常比 `system_skill/` 下文件夹名短，例如 `fast-search-tool` → 运行时 `fast-search`）。

| 源码目录 | 运行时目录名 | 作用 |
|----------|--------------|------|
| `fast-search-tool` | `fast-search` | Go CLI `web-search`，内网 MCP 千帆搜索。API Key **编译进二进制**（`go build -ldflags "-X main.apiKey=..."`），不要把真实 Key 提交仓库 |
| `upload-tool` | `upload` | Go `upload-bin`，七牛 / MCP 上传产物。Key 同样 ldflags 注入 |
| `skill-request-proxy` | （随技能下发） | Go 代理：从 `req.json` 读 `datasetToken`，给业务 HTTP 加鉴权 |
| `datahub-query` | `datahub-query` | DataHub 语义查询；读 `req.json`；大结果落 CSV 再 upload |
| `open-knowledge-retrieve` | `open-knowledge-retrieve` | 知识库检索；Key 走环境变量 `X_OPEN_RETRIEVE_API_KEY` |
| `generate-charts-skills` | `generate-charts-skills` | matplotlib 画图；必须用 `/python-lib/venv/bin/python` + `chart_runner.py` |
| `ppt-generation` | `ppt-generation` | 生成 PPTX，常配合画图技能 |
| `context-html-report` | `context-html-report` | 上下文 HTML/PDF 报告 |
| `generate-financial-report` | `generate-financial-report` | 融信度报告；`config.yaml` 里是内网业务 URL |
| `skill-creator` | `skill-creator` | 根据 `skill-meta.json` 生成参数绑定式 API 技能 |
| `skill-datahub-creator` | `skill-datahub-creator` | 生成 DataHub 语义查询技能 |
| `agent-file-sync` | `agent-file-sync` | 把本地目录 tar 后 `POST /files` 同步到沙箱 |

技能脚本约定：

- 业务身份从 **`/tmp/runtime/requests/req.json`** 读，不要写进模型 prompt。
- HTTP 4xx/5xx **不要让模型重试**；stderr 打 `[ERROR]`，命令末尾加 `2>&1`。
- 产物写 `/tmp` 或 `/workspace`，禁止写 `/app/skills`。
- 画图中文字体：`/python-lib/venv/fonts/AlibabaPuHuiTi.ttf`。
- 日志与技能输出**不要加表情符号**（Windows 兼容）。

技能创建回调：`SKILL_CREATE_CALLBACK_URL`，status 1/2/3/4。默认生产地址在 `skill_callback.py` 里，compose 可用测试环境覆盖。

### 5.4 其它目录

| 路径 | 说明 |
|------|------|
| `web/` | 演示 / debug 前端（双用户、技能勾选、图片 URL、历史会话） |
| `test/` | unittest，**不是** Python 包（无 `__init__.py`） |
| `scripts/` | checkpoint 迁移 / parent 修复 / 压测 |
| `example/` | 不经过 gateway 的最小 Agent 示例 |
| `config/` | `models.json.example`、`users.json.example` |
| `docker/postgres/` | 独立 PG compose，依赖主 compose 已创建的 `agenticorcha-net` |
| `.cursor/rules/` | Agent 开发约定：venv、unittest discover、tool 同步/异步成对改 |

---

## 6. 本地与 Docker 怎么跑起来

### 6.1 前置

- Python 3.13+，项目 venv 用 **`.venv-cursor`**（不要用 `.venv`，除非用户明确要求）。
- 本机有 Docker。
- `opensandbox/execd`、`opensandbox/proot`、`python-lib/`、`skills/` 已就位。
- LLM：OpenAI 兼容接口，填进 `config/models.json`。

### 6.2 Compose 全栈

```bash
cd docker
cp .env.example .env          # 改 token / 密码 / 回调 URL
./build-sandbox-image.sh
mkdir -p empty/skills empty/users empty/tmp empty/proc
docker compose up -d
```

浏览器：`http://localhost:8080/`。演示登录用户名 compose 固定 `admin`，密码来自 `AGENTICORCHA_WEB_PASSWORD`。

PostgreSQL checkpoint（可选）：

```bash
cd docker && docker compose up -d          # 先有网络
cd docker/postgres && docker compose up -d
# agent 环境：AGENT_CHECKPOINT_BACKEND=postgres
# AGENT_CHECKPOINT_POSTGRES_URL=postgresql://postgres:test123@agenticorcha-postgres:5432/testdb
```

SQLite → PG 迁移：`scripts/migrate_checkpoints_sqlite_to_postgres.py`（先 `--dry-run`）。

### 6.3 只起 Agent（开发）

```bash
source .venv-cursor/bin/activate
pip install -r requirements.txt
export SANDBOX_BASE_URL=http://localhost:44772
export SANDBOX_ACCESS_TOKEN=dev
# 先 docker compose up -d execd execd-skills-deploy
uvicorn agent_gateway:app --host 0.0.0.0 --port 8080
```

### 6.4 测试

必须在**仓库根目录**：

```bash
.venv-cursor/bin/python -m unittest discover -s test
.venv-cursor/bin/python -m unittest discover -s test -p 'test_proot_wrap.py'
```

**禁止** `python -m unittest test.test_proot_wrap`：`test/` 不是包，会和标准库 `test` 冲突。

压测：`scripts/load_test_chat.py`；大 stdout 性能脚本在 `test/run_*_stdout_perf.py`。

改 sandbox / middleware / filesystem 时：**sync 与 async 必须成对改**。线上默认走 `aread` / `aexecute` / `awrap_tool_call`。只改 sync、单测只测 sync，线上仍是旧逻辑。见 `.cursor/rules/tool-sync-async.mdc`。

---

## 7. 配置与密钥

### 7.1 必看环境变量

完整表见 README。接手后优先核对：

| 变量 | 作用 |
|------|------|
| `SANDBOX_BASE_URL` / `SANDBOX_ACCESS_TOKEN` | execd 地址与 `X-EXECD-ACCESS-TOKEN` |
| `SANDBOX_SKILLS_DEPLOY_BASE_URL` | 技能下发 execd |
| `AGENTICORCHA_API_TOKEN` | 保护 `/api/*`、`/files`；防沙箱回打网关 |
| `AGENTICORCHA_INTERNAL_ADMIN_TOKEN` | drain / restart / observability |
| `AGENTICORCHA_WEB_USERNAME` / `AGENTICORCHA_WEB_PASSWORD` | 演示页登录 |
| `AGENT_CHECKPOINT_BACKEND` | `sqlite`（默认）/ `postgres` / `memory` |
| `SKILL_CREATE_CALLBACK_URL` | 技能创建进度回调 |
| `X_OPEN_RETRIEVE_API_KEY` | 知识检索 |
| `DATAHUB_QUERY_URL` | 覆盖 DataHub 默认地址 |
| `AGENT_IDENTITY_NAME` | Agent 自称 |
| `PARTNER_AICORE_MODEL_ID` | Partner AICore 通道的 `model_id`，默认 `aicore` |
| `AGENTICORCHA_STATELESS_USERS=1` | 不读 `users.json`，技能全靠请求体（生产 Partner 应如此） |

透传到沙箱 execute 的 env（非空才注入）：`SKILL_CREATE_CALLBACK_URL`、`X_OPEN_RETRIEVE_API_KEY`、`DATAHUB_QUERY_URL`。还可 `SANDBOX_ENVS` JSON 追加。这些会进每一次 `/command`。Partner 技能隔离靠 owned / proot 白名单，不按 `required_env_keys` 再过滤这组平台 env；后台测试也不需要这层过滤。

### 7.2 模型配置

从 `config/models.json.example` 复制为 `config/models.json`（已 gitignore）。

- 普通模型：`base_url` / `model` / `api_key` 或 `api_key_env`。
- AICore：`channel: "aicore"`；`model`/`api_key` 为占位，实际由 Partner 请求的 `datasetToken`、`agent_data.model_name` 注入。
- `thinking`、`reasoning_effort` 可选。
- `system_messages_at_start_only`、压缩阈值、连续工具失败上限见 example。

Partner：`agent_data.model_type=2` 走 AICore，否则走 `PARTNER_DEFAULT_MODEL_ID`（可覆盖）。

### 7.3 密钥不要进 git

- `config/models.json`、`docker/.env`、Go 技能里编译进去的 MCP Key。
- `fast-search` / `upload` 的 Key 用 ldflags，能 `strings` 从二进制抠出来；按内网信任模型处理。
- 入站 debug 日志会落盘；`input_param_enumeration` 与过大 `content`（含 tar base64）不会完整写入。

---

## 8. HTTP 接口速查

细节与 curl 示例见 README。这里只标接手时的分流。

**演示 / 通用**

- `GET /` — `web/` debug 页
- `GET /api/skills`、`GET /api/models`、`GET /api/users`、`GET /api/session-info`
- `POST /api/chat` — SSE：`assistant`、`assistant_thinking`、`tool_call:*`、`tool_result:*`、`done`、`error`
- `POST /api/admin/reload-config` — 重载 users、清 Agent 缓存
- `POST /files` — 下发 md/json 或 tar

**Partner（前置对接）**

- `POST /api/partner/chat`
- 字段映射：`env.userId` → user_id；`conversation_id` → session_id；`general_skills_info` → owned（仅 `version_type=2`）；`at_general_skill_info.name` → selected（通常 1 个）；图片走 `fileUrl` + `fileType`。
- 技能名：逻辑名进 Agent；`owner_type=2` 磁盘目录 `{owner_id}_{name}`，proot bind 成 `/app/skills/{name}`。兼容 `0_{name}` 系统技能前缀。
- SSE：`start` / `generating`（思维链包在 `<think_deeply>`）/ `caption` / `end`（含 `token_total`）。
- 请求示例：README 指向 `example/api.json`；若仓库里没有该文件，以前置服务实际 payload 或单测 `test/test_partner_chat.py` 为准。

**会话键**

- 演示 Chat：`{user_id}:{session_id}`，**跨 model_id 共享**（可先小模型选技能再换大模型）。
- Partner：带 `partner:` 前缀（见 `session_checkpointer.PARTNER_THREAD_PREFIX`）。

**优雅重启（经 gateway）**

- `GET /gateway/healthz`、`GET /gateway/status`
- `GET /gateway/observability`（内部 Token）
- `POST /api/admin/restart-agent`（内部 Token）：pausing → drain → 等 in-flight 结束 → Docker 重启 `agenticorcha_agent` → health → 放行 Redis 队列
- agent 内部：`/healthz`、`/readyz`、`/api/admin/drain/*`
- **不重启 execd**。超时：客户端最长等 `AGENTICORCHA_GATEWAY_MAX_WAIT_SECONDS`（默认 300），超时 504。

完整运维命令见 [graceful-shutdown-gateway.md](./graceful-shutdown-gateway.md)。

---

## 9. 技能治理要点

- **owned_skills**：进 prompt 的元数据 + execute 白名单（`visible_skills_for_execute` = owned）。
- **selected_skills**：本次预加载 SKILL.md 全文；必须是 owned 的子集。演示 API 最多 5 个；Partner 通常 1 个（@技能）。
- listing 默认读**宿主机** `skills/`（`SANDBOX_SCOPED_SKILL_FILESYSTEM=0`），不启沙箱。`docker/.env.example` 里该开关为 `1`，与 compose 默认 `0` 不一致——以 compose yaml 为准，改行为时两边一起改。
- 新增平台技能：源码放 `system_skill/` → 同步到 `skills/<逻辑名>/`（含 `SKILL.md`）→ 沙箱 `ls /app/skills` 能看到 → 请求 owned 里带**逻辑名**。无需改 Python 注册表。
- 用户私有技能由前置下发到 `{owner_id}_{name}` 目录。

意图识别与推荐 **不要**在本仓库加 `SkillRoutingMiddleware`。

---

## 10. 常见故障与排查

| 现象 | 先查 |
|------|------|
| execute 特别慢、每次多约 1s | execd 是否忘了 `--graceful-shutdown-timeout=0s` |
| 工具频繁但 CPU 高 / 延迟大 | 确认 `SANDBOX_EXECUTE_MANAGED=0`。该包装是提前做的简单静态扫描，开着时每条 execute 多一个 Python 进程 |
| 模型读到 base64 / vLLM `Unknown part type: file` | `output_guard`、`ToolTimeFooterMiddleware`；不要让 async `aread` 走另一套实现 |
| 技能改了但 Agent 还用旧说明 | 是否只改了 `system_skill/`，没同步 `skills/` / 没 `POST /files` |
| 画图失败、无中文 | 是否用了系统 `python3` 而不是 `/python-lib/venv/bin/python`；字体路径 |
| 技能脚本拿不到用户身份 | Partner 是否写入 `req.json`；脚本是否在沙箱内跑（路径 `/tmp/runtime/requests/req.json`） |
| 两用户互相看见文件 | proot 是否开启；hide 空目录是否四个分开；`user_id` 是否进了 `agent_request_scope` 而不是实例级 `set_visible_skills` |
| 写 `/app/skills` 失败 | 预期行为；产物写 `/tmp` 或 `/workspace`；平台下发走 deploy execd |
| checkpoint 会话断链 | PG 可用 `scripts/repair_checkpoint_parents_postgres.py`；先 dry-run |
| 重启后请求 504 | gateway 等待超时；看 `/gateway/observability` 的 buffered / inflight |
| 测试 ImportError `test.test_*` | 改用 `unittest discover -s test` |
| compose 里 agent 连不上 execd | 容器内必须用 `http://execd:44772`，不要 `localhost` |
| 演示页 401 | `AGENTICORCHA_API_TOKEN` 与登录后 Bearer；或未设 token 的开发模式 |

调试开关：

- `AGENTICORCHA_DEBUG_REQUEST_LOG=1` → `log/request-debug/YYYYMMDD/` 或 `data/request-debug`
- `AGENT_STREAM_DEBUG=1` → 流式 `debug:*`（含 prompt）
- `AGENT_LOG_API_REQUEST=1` → 打模型 HTTP（与 UI debug 分开，避免误开）
- `GATEWAY_LOG_LEVEL=DEBUG`
- Chat 请求 `"debug": true` → SSE 带 debug 事件

沙箱不可用时工具结果会带 `SANDBOX_UNAVAILABLE`，exit 503。

---

## 11. 代码修改注意事项

1. **不要**按用户缓存 `LocalCommandSandbox` 或在实例上 `set_visible_skills` 后并发复用；必须每请求 `agent_request_scope`。
2. **不要**删除 SQLite checkpointer 实现。
3. **不要**在本仓库实现 JWT / 权益 / 技能推荐。
4. 改 tool/backend/middleware：sync + async 成对，单测覆盖 async 入口。
5. 返回给模型的内容：禁止二进制、禁止非 UTF-8 文本用 base64 凑合；拦截时明确「请勿重试」。
6. 日志、SSE、技能 stdout：**不要表情符号**。
7. Python 跑脚本 / 装依赖 / 测：`.venv-cursor/bin/python`。
8. `deepagents` 锁在 `requirements.txt` 的 `==0.6.11`，升级要回归 filesystem 工具与 SkillsMiddleware。

---

## 12. 相关文档索引

先读顺序建议：本文 → README → 路线图 → 当前架构设计 → 你要改的专题。

| 文档 | 何时打开 |
|------|----------|
| [../README.md](../README.md) | 接口、环境变量、快速开始 |
| [project-roadmap.md](./project-roadmap.md) | 阶段、已完成、余量、Phase 3 入口 |
| [agent-exec-orchestrator-design.md](./agent-exec-orchestrator-design.md) | **当前**共享沙箱编排（与代码对齐） |
| [skill-governance.md](./skill-governance.md) | listing / execute / proot 白名单 |
| [graceful-shutdown-gateway.md](./graceful-shutdown-gateway.md) | 重启、drain、观测 |
| [execute-managed-execd.md](./execute-managed-execd.md) | 大输出管控与下沉 execd 的 TODO |
| [request-context-readonly.md](./request-context-readonly.md) | `req.json` 防篡改；现网可写，K8s 只读是目标 |
| [scaled-sandbox-design.md](./scaled-sandbox-design.md) | Phase 3 设计，代码未落地 |
| [saas-agent-platform-design.md](./saas-agent-platform-design.md) | SaaS 目标架构；注意过时的 POC 表 |

Cursor 规则（给 Agent 和人也适用）：

- `.cursor/rules/python-venv.mdc` — `.venv-cursor`
- `.cursor/rules/python-unittest.mdc` — `discover -s test`
- `.cursor/rules/tool-sync-async.mdc` — 同步异步成对修改

---

## 13. 交接检查清单（接手第一周）

1. 能 `docker compose up -d` 打开演示页，用 admin 走通一轮带 `execute` 的对话。
2. 确认本机存在 `opensandbox/`、`python-lib/`、`skills/`、`config/models.json`、`docker/.env`（这些不在 git 里，需要原环境拷贝或运维提供）。
3. 跑一遍 `.venv-cursor/bin/python -m unittest discover -s test`。
4. 跟前置同事对一次 `POST /api/partner/chat` 真实 payload（技能名、AICore、`req.json` 字段）。
5. 知道如何 `POST /api/admin/restart-agent` 以及如何看 `/gateway/observability`。
6. 改一个技能时走通：改 `system_skill/` → 同步到 `skills/` 或 `POST /files` → 沙箱内路径生效。
7. 明确当前私有化是单沙箱 + proot：不要在现网假设 per-user Pod 或 `req.json` 内核只读；`SANDBOX_MODE` 是 K8s 阶段才需要的开关。

---

## 14. 原作者无法继续维护时的决策建议

- **私有化 / 当前 SaaS 试点**：继续 Phase 1 单沙箱 + proot。`SANDBOX_MODE=per_user` 属于 K8s 沙箱，现网私有化不需要先实现。
- **以后要进程级隔离或 `req.json` 防篡改**：再按 `scaled-sandbox-design.md` 做 Phase 3，API 契约尽量不动，只换 `LocalCommandSandbox.base_url`。
- **性能**：现网应保持 `SANDBOX_EXECUTE_MANAGED=0`（简单静态扫描已因性能关闭）。不要在 Agent 侧重新打开；若必须做扫描，按下沉 execd 的方案再评估。
- **技能密钥**：搜索/上传二进制内嵌 Key 是已知弱点；长期应改为运行时注入或按用户分发。
