# MCP 服务注册（企业/平台）与数字人绑定

日期：2026-07-31  
来源：复刻 NXIN-WEKNORA `mcp_services` / Agent `mcp_services[]`，裁剪空间用户归属，对齐 agenticorcha-console-service 企业/平台模型。

## 1. 目标

- 管理端可对企业或平台注册 MCP 服务（SSE / HTTP Streamable）。
- 服务可绑定到数字人，供后续运行时按数字人装载工具。
- 不引入 WeKnora「空间/Workspace」与 per-user 服务所有权。

## 2. 归属映射

| WeKnora | agenticorcha-console-service |
|---------|-----------------|
| `tenant_id`（空间） | `enterprise_id`（`0`=平台） |
| `is_builtin` 跨空间可见 | 平台行 `enterprise_id=0`，列表时与本企业并集 |
| Agent `mcp_services[]` | 表 `mcp_human_binding`（human × mcp） |
| OAuth / principal token | **本期不做**（`auth_type` 仅 `none`/`api_key`/`bearer`） |
| stdio | **禁止**（与 WeKnora 运行时一致） |
| tool-approval / session @mention | 本期不做 |

## 3. 表

见增量脚本：
- `docs/sql/sqlupdate/2026/2026-07-31-mcp-server-config-and-human-binding.sql`
- `docs/sql/sqlupdate/2026/2026-07-31-mcp-name-alias-semantics.sql`（name/alias 语义订正）

- `mcp_server_config`：企业/平台 MCP 注册表  
- `mcp_human_binding`：数字人绑定（对齐 `digital_skills`）

字段约定（对齐 WeKnora / 通行 MCP 注册）：

| 字段 | 规则 |
|------|------|
| `name` | **英文**稳定标识（`^[a-zA-Z][a-zA-Z0-9_-]+$`），企业内唯一，**创建后不可改**；工具名前缀用此字段 |
| `alias` | 展示别名，**不限字符集**，可选可改；非唯一 |
| `description` | 能力描述 |

## 4. API（Manage）

| 能力 | 路径 |
|------|------|
| CRUD / 启停 / 凭据 | `/api/manage/v1/mcp/` |
| 数字人绑定 | `/api/manage/v1/digital/mcp/` |

列表范围：请求 `enterpriseId=E` 时返回 `enterprise_id IN (E, 0)`。  
绑定校验：平台 MCP 可绑任意数字人；企业 MCP 仅可绑同企业数字人。

## 5. 管理端 UI

- 前端：`nxin-manage-back-ui` → `src/views/digital/mcp/index.vue`（component=`digital/mcp/index`）
- 菜单 SQL：`docs/sql/sqlupdate/2026/2026-07-31-mcp-manage-menu.sql`（path=`mcpIndex`）
- 流程：列表 → 注册/编辑 → 保存后留编辑态更新凭据（对齐 WeKnora）
- 名称创建后锁定；别名可随时改
- 数字人详情 Tab「MCP配置」：`nxin-manage-back-ui` → `src/components/Digital/McpBinding`（绑定本企业+平台已启用 MCP）

## 6. 已注册 MCP 取数调用（管理端代理）

| 能力 | 路径 |
|------|------|
| tools/list | `GET /api/manage/v1/mcp/{id}/tools` · `GET .../name/{name}/tools` |
| tools/call | `POST /api/manage/v1/mcp/{id}/call` · `POST .../name/{name}/call` |
| 测试连接 | `POST /api/manage/v1/mcp/{id}/test` |

兼容：`/alias/{alias}/tools|call` 仍可用，但别名非唯一，**推荐按 name**。

服务端用库内 URL/凭据做 JSON-RPC（initialize → list/call），对齐 ClawAgent `McpHttpClient`。

## 7. 运行时（ZXH2 下发）

`Zxh2Channel` 在组装模型参数时，按数字人绑定加载已启用 MCP，写入顶层字段：

```json
"mcp_services": [
  {
    "id": 1,
    "enterprise_id": 0,
    "name": "web_search",
    "alias": "联网搜索",
    "description": "企业联网搜索 MCP，供 Agent 调用实时检索",
    "enabled": true,
    "transport_type": "http-streamable",
    "url": "https://example.com/mcp",
    "headers": {},
    "auth_type": "bearer",
    "auth_config": { "token": "***" },
    "advanced_config": { "timeout": 30, "retry_count": 3, "retry_delay": 1 }
  }
]
```

字段说明：
- `name`：英文稳定标识（对齐 WeKnora `name`）
- `alias`：可选展示名
- `description`：能力描述

挂载点：`handleParams` / `handleParamsChatChannel`，与 `knowledge_base` 同级。无绑定则下发空数组。

ClawAgent YAML 系统级 MCP 仍可用；对话链路以数字人绑定为准。

### 7.1 按 mcp_services 直连调用（Python）

脚本：`docs/sdd/mcp/design/2026-07-31-mcp-manage-api-client.py`

**用途**：消费通道下发的 `mcp_services` 配置，用条目内 `url` / `headers` / `auth_*` **直连**远端 MCP（不经管理端代理）。

```bash
# 列出配置中的服务
python 2026-07-31-mcp-manage-api-client.py list --config mcp_services.json

# tools/list（按英文 name）
python 2026-07-31-mcp-manage-api-client.py tools --config mcp_services.json --name web_search

# tools/call
python 2026-07-31-mcp-manage-api-client.py call --config mcp_services.json --name web_search \
  --tool web-search --args '{"content":"猪价","top_k":5}'
```

`--config` 可为：纯数组、或含 `mcp_services` 字段的整包 JSON；也可用 `--config-json` / stdin（`--config -`）。

### 7.2 接入 Deep Agents（Python）

脚本：`docs/sdd/mcp/design/2026-07-31-mcp-deepagents-client.py`  
文档：[Deep Agents Tools / MCP](https://docs.langchain.com/oss/python/deepagents/tools)

```bash
pip install langchain-mcp-adapters
# 可选对话：pip install deepagents

python 2026-07-31-mcp-deepagents-client.py dump --config 2026-07-31-mcp_services.json
python 2026-07-31-mcp-deepagents-client.py tools --config 2026-07-31-mcp_services.json
python 2026-07-31-mcp-deepagents-client.py call --config 2026-07-31-mcp_services.json \
  --tool web-search --args '{"content":"猪价","top_k":5}'
python 2026-07-31-mcp-deepagents-client.py agent --config 2026-07-31-mcp_services.json \
  --model openai:gpt-4o-mini --prompt "帮我搜索近期猪价"
```

映射：`name`→服务器 key；`http-streamable`→`transport=http`；`bearer`→`Authorization` header。