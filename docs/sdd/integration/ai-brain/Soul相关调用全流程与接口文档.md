# Soul 相关调用全流程与接口文档

## 1. 文档范围

Soul 是 Engram 对单个用户长期记忆、人格画像和行为护栏的聚合视图。本文说明 Soul 的生成、召回、展示、导出和事件查询流程。

| 项目 | 说明 |
| --- | --- |
| Soul 服务来源 | Engram |
| 生产地址 | `https://engram.nxin.com`，实际以 `ENGRAM_BASE` 为准 |
| 已部署 AI Brain 前端 | `https://ace.nxin.com/?appid=2206231135580000109&groupId=957088881000000&enterpriseId=3810682` |
| 鉴权 | `Authorization: Bearer <user_token>` |
| 主要接口 | `/v1/soul`、`/v1/soul/export`、`/v1/recall`、`/v1/events` |
| AI Brain 关联源码 | `src/engram_client.rs`、`src/chat/handler.rs`、`src/report/mod.rs` |

> AI Brain 本工程没有独立的 `/brain/soul` 公共接口。启用 Engram 后，Soul 由 Engram 提供；未启用 Engram 时，本工程只有内部 `memory_profile`，可通过 `/brain/memory/consolidate` 触发更新，但不提供完整 Soul 管理视图。

### 1.1 部署前端实测结论

本次在 `ace.nxin.com` 首页发送测试消息时，前端没有直接调用 `/v1/soul`、`/v1/soul/export` 或 `/v1/events`。普通聊天页只调用 `POST /brain/chat`，Soul 召回由 AI Brain 后端在生成前通过 Engram `/v1/recall` 自动完成。

因此：

| 页面/场景 | 前端是否直接调用 Soul |
| --- | --- |
| 普通聊天页 | 否，只调用 `/brain/chat` |
| Soul/记忆管理台 | 应直接调用 Engram `/v1/soul`、`/v1/memory`、`/v1/events` |
| 内部 fallback 画像 | 调用 AI Brain `/brain/memory/consolidate` 后读取返回的 `profile` |

---

## 2. Soul 调用全流程图

![Soul 调用全流程图](assets/flowcharts/soul-flow.svg)

<details>
<summary>查看设计代码（Mermaid）</summary>

```mermaid
flowchart TD
    A["1. 用户对话进入 AI Brain<br/>POST /brain/chat"] --> B["2. AI Brain 创建 Engram 会话<br/>POST /v1/sessions"]
    B --> C["3. 生成前召回 Soul<br/>POST /v1/recall<br/>获取 injected_text"]
    C --> D["4. AI Brain 把 Soul 记忆注入 prompt<br/>让模型遵守用户长期偏好、身份和护栏"]
    D --> E["5. 模型生成回答<br/>前端接收 SSE delta、citation、trust"]
    E --> F["6. 生成后同步本轮对话<br/>POST /v1/sessions/{sid}/turns"]
    F --> G["7. 关闭会话触发巩固<br/>POST /v1/sessions/{sid}/close?wait=false"]
    G --> H["8. Engram 更新 Soul<br/>抽取 engrams、强化/合并/冲突消解、刷新 narrative 与 guardrails"]
    H --> I["9. Soul 页面或管理台读取<br/>GET /v1/soul、GET /v1/soul/export、GET /v1/events"]
```

</details>

---

## 3. Soul 数据构成

| 组成 | 来源 | 作用 |
| --- | --- | --- |
| `narrative` | Engram 巩固后的用户画像 | 用自然语言概括用户身份、关注点、长期偏好 |
| `engrams` | 关键长期记忆 | 结构化记忆条目，可包含身份、偏好、约束、备注等 |
| `guardrails` | 行为规则与护栏 | 约束助手以后如何回答，例如先给结论、严格按数值排序 |
| `events` | Soul 与记忆变更事件 | 用于审计、调试、前端刷新增量 |
| `injected_text` | `/v1/recall` 输出 | 已整理好的 prompt 片段，AI Brain 生成前直接注入 |

---

## 4. Soul 使用时序

| 步骤 | 调用方 | 接口 | 作用 |
| --- | --- | --- | --- |
| 1. 开会话 | AI Brain 后端 | `POST /v1/sessions` | 建立 Engram 会话，得到 `session_id` |
| 2. 召回 Soul | AI Brain 后端 | `POST /v1/recall` | 获取与当前问题相关的长期记忆文本 |
| 3. 注入 prompt | AI Brain 后端 | 无外部接口 | 把 `injected_text` 放进模型上下文 |
| 4. 同步对话 | AI Brain 后端 | `POST /v1/sessions/{sid}/turns` | 将本轮问答交给 Engram 抽取关键点 |
| 5. 关闭巩固 | AI Brain 后端 | `POST /v1/sessions/{sid}/close?wait=false` | 触发 Soul 更新 |
| 6. 展示 Soul | 前端管理台 | `GET /v1/soul` | 展示用户画像、记忆、护栏 |
| 7. 导出 Soul | 前端管理台 | `GET /v1/soul/export` | 导出快照 |
| 8. 查看事件 | 前端管理台 | `GET /v1/events?limit=50` | 查看变更记录 |

---

## 5. 公共请求头

| 参数名 | 必填 | 示例 | 说明 |
| --- | --- | --- | --- |
| `Authorization` | 是 | `Bearer <user_token>` | 用户 JWT。Engram 根据 token 解析 `user_id` 并隔离 Soul 空间 |
| `Content-Type` | POST/PATCH 必填 | `application/json` | 请求体格式 |

鉴权说明：

| 模式 | token 规则 |
| --- | --- |
| 生产 JWT 模式 | AI Brain 转发用户真实 JWT，Engram 验签后取 `user_id`，回退 `sub` |
| 本地 dev 模式 | 可用 `Bearer <user_id>`，前提是 Engram 未启用 JWT 公钥校验 |

---

## 5.1 Soul 更新闭环接口示例

这些接口通常由 AI Brain 后端自动调用，用于把对话沉淀进 Soul。普通聊天前端不直接调用，但 Soul 链路排查时需要知道完整请求和响应。

### 5.1.1 开会话

请求示例：

```http
POST /v1/sessions HTTP/1.1
Host: engram.nxin.com
Authorization: Bearer <user_token>
Content-Type: application/json
Accept: application/json

{
  "host_ref": "2a0f5d79-1111-4222-8333-abcdef123456"
}
```

响应示例：

```json
{
  "session_id": "5e1c4d2a-1111-4222-8333-abcdef123456"
}
```

### 5.1.2 同步一轮对话

请求示例：

```http
POST /v1/sessions/5e1c4d2a-1111-4222-8333-abcdef123456/turns HTTP/1.1
Host: engram.nxin.com
Authorization: Bearer <user_token>
Content-Type: application/json
Accept: application/json

{
  "user_msg": "请记住：我看经营报表时希望先给结论，再给数据口径。",
  "assistant_msg": "好的，我会记住：以后看经营报表时先给结论，再补充数据口径。",
  "turn_idx": 1
}
```

响应示例：

```json
{
  "keypoints_added": 1
}
```

### 5.1.3 关闭会话并触发 Soul 巩固

请求示例：

```http
POST /v1/sessions/5e1c4d2a-1111-4222-8333-abcdef123456/close?wait=false HTTP/1.1
Host: engram.nxin.com
Authorization: Bearer <user_token>
Accept: application/json
```

响应示例：

```json
{
  "accepted": true
}
```

如果调用方不传 `wait=false` 并选择同步等待，响应会返回巩固统计：

```json
{
  "promoted": 1,
  "reinforced": 0,
  "merged": 0,
  "synthesized": 0,
  "promoted_core": 0,
  "reconciled": 0,
  "forgotten": 0
}
```

## 6. 获取 Soul 画像

### 6.1 基本信息

| 项目 | 内容 |
| --- | --- |
| 接口说明 | 获取当前用户的 Soul 聚合视图，包括画像、记忆条目和行为护栏 |
| 请求方式 | `GET` |
| 接口地址 | `/v1/soul` |
| 鉴权 | 需要 Engram 用户 `Authorization` |

### 6.2 响应参数

| 参数名 | 类型 | 说明 |
| --- | --- | --- |
| `narrative` | string | 用户画像叙述，用于展示“系统如何理解这个用户” |
| `engrams` | array | 长期记忆条目列表 |
| `guardrails` | string | 行为护栏文本，约束助手回答方式 |

`engrams` 单条字段：

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `id` | string | 记忆 ID |
| `category` | string | 记忆类别，如 `identity`、`preference`、`constraint`、`note` |
| `content` | string | 记忆内容 |
| `tier` | string | 记忆层级：`raw`、`insight`、`core` |
| `trust` | number | 可信度，范围 0 到 1 |
| `salience` | number | 重要度，范围 0 到 1 |
| `status` | string | 状态：`active`、`superseded`、`archived` |

### 6.3 请求示例

```http
GET /v1/soul HTTP/1.1
Host: engram.nxin.com
Authorization: Bearer <user_token>
```

### 6.4 响应示例

```json
{
  "narrative": "用户是一位经营管理者，关注存栏、成本和异常归因，偏好先给结论再给数据口径。",
  "engrams": [
    {
      "id": "mem_1",
      "category": "preference",
      "content": "回答经营问题时优先给结论，再给依据。",
      "tier": "core",
      "trust": 0.91,
      "salience": 0.86,
      "status": "active"
    }
  ],
  "guardrails": "涉及排行榜时必须按真实数值严格排序；证据不足时明确说明。"
}
```

---

## 7. Soul 召回注入

### 7.1 基本信息

| 项目 | 内容 |
| --- | --- |
| 接口说明 | 按当前问题从 Soul 中召回相关长期记忆，返回可直接注入 prompt 的文本 |
| 请求方式 | `POST` |
| 接口地址 | `/v1/recall` |
| 鉴权 | 需要 Engram 用户 `Authorization` |
| AI Brain 调用点 | `/brain/chat` 生成前 |

### 7.2 请求参数

| 参数名 | 类型 | 必填 | 默认值 | 说明 |
| --- | --- | --- | --- | --- |
| `query` | string | 是 | 无 | 当前用户问题 |
| `k` | number | 否 | Engram 默认 | 期望召回条数 |
| `session_id` | string | 否 | 无 | 传入后同时召回本会话 Trace；不传只召回长期 Soul |

### 7.3 响应参数

| 参数名 | 类型 | 说明 |
| --- | --- | --- |
| `injected_text` | string | 可直接拼入模型 prompt 的记忆文本；无相关记忆时为空字符串 |

### 7.4 请求示例

```http
POST /v1/recall HTTP/1.1
Host: engram.nxin.com
Authorization: Bearer <user_token>
Content-Type: application/json
Accept: application/json

{
  "query": "按我的习惯，帮我看一下这个报表",
  "k": 8,
  "session_id": "5e1c4d2a-1111-4222-8333-abcdef123456"
}
```

### 7.5 响应示例

```json
{
  "injected_text": "【关于该用户的长期记忆，请在作答时遵循】：\n- 用户偏好先给结论，再补充数据口径\n- 用户关注存栏、成本和异常预警"
}
```

### 7.6 AI Brain 当前实现说明

| 规则 | 说明 |
| --- | --- |
| 每轮短会话 | `/brain/chat` 每轮都会 `open_session`，但不持久化 Engram `session_id` |
| recall 不传 `session_id` | 当前稳定召回长期 Soul，不召回刚创建空会话的 Trace |
| best-effort | Engram 超时、非 2xx 或解析失败只记录日志，不中断聊天 |
| 不改变 SSE 结构 | Soul 只影响 prompt，不会新增专门的 SSE 事件 |

---

## 8. 导出 Soul 快照

### 8.1 基本信息

| 项目 | 内容 |
| --- | --- |
| 接口说明 | 导出当前用户 Soul 快照，用于备份、调试或管理台下载 |
| 请求方式 | `GET` |
| 接口地址 | `/v1/soul/export` |
| 鉴权 | 需要 Engram 用户 `Authorization` |

### 8.2 响应参数

| 参数名 | 类型 | 说明 |
| --- | --- | --- |
| `profile` | string | 用户画像文本 |
| `engrams` | array | 记忆条目 |
| `rules` | array | 行为规则列表 |

`rules` 单条字段：

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `rule` | string | 行为规则内容 |
| `scope` | string | 规则适用范围 |

### 8.3 请求示例

```http
GET /v1/soul/export HTTP/1.1
Host: engram.nxin.com
Authorization: Bearer <user_token>
Accept: application/json
```

### 8.4 响应示例

```json
{
  "profile": "用户关注经营指标和异常归因，偏好结论先行。",
  "engrams": [
    {
      "id": "mem_1",
      "category": "preference",
      "content": "回答经营问题时优先给结论"
    }
  ],
  "rules": [
    {
      "rule": "排行榜必须按真实数值严格降序",
      "scope": "data"
    }
  ]
}
```

---

## 9. Soul 变更事件

### 9.1 基本信息

| 项目 | 内容 |
| --- | --- |
| 接口说明 | 查询当前用户最近的 Soul 与记忆变更事件 |
| 请求方式 | `GET` |
| 接口地址 | `/v1/events?limit=50` |
| 鉴权 | 需要 Engram 用户 `Authorization` |

### 9.2 查询参数

| 参数名 | 类型 | 必填 | 默认值 | 说明 |
| --- | --- | --- | --- | --- |
| `limit` | number | 否 | 服务默认 | 返回事件数量上限 |

### 9.3 响应字段

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `event_type` | string | 事件类型，如 `soul.added`、`memory.updated` |
| `ref_id` | string | 关联记忆、规则或 Soul 对象 ID |
| `payload` | object | 事件载荷 |
| `created_at` | string | 事件创建时间 |

### 9.4 请求示例

```http
GET /v1/events?limit=50 HTTP/1.1
Host: engram.nxin.com
Authorization: Bearer <user_token>
Accept: application/json
```

### 9.5 响应示例

```json
[
  {
    "event_type": "soul.added",
    "ref_id": "mem_1",
    "payload": {
      "content": "回答经营问题时优先给结论"
    },
    "created_at": "2026-06-29T09:30:00Z"
  }
]
```

---

## 10. Soul 相关记忆编辑

Soul 页面如果需要编辑或删除具体记忆，应调用 Engram 记忆管理接口。

| 用途 | 方法 | 路径 | 说明 |
| --- | --- | --- | --- |
| 列出记忆 | `GET` | `/v1/memory` | 获取 Soul 下全部记忆条目 |
| 编辑记忆 | `PATCH` | `/v1/memory/{id}` | 修改记忆内容 |
| 删除记忆 | `DELETE` | `/v1/memory/{id}` | 归档或删除记忆 |

### 10.1 列出 Soul 记忆

请求示例：

```http
GET /v1/memory HTTP/1.1
Host: engram.nxin.com
Authorization: Bearer <user_token>
Accept: application/json
```

响应示例：

```json
[
  {
    "id": "mem_1",
    "category": "preference",
    "content": "回答经营问题时优先给结论，再给数据口径。",
    "tier": "core",
    "trust": 0.91,
    "salience": 0.86,
    "status": "active",
    "created_at": "2026-06-29T09:00:00Z",
    "updated_at": "2026-06-29T09:30:00Z"
  }
]
```

### 10.2 编辑 Soul 记忆

请求参数：

| 参数名 | 类型 | 必填 | 说明 |
| --- | --- | --- | --- |
| `content` | string | 是 | 新记忆内容 |

请求示例：

```http
PATCH /v1/memory/mem_1 HTTP/1.1
Host: engram.nxin.com
Authorization: Bearer <user_token>
Content-Type: application/json
Accept: application/json

{
  "content": "回答经营分析时先给结论，再补充数据口径、时间范围和异常项。"
}
```

响应示例：

```json
{
  "ok": true
}
```

### 10.3 删除 Soul 记忆

请求示例：

```http
DELETE /v1/memory/mem_1 HTTP/1.1
Host: engram.nxin.com
Authorization: Bearer <user_token>
Accept: application/json
```

响应示例：

```json
{
  "ok": true
}
```

---

## 11. 与 AI Brain 内部画像的关系

| 场景 | 行为 |
| --- | --- |
| `ENGRAM_BASE` 已配置 | `/brain/chat` 使用 Engram Soul，不使用内部 `memory_profile` 或内部行为规则注入 |
| `ENGRAM_BASE` 未配置 | `/brain/chat` 使用内部 `memory_kv`、`memory_profile`、`behavior_rules` |
| 内部画像更新 | 可通过 `POST /brain/memory/consolidate` 触发，响应中返回 `profile` |
| Soul 管理台 | 应优先使用 Engram `/v1/soul`、`/v1/soul/export`、`/v1/events` |

内部巩固请求与响应示例：

请求示例：

```http
POST /brain/memory/consolidate HTTP/1.1
Host: ace.nxin.com
Authorization: Bearer <user_token>
Accept: application/json
```

响应示例：

```json
{
  "message": "",
  "status": 1,
  "data": {
    "ok": true,
    "profile": "用户关注经营指标和异常归因。"
  }
}
```

---

## 12. 错误响应

Engram 接口通常返回 JSON 错误对象，具体 HTTP 状态码以 Engram 服务为准。常见场景如下：

| HTTP 状态码 | 场景 | 处理建议 |
| --- | --- | --- |
| 401 | token 缺失、过期、验签失败 | 检查前端是否透传真实用户 JWT，反代是否保留 `Authorization` |
| 404 | 访问非本人记忆或不存在的记忆 | 前端提示资源不存在或已删除 |
| 422/400 | 参数错误 | 检查 `query`、`content` 等必填字段 |
| 5xx | Engram 服务异常 | 聊天链路应降级继续；管理台可提示稍后重试 |

---

## 13. 前端接入约定

1. Soul 页面读取 `GET /v1/soul` 展示画像、记忆和护栏。
2. 导出或备份使用 `GET /v1/soul/export`。
3. 需要增量刷新或审计时调用 `GET /v1/events?limit=50`。
4. 编辑、删除具体记忆时使用 `/v1/memory/{id}`，不要调用 AI Brain 内部 `/brain/memory*` 去改 Engram 记忆。
5. 普通聊天页不需要直接调用 Soul 接口；`/brain/chat` 会在后端生成前调用 `/v1/recall` 注入 Soul。
6. 当前 `/brain/chat` 的 Engram recall 不传 `session_id`，因此 Soul 是跨会话长期记忆视图，不包含刚创建短会话中的 Trace。
