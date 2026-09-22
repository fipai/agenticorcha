# `resources/skills` 技能文档与 OpenClaw `tools` 传递及语义识别设计方案

## 1. 背景与目标

- **资源位置**：`core/src/main/resources/skills/` 下按技能分目录存放文档与附属文件（如 `SKILL.md`、可选 `tools/manifest.json` 与分工具 JSON 等），与业务库中 `skill_detail` / 功能绑定元数据可并存。
- **目标**：
  1. 将**本目录下技能说明**稳定、可版本化地转化为 OpenClaw 请求体中的 **`tools` 数组**（符合 OpenAI 函数工具 + OpenClaw 扩展约定，如根级 `url`）。
  2. 依靠大模型在 **`tools` 已注册**前提下的 **function calling / 工具选择** 能力，实现**面向用户自然语言的自动选技能**（俗称「语义识别」），无需为每个问句写规则引擎；可选地以「触发条件」文案增强 `description` 以提升召回。

本文与《`2026-04-16-openclaw-通道对接设计方案.md`》中 **4.5 tools 调用参数设计** 衔接，并细化 **classpath 技能文档** 这一来源。

---

## 2. `resources/skills` 目录约定

### 2.1 目录形态（现状与推荐）

| 形态 | 说明 | 示例路径 |
|------|------|----------|
| 单技能单文档 | 每技能一目录，根文件 `SKILL.md` | `skills/pig-price-prediction/SKILL.md` |
| 多工具清单 | 同一技能下多子工具，使用 `tools/manifest.json` + 各 `*.json` 定义参数 schema | `skills/pig-farm-analysis/tools/manifest.json` |
| 元信息 | 可选 `_meta.json` 等，用于版本、发布信息 | `skills/weather/_meta.json` |

### 2.2 `SKILL.md` 推荐结构（与 OpenClaw 映射强相关）

建议沿用现有写法，并保证以下块可被解析或人工对齐到 tools：

- **YAML Frontmatter（可选但推荐）**
  - `name`：技能/工具机器名（蛇形或驼峰，将映射为 `tools[].name` 经标准化后的标识）。
  - `description`：短描述，映射为 `tools[].description` 的一部分（可与正文合并）。
  - `metadata`：可扩展；若包含 `openclaw.url`、`openclaw.method` 等，优先作为工具级 `url` / 方法说明来源。
- **正文 Markdown**
  - **触发条件**：用户示例问题、关键词；建议整体追加进 `description`，提升模型**语义路由**成功率。
  - **接口说明**：`接口地址`、`请求方式`、`请求参数`、`输出参数`；用于生成 **`parameters`（JSON Schema）**、根级 **`url`**，以及 description 中的「返回字段」说明（与现行 `OpenClawServiceImpl` 出参进 description 的策略一致）。

### 2.3 `tools/manifest.json`（多子工具技能）

- `skillName` / `version` / `description`：技能包级元数据。
- `tools[]`：`id`、`file`、`name`、`description` —— 每个元素对应 OpenClaw 中 **一条** `tools` 项；`file` 指向同目录下 JSON，内含更细的参数 schema（可与 OpenAI `parameters` 对齐）。

---

## 3. 技能文档 → OpenClaw `tools` 字段映射

OpenClaw Gateway [OpenResponses](https://docs.openclaw.ai/gateway/openresponses-http-api) 单条 client tool **必须为嵌套 `function`**（根级仅 `type` + `function`）：

```json
{
  "type": "function",
  "function": {
    "name": "<sanitized_name>",
    "description": "<摘要 + 触发条件 + 请求地址说明 + 返回字段说明>",
    "parameters": {
      "type": "object",
      "properties": { ... },
      "required": [ ... ]
    }
  }
}
```

| 文档来源 | 映射目标 | 说明 |
|----------|----------|------|
| Frontmatter `name` / 正文标题 | `function.name` | 经 `sanitize`（字母数字与 `_-`，长度上限等） |
| `description` +「触发条件」+「注意事项」 | `function.description` | 触发语料进入 description，利于语义选路 |
| 「接口地址」 | 写入 `function.description` | 网关不接受 tool 根级 `url` 时不要单独传 `url` |
| 「请求方式」 | `function.description` 中补充 | 不写 tool 级自定义键 |
| 「请求参数」表格或清单 | `function.parameters` | JSON Schema：`string`/`integer`/`number`/`enum` 等 |
| 「输出参数」 | `function.description` 中「【工具返回字段】」 | 不使用独立 `out_parameters` 键 |

**多接口同一 SKILL**：拆成多条 tool（多个 `function.name` + 各自描述中的地址 + `parameters`），避免一条 tool 对应多个不可区分接口。

---

## 4. 与 DB / `FunctionSkillMetaInfo` 的合并策略

当前线上 **`OpenClawServiceImpl#buildTools`** 优先级为：

1. `botChannel.functionSkillMetaInfo.skillMetaList`
2. `digitalHumanSkillsService.getHumanAllSkillMetaDataCache(digitalHuman.id)`

建议引入第三来源并定义合并规则（实现阶段可选 Apollo 开关）：

| 优先级（建议） | 来源 | 用途 |
|----------------|------|------|
| P1 | `FunctionSkillMetaInfo` / DB 缓存 | 功能维度精确绑定、与运营配置一致 |
| P2 | `resources/skills` 加载结果 | 内置文档化技能、与代码同版本发布 |
| 去重键 | `name`（标准化后） | 同一 `name` 以 **P1 覆盖 P2** 或反之，需在配置中写死一种，避免重复工具 |

**推荐默认**：**DB/功能绑定优先**，classpath 技能仅补充「未在 DB 出现的 name」，便于运营覆盖内置行为。

---

## 5. 「语义自动识别」与技能调用链说明

### 5.1 语义识别在本方案中的含义

- **不是**在 agenticorcha-console-service 内再做一个独立意图分类模型才能调用技能。
- **而是**：把结构化后的 **`tools` 列表**交给 OpenClaw / 下游模型，由其在 **生成回复前** 根据用户当前句与 `tools[].description` 做 **工具选择**（含 `tool_choice: auto` 或指定函数名等，以 OpenClaw 实际支持为准）。
- 文档中的 **「触发条件」「用户提问示例」** 应写入 **`description`**，使模型更容易把自然语言映射到正确 `name`。

### 5.2 端到端流程（逻辑）

```mermaid
sequenceDiagram
  participant U as 用户
  participant C as Chatbot/OpenClawChannel
  participant S as OpenClawServiceImpl
  participant L as SkillsLoader(可选)
  participant O as OpenClaw /v1/responses
  U->>C: 自然语言问题
  C->>S: streamChat + digitalHuman + botChannel
  S->>L: 合并 DB 元数据 + classpath skills → tools[]
  S->>O: POST tools + instructions + input
  O-->>S: SSE（含 tool_calls 或等价事件，视 OpenClaw 实现）
  O-->>U: 流式文本 / 经网关执行 HTTP 后的结果
```

### 5.3 真正「调用 HTTP 技能」发生在哪里

需与 OpenClaw 产品行为对齐，常见两种：

1. **模型侧或 OpenClaw 内置 executor**：根据 `tool.name` + `url` + 参数直接请求业务接口（本方案重点是把 **url + schema + 语义描述** 送全）。
2. **回传 tool_calls 到 chatbot**：由 `agenticorcha-console-service` 再调通用网关执行（需在后续设计中增加 **tool 结果回写** 与 **第二轮 `input` 拼接**，当前实现若以纯文本流为主，需产品确认是否已支持 function call 回合）。

**本文档约束**：`tools` 载体与 description 设计 **兼容两种**；执行链路由 OpenClaw 与产品协议锁定。

---

## 6. 实现阶段建议（落地拆分）

| 阶段 | 内容 |
|------|------|
| **M1 文档与契约** | 统一 `SKILL.md` 模板；本设计与主 OpenClaw 设计文档交叉引用；Code Review 新技能 PR 时检查映射字段。 |
| **M2 加载器** | 新增 `SkillsClasspathLoader`：启动或首次请求时扫描 `classpath:skills/**`，解析 frontmatter + 可选 manifest，缓存为 `List<ResolvedTool>`。 |
| **M3 合并入 `buildTools`** | 在 `OpenClawServiceImpl`（或独立 `OpenClawToolsAssembler`）中合并 DB 与 classpath，应用去重策略与 Apollo 开关（如 `openclaw.tools.classpath-skills.enabled`）。 |
| **M4 语义增强（可选）** | 若工具数量过大导致延迟或干扰：先 **embedding 检索** 筛出 Top-K 技能再写入 `tools`（独立微服务或本地轻量模型），再交给 OpenClaw；此为增强项，非 MVP 必需。 |

---

## 7. 风险与约束

- **OpenClaw schema 演进**：曾出现「未知键」错误；新增字段（如 `url`）需与 OpenClaw 服务端约定 **允许列表**，否则仅保留在 `description`。
- **工具数量**：单次请求 `tools` 过大将增加 token 与延迟；需 **分页/按功能订阅/Top-K 检索** 策略。
- **安全**：`url` 与业务参数勿在回复中泄露敏感策略；与现有 `instructions` 中业务参数说明保持一致。

---

## 8. 文档维护

- 本文件：**`doc/2026-05-07-skills-resources-openclaw-semantic-tools-design.md`**
- 关联：**`doc/2026-04-16-openclaw-通道对接设计方案.md`**（§4.5 tools）
- 代码参考：**`OpenClawServiceImpl`**（`buildTools`、`convertToFunctionTool`、`buildOpenClawToolParametersSchema` 等）
