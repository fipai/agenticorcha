# AI 数据集中台（DataHub）· 部门对接文档（简洁版）

> 版本：v1.0　|　编制日期：2026-06-03　|　编制：李 辉　|　适用：需要接入 DataHub 检索取数能力的业务部门 / 前端 / Agent
>
> 一句话：传一句自然语言问题，DataHub 自动找到对应数据集、补齐参数、调上游取数，并以 **SSE 流式** 把进度和数据返回给你。

---

## 1. 接入前须知

| 项 | 说明 |
|---|---|
| **服务形态** | 服务内的 `datahub` 模块，所有接口前缀 `/datahub/*` |
| **基础地址** | 生产：`https://ed.nxin.com`，接口即 `https://ed.nxin.com/datahub/*`。
| **认证方式** | JWT（RS256），与 AI大脑 完全一致。请求头 `Authorization: Bearer <token>` |
| **权限/可见性** | 由 token 内解析"用户可见哪些数据集，与权限中心口径一致；无需调用方处理 |
| **数据隔离** | `group_id / enterprise_id / user_id` 由取数层自动注入上游，按集团/单位返回数据，**调用方不传这些参数** |
| **内容类型** | 请求 `application/json`；响应 `text/event-stream`（SSE） |

> ⚠️ `/datahub/resolve` 需具备数据集中台菜单权限（受安全白名单控制），接入前请联系平台侧开通。

---

## 2. 核心接口

### 2.1 `POST /datahub/resolve` —— 主入口（SSE）

自然语言提问 → 检索 → 选数据集 → 抽参 → 取数 → 流式返回。

**请求体**

```json
{
  "query": "今年1到3月各猪场断奶成本",   // 必填，用户的自然语言问题
  "session_id": "会话ID",                // 必填，会话标识（同一会话保持一致）
  "prefer_output": "table",              // 可选，期望输出形式（提示用）
  "dataset_id": "可选"                    // 可选，调用方已自选数据集时直接传，跳过检索直达取数
}
```

**行为分支（自动选择）**

1. **传了 `dataset_id`** → 校验可见性后直达取数（先发 `selected.preset`）。
2. **命中缓存**（同用户同问题）→ 直达取数（先发 `cache.hit`）。
3. **常规检索** → 编码 → 召回 → 精排，按置信度决策：
   - 高置信 → 直接选定并取数；
   - 中置信 → 返回 `disambiguation` 候选，请用户二选一后调 `/resolve/confirm`；
   - 低置信/无可见候选 → 返回 `disambiguation`（请澄清或新建）。

### 2.2 `POST /datahub/resolve/confirm` —— 消歧确认（SSE）

收到 `disambiguation` 后，用户选定某个候选，用其 `dataset_id` 调本接口，从该数据集直达取数。请求体同上，**`dataset_id` 必填**。

### 2.3 `GET /datahub/datasets/{id}` —— 查询数据集元信息

返回该数据集的可读名称、描述、样例问题、参数定义（`param_schema`），便于前端展示或自助选择。

### 2.4 `GET /datahub/ping` —— 健康检查

返回 `pong`。

---

## 3. SSE 事件说明

响应为标准 SSE：每条形如 `event: <名称>\ndata: <JSON>\n\n`。所有事件 `data` 均带 `ms`（自请求起的毫秒耗时）。

| 事件 | 时机 | data 主要字段 |
|---|---|---|
| `cache.hit` | 命中缓存直达 | `dataset_id`, `name` |
| `selected.preset` | 调用方自选数据集直达 | `dataset_id`, `name` |
| `retrieving` | 召回中 | `stage:"recall"` |
| `ranked` | 精排完成 | `top`(前3候选), `confidence` |
| `disambiguation` | 需用户二选一/澄清 | `candidates`(含 `description`/`sample_questions`), `reason` |
| `selected` | 已选定数据集并抽参 | `dataset_id`, `name`, `used_params`, `param_source` |
| `fetching` | 取数中 | `dataset_id` |
| `data` | **上游数据返回（核心结果）** | `dataset_id`, `body`(上游原始响应) |
| `done` | 流程结束 | `dataset_id`, `used_params` |
| `error` | 任一阶段出错 | `stage`, `message` |

**典型成功事件序列**

```
retrieving → ranked → selected → fetching → data → done
```

**需消歧时**

```
retrieving → ranked → disambiguation
（用户选定后，调用方再请求 /resolve/confirm）→ selected → fetching → data → done
```

---

## 4. 对接示例

```bash
# 生产 BASE=https://ed.nxin.com
curl -N -X POST "https://ed.nxin.com/datahub/resolve" \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"query":"今年1到3月各猪场断奶成本","session_id":"sess-001"}'
```

前端（伪代码）：

```js
const res = await fetch(`${BASE}/datahub/resolve`, {
  method: "POST",
  headers: { Authorization: `Bearer ${token}`, "Content-Type": "application/json" },
  body: JSON.stringify({ query, session_id: sessionId }),
});
// 用 EventSource 解析器读取流，按 event 名分支：
//   disambiguation -> 弹候选列表让用户选 -> 用所选 dataset_id 调 /resolve/confirm
//   data           -> 拿 data.body 渲染表格/图表
//   error          -> 提示 error.message
```

---

## 5. 约定与注意

- **参数无需调用方关心**：日期/月份、数组（多选猪场）、布尔、分页等由平台按 `param_schema` 从问题中抽取并归一化；租户身份参数由取数层自动注入。
- **务必处理 `disambiguation`**：中/低置信场景需要二次确认，否则拿不到数据。
- **以 `data` 事件为准**：`body` 即上游接口原始响应（不做计算字段/LLM 二次加工），由调用方自行渲染。
- **超时**：补富/取数链路较长时单请求可能数十秒，客户端勿过早断开 SSE 连接。
- **错误**：统一通过 `error` 事件返回，`stage` 标识出错环节（embed/meta/params/fetch/preset 等）。

---

