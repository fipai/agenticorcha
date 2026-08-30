# Tool Proxy 本期确认补充（meta `proxy_url` 与边界）

> 日期：2026-07-17  
> 基于：`2026-07-16-tool-auth-token-and-proxy-gateway-design.md`、Phase1 plan、fromToken/code 补充设计  
> 目的：固化 brainstorm 拍板项；**修正**「下发时覆盖 meta.`url`」的实现与文档表述。

---

## 1. 已拍板决策

| # | 项 | 决策 |
|---|----|------|
| 1 | 覆盖范围 | 有 `skill_detail.code` 即支持走 Proxy，不限于单条试点 |
| 2 | meta URL | **保留**原下游 `url`；**另下发**绝对地址 `proxy_url` |
| 3 | Agent 选型 | Agent/通道自选调 `url` 或 `proxy_url`；直连原 URL **可接受**（兼容优先，身份增强可选） |
| 4 | `proxy_url` 形态 | `{local.domain}` + `/api/tool-proxy/v1/invoke/{code}`（绝对地址） |
| 5 | 与总开关 | **有 code 即写 `proxy_url`**，**不看** `chatbot.tool.enabled`（避免 skills meta 缓存与开关耦合） |
| 6 | `chatbot.tool.enabled` | 同时控制 toolToken 签发/验签与 Proxy invoke；关则两者均停，不改变已下发 JSON 形状 |
| 7 | CAS ignore | `/api/tool-proxy/**`、`/api/tool-auth/**` 由运维在 Apollo 自配 |
| 8 | toolToken | webhook 写入 `msgInput.requestParams.header.X-Tool-Token`；假定通道已透传，本期不改 Agent |
| 9 | code 生成 | 新建同 `function_detail`（UUID 去横线）；`tool_{id}` 仅历史回填 |
| 10 | msgInput 白名单 | 本期不做（见 `2026-07-16-msginput-field-audit.md`） |
| 11 | 本期工具范围 | 仅管理端 `skill_detail` HTTP 工具；已移除 `ToolRegistry` / Search `INTERNAL_BEAN` 硬编码 |

---

## 2. meta 组装（相对现状的修正）

### 2.1 原问题（已按本文修正）

曾将 meta.`url` **改写成**相对 Proxy 路径，并绑定 `proxy.enabled`。

### 2.2 目标行为

对话下发 skills / skillMetaList 组装时（**非**技能创建链路）：

1. `url` = 库表下游地址（`url` / 环境逻辑不变）。
2. 若 `code` 非空且已配置 `local.domain`：  
   `proxy_url = trimTrailingSlash(local.domain) + /api/tool-proxy/v1/invoke/{code}`。  
3. 未配置 `local.domain`：不下发 `proxy_url`，打 warn（避免半截相对路径）。  
4. **不**根据 `chatbot.tool.enabled` 决定是否写 `proxy_url`。

配置建议（Apollo / yml，示例键名）：

```yaml
local:
  domain: https://chatbot.example.com   # 已有配置，复用
chatbot:
  tool:
    enabled: true   # 总开关：签发/验签 + Proxy invoke
    auth:
      secret: ${TOOL_AUTH_SECRET:}
    proxy:
      audit-enabled: true
```

路径前缀仍用类常量 `ToolGatewayProperties.INVOKE_PATH_PREFIX`。

---

## 3. Agent → Proxy → 下游（调用约定）

| 段 | 约定 |
|----|------|
| Agent → Proxy | 本期入口仍支持按 meta 原样 method/body；**允许**统一 `POST` + JSON |
| Proxy → 下游 | 按 `skill_detail` 的 method / `contentType` / `location` 再编码 |
| 原接口为 form | Agent 可用 POST JSON 调 Proxy；代发时若 `contentType=form`（或 form 桶非空）则 `doPostForm`（`x-www-form-urlencoded`） |
| multipart 文件 | 本期不保证 |

关闭 `chatbot.tool.enabled` 后：Agent 仍可能持有旧缓存里的 `proxy_url` 并调用 → invoke 返回未启用/失败（预期）。

---

## 4. 非目标 / 已知可接受

- 直连原 `url` 可绕过身份注入（本期接受）。
- 存量 `in_parameters` 无 `location`：Proxy 缺省按 `body`；不强制全量回填。
- 限流、审计落库、msgInput 白名单、`token/enrich`：Phase 2。
- 技能创建/保存不走 Tool Proxy。

---

## 5. 实现要点（待开计划后改代码）

1. `applyProxyUrlIfNeeded`：改为写 `proxy_url`，禁止覆盖 `url`；不依赖 `chatbot.tool.enabled`。  
2. `ToolGatewayProperties`：`enabled` 总开关 + 复用 `local.domain` + `buildAbsoluteProxyUrl(code)`。  
3. 同步修正主设计 / Phase1 plan 中「直接改 url、不再下发 proxy_url」表述。  
4. 验收旧条「数字人 info 返回 toolToken」作废（已改为 webhook 签发）。

---

## 6. 上线前人工项

1. Apollo：`chatbot.tool.auth.secret`、已有 `local.domain`、CAS ignore。  
2. 执行 `docs/sql/sqlupdate/2026/2026-07-16-skill-detail-code.sql`。  
3. 清或等待 skills meta 缓存后，验一条走 `proxy_url` + Bearer 的调用；再验直连原 `url` 仍可用。

---

## 7. 验收要点（补充）

- [ ] 有 code 的 API 工具 meta 含原 `url` 与绝对 `proxy_url`（base-url 已配时）  
- [ ] 切换 `chatbot.tool.enabled` 不改变新组装 meta 是否含 `proxy_url`  
- [ ] invoke 关闭时调 `proxy_url` 失败；直连原 `url` 仍可  
- [ ] Agent POST JSON → 下游 form 工具仍可按 form 代发（urlencoded）  
