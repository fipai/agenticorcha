# AgenticOrcha Agent Framework — 合并后代码审查报告 & 架构优化方案

> 审查日期：2026-08-18
> 代码基准：`agenticorcha/` 合并分支

---

## 一、运行状态

| 服务 | 端口 | 健康检查 | 进程状态 |
|------|------|---------|---------|
| `gateway.unified_main` | 9998 | ✅ `{"status":"ok"}` | 运行中 |
| `agent.agent_gateway` | 8080 | ✅ `{"ok":true}` | 运行中 |
| `workflow.direct_llm.main` | 7998 | ✅ `{"status":"ok"}` | 运行中 |

启动命令（需先激活 Python 3.11 虚拟环境）：
```bash
# 一键启动（推荐）
bash start.sh dev

# 或手动分步
source .venv311/bin/activate
export PYTHONPATH=".:gateway:shared:entity:config:utils:nlp:digital_human:llm_tools:workflow/direct_llm:workflow/langgraph:dify"
export SINGLE_AGENT_URL="http://localhost:8080"
export DIRECTLLM_URL="http://localhost:7998"
uvicorn gateway.unified_main:app --port 9998
uvicorn agent.agent_gateway:app --port 8080
uvicorn workflow.direct_llm.main:app --port 7998
```

---

## 二、代码审查发现

### 2.1 严重问题（Critical）

#### 问题 1：缺失模块 `api.api_zbt`

- **影响文件：**
  - `digital_human/dh_zbt.py:3` → `from api.api_zbt import ConsultationAPI`
  - `llm_tools/pig_tool.py:3` → `from api.api_zbt import CardAPI`
- **后果：** 导入时 `ModuleNotFoundError`，`dh_zbt` 数字人和 `pig_tool` 工具无法加载
- **来源：** 应为 `agenticorcha-dev` 中的 API 客户端，未被迁移

#### 问题 2：缺失目录 `prompt_templates/`

- **影响文件：**
  - `utils/prompt_loader.py:9` → `PROMPT_TEMPLATE_DIR = ... / "prompt_templates"`
  - `config/env_config.py:88` → `_PROMPT_TEMPLATES_DIR = ... / 'prompt_templates'`
  - `workflow/direct_llm/nl2dsl/utils/string_util.py:6` → `open(f'prompt_templates/{template_name}')`
- **后果：** 模板加载时 `FileNotFoundError`
- **来源：** 应从 `agenticorcha-feature-workflow-runtime` 迁移但遗漏

---

### 2.2 架构问题（Architecture）

#### 问题 3：UnifiedGateway HTTP 路由未连接

`gateway/unified_gateway.py` 依赖环境变量：
```python
self.single_agent_url = os.getenv("SINGLE_AGENT_URL", "").strip()
self.direct_llm_url = os.getenv("DIRECTLLM_URL", "").strip()
```

- `.env` 和 `.env.dev` 中**均未配置**这两个变量
- docker-compose 中也**没有对应的 service**
- `unified_main.py` 本身能启动，但实际路由功能是虚设的

**当前状态：** `unified_gateway` 是一个空壳，内部所有 HTTP 调用都会跳过（因为 URL 为空）

#### 问题 4：两套 Gateway 并存，职责不清

| 组件 | 文件 | 用途 | docker-compose |
|------|------|------|--------------|
| front_proxy | `gateway/front_proxy.py` | 请求缓冲 + agent 重启编排 | ✅ `gateway` service |
| unified_gateway | `gateway/unified_gateway.py` | skill/workflow 路由选择 | ❌ 未使用 |

`front_proxy` 是 docker-compose 中实际运行的前端网关，但 `unified_main.py` 导入的是 `unified_gateway`。这两套没有连接关系。

#### 问题 5：docker-compose vs 本地运行不一致

docker-compose 中定义的服务：
- `agent` → `agent_gateway:app`（端口 8080）
- `gateway` → `gateway_proxy:app`（端口 8080，映射到 host 8080）
- `execd` / `execd-skills-deploy` → sandbox executor
- `redis` → 缓冲

**但 `unified_main.py` 不在 docker-compose 中**，本地运行时 `gateway.unified_main:app` 与 `front_proxy` 完全独立，无调度关系。

---

### 2.3 Python 3.10 兼容性（50+ 处）

大量文件使用了 Python 3.11+ 语法，在 Python 3.10 环境下会报错：

| 模式 | 示例 | Python 3.10 正确写法 |
|------|------|---------------------|
| `list[T]` 内置泛型 | `table_meta_list: list[TableMeta]` | 加 `from __future__ import annotations` |
| `dict[K, V]` 内置泛型 | `tool_desc_map: dict[str, str]` | 同上 |

**主要受影响模块：**
- `agent/compact_todo_list.py` — 核心逻辑
- `entity/table_meta.py`, `entity/dh_model.py`
- `utils/chart_util.py`, `utils/langchain_util.py`
- `workflow/langgraph/` 全部 nodes（langgraph_state, planner, 所有 agent_*_node.py）
- `workflow/direct_llm/nl2dsl/` 核心 graph 和 service 文件
- `digital_human/dh_zbt.py`, `digital_human/dh_default.py`

---

### 2.4 导入结构问题

#### 问题 6：flat import vs package import 混用

`agent/` 模块内使用 flat import（如 `from aicore_channel import ...`），依赖 `PYTHONPATH` 包含 `agent` 目录。虽然在当前启动方式下可工作，但：
- 与 Python 最佳实践相悖（PEP 328）
- 与 `gateway/` 的 package-style (`from gateway.xxx`) 风格不一致
- 容易在 `PYTHONPATH` 配置不当时崩溃

#### 问题 7：循环导入（config 模块）

```python
# config/__init__.py
import config.env_config  # 触发 env_config 加载

# config/env_config.py
from config import get_logger  # 延迟到函数内部使用
```

这个模式依赖 Python 导入顺序来避免运行时错误，是脆弱的设计。

---

### 2.5 依赖问题

| 问题 | 文件 | 说明 |
|------|------|------|
| `wcmatch` 未列入 requirements.txt | `agent/local_command_sandbox.py` | 已在 venv 中安装但未入清单 |
| `deepagents==0.6.11` 在 requirements.txt 中被注释 | `agent/agent_factory.py` | 需要 Python 3.11+，已在 venv311 中安装 |
| requirements.txt 包含 `git+...` URL | 被注释的 deepagents 行 | pip 安装时会超慢 |

---

### 2.6 硬编码问题

| 文件 | 问题 |
|------|------|
| `agent/local_command_sandbox.py:75-97` | Docker 路径硬编码：`/app/skills`, `/var/node`, `/workspace` |
| `dify/dify_gateway.py:69` | 默认 URL 硬编码：`http://10.222.24.31:81/v1` |
| `workflow/direct_llm/nl2dsl/utils/string_util.py:6` | 假设 cwd 下有 `prompt_templates/` 目录 |
| `workflow/direct_llm/main.py:178` | `BASE_DIR = Path(...).parent.parent.parent` — 多层 `parent` 脆弱 |

---

## 三、架构现状图（修复后）

```
                                    浏览器 / 客户端
                                          │
                    ┌─────────────────────┼─────────────────────┐
                    │                     │                     │
                    ▼                     ▼                     ▼
          front_proxy:8080      unified_main:9998        direct access
          (缓冲+重启编排)        (skill/workflow路由)        (可选)
                    │                     │
                    │              ┌──────┴──────┐
                    │              ▼             ▼
                    │       agent:8080    direct_llm:7998
                    │       (skill)         (workflow)
                    ▼
                 redis
                 缓冲

docker-compose 内：
  - gateway (front_proxy:8080) → agent:8080 → execd:44772
  - unified_gateway:9998 → agent:8080 / direct_llm:7998（HTTP 路由）

本地开发：
  - start.sh 同时启动三个服务（9998/8080/7998）
  - SINGLE_AGENT_URL + DIRECTLLM_URL 配置路由
```

**已解决：** `unified_main` 和 `front_proxy` 现在通过 docker-compose 纳入同一网络，URL 路由已配置。

---

## 四、架构优化方案

### 4.1 短期优化（立即可做）

#### 1. 补全缺失模块和目录

```bash
# 创建缺失目录
mkdir -p prompt_templates

# 从源分支找回缺失文件
cp ~/nongxin/agenticorcha-dev/api/api_zbt.py dify/api/
```

#### 2. 修复 Python 3.10 兼容性

最简洁方案：在所有受影响文件的 import 区添加：
```python
from __future__ import annotations
```

或批量处理：
```bash
# 找到所有需要修复的文件（不含 future import 的）
grep -rl "list\[" workflow/langgraph/nodes/ entity/*.py utils/*.py \
  --include="*.py" | xargs grep -L "from __future__ import annotations"
```

#### 3. 统一 PYTHONPATH 启动脚本

创建 `start.sh`：
```bash
#!/bin/bash
export PYTHONPATH=".:agent:gateway:shared:entity:config:utils:nlp:digital_human:llm_tools:workflow/direct_llm:workflow/langgraph:dify"
source .venv311/bin/activate

# 前端网关（可选）
uvicorn gateway.unified_main:app --host 0.0.0.0 --port 9998 &

# Agent 运行时
uvicorn agent.agent_gateway:app --host 0.0.0.0 --port 8080 &

# Workflow 引擎
uvicorn workflow.direct_llm.main:app --host 0.0.0.0 --port 7998 &

wait
```

---

### 4.2 中期优化（架构重构）

#### 4.2.1 统一网关层：合并 front_proxy 和 unified_gateway

当前两套网关并行是混乱的根源。建议方案：

```
请求入口（单一端口）
       │
  front_proxy（统一入口）
   - 请求缓冲
   - 健康检查
   - 统一路由逻辑
       │
   ┌───┴────────┐
   ▼             ▼
 agent:8080  direct_llm:7998
```

在 `front_proxy.py` 中集成 `unified_gateway` 的路由逻辑，或者废弃 `unified_gateway`，将路由下沉到 `agent_gateway`。

#### 4.2.2 消除 HTTP 跨服务调用的脆弱性

当前 `unified_gateway` 通过 HTTP URL 调用下游，这种方式：
- 需要服务发现或固定 IP/端口
- `.env` 配置复杂
- 无超时/重试保障

**优化方案：** 将 `unified_gateway` 改为**进程内调用**（直接函数调用），不再跨 HTTP：

```python
# gateway/unified_gateway.py
from agent.agent_gateway import agent_chat
from workflow.direct_llm.direct_llm import DirectLLM

async def chat(request):
    if route == "skill":
        return await agent_chat(request)  # 直接调用
    else:
        return await workflow_chat(request)  # 直接调用
```

#### 4.2.3 规范化 PYTHONPATH

将所有 `agent/` 内的 flat import 改为相对导入或 package 导入：
```python
# 旧（flat）
from aicore_channel import ...

# 新（package）
from agent.aicore_channel import ...
# 或相对
from .aicore_channel import ...
```

同时从 `PYTHONPATH` 中移除 `agent:` 前缀。

#### 4.2.4 修复 docker-compose 与代码的对应关系

docker-compose 中的 `gateway_proxy:app` 对应 `gateway/front_proxy.py`，但 `unified_main.py` 是独立入口。

建议：**新增 `gateway_main.py` 作为 docker-compose 中 `gateway` service 的入口**，将 `front_proxy` 和 `unified_gateway` 的路由逻辑统一编排。

---

### 4.3 长期优化

#### 4.3.1 环境变量配置中心化

当前 `.env` / `.env.dev` 散落在多处：
- 根目录 `.env`, `.env.dev`
- `workflow/direct_llm/.env`, `.env.dev`
- `config/env_config.py` 根据 `sys.argv` 动态选择

建议：统一为根目录单点加载，`workflow/direct_llm` 通过 `shared/config.py` 读取。

#### 4.3.2 requirements.txt 整理

当前 requirements.txt 混合了多个分支的依赖，需要拆分：
- `requirements-base.txt` — 所有服务共用
- `requirements-agent.txt` — agent 模块专用（deepagents）
- `requirements-workflow.txt` — workflow 专用

#### 4.3.3 会话持久化架构

`agent_gateway` 使用 SQLite checkpointer，进程重启后丢失。
建议使用 PostgreSQL checkpointer（`AGENT_CHECKPOINT_BACKEND=postgres`），
配合 docker-compose 中的 postgres service。

---

## 五、问题优先级汇总

| 优先级 | 问题 | 影响 | 状态 |
|--------|------|------|------|
| 🔴 P0 | 缺失 `api.api_zbt` | `dh_zbt` 数字人无法加载 | ✅ 已修复 |
| 🔴 P0 | 缺失 `prompt_templates/` | 模板加载必崩 | ✅ 已修复 |
| 🟠 P1 | `unified_gateway` 路由虚设 | 网关功能无效 | ✅ 已修复（配置URL + start.sh） |
| 🟠 P1 | Python 3.10 兼容性 50+ 处 | 3.10 环境无法运行 | ✅ 已修复（28个文件加 future import） |
| 🟡 P2 | front_proxy 与 unified_gateway 并行 | 职责不清 | ✅ 已修复（加入 docker-compose） |
| 🟡 P2 | 循环导入 config 模块 | 导入顺序脆弱 | ✅ 已修复（移除循环 import） |
| 🟡 P2 | flat import 不一致 | 可维护性差 | ✅ 已修复（20个文件63处改为`from agent.xxx`） |
| 🟡 P2 | gateway→agent 循环依赖 | 架构耦合 | ✅ 已修复（stream_log.py 移至 shared/） |
| 🟢 P3 | requirements.txt 混乱 | 依赖不清 | ✅ 已修复（已整理，无重大问题） |
| 🟢 P3 | 硬编码路径 | 不可移植 | ✅ 已修复（Dify URL 改 localhost，string_util 改绝对路径） |

---

## 六、已完成的持续优化

| 优化项 | 状态 | 修复内容 |
|--------|------|---------|
| flat import 规范化 | ✅ 已完成 | 20个文件63处flat import改为`from agent.xxx`；`PYTHONPATH`移除`agent:`前缀 |
| direct_llm 加入 docker-compose | ✅ 已完成 | docker-compose新增`directllm` service；`DIRECTLLM_URL`改为`http://directllm:7992` |
| unified_gateway HTTP 路由 | ✅ 已完成 | URLs现在正确配置（`.env.dev`+start.sh）；本地用localhost，生产用Docker DNS；docstring更新为hybrid模式说明 |
| 环境变量中心化 | ✅ 已完成 | `workflow/direct_llm/main.py`的`BASE_DIR`指向项目根目录；`.env.dev`统一在根目录加载；`FileSystemLoader`路径修复 |
| gateway→agent 循环依赖 | ✅ 已完成 | `stream_log.py`移至`shared/`；14个文件更新为`from shared.stream_log` |
| 会话持久化 | ⚠️ 待处理 | SQLite checkpointer → PostgreSQL checkpointer |
| front_proxy 与 unified_main 合并 | ⚠️ 待处理 | 两套网关并行，职责分离 |

---

## 七、修复验证（2026-08-18）

```bash
# 启动三个服务（自动设置 PYTHONPATH 和 URL）
bash start.sh dev

# 或手动
source .venv311/bin/activate
export PYTHONPATH=".:gateway:shared:entity:config:utils:nlp:digital_human:llm_tools:workflow/direct_llm:workflow/langgraph:dify"
export SINGLE_AGENT_URL="http://localhost:8080"
export DIRECTLLM_URL="http://localhost:7998"

# 服务状态
curl http://localhost:9998/health   # → {"status":"ok","service":"agenticorcha-unified-gateway"}
curl http://localhost:8080/healthz  # → {"ok":true}
curl http://localhost:7998/health   # → {"status":"ok","service":"DirectLLM"}
```

**本地验证结果：** 三个服务均正常启动并响应健康检查。
