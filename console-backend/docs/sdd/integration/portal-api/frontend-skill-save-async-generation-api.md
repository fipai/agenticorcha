# 门户技能创建/编辑 — 前端接口对接文档

> 依据设计文档：[2026-plan-skill-save-async-generation.md](../../digital/function/2026-plan-skill-save-async-generation.md)  
> 后端 Controller：`FunctionCreatePortalController`（`/api/portal/v1/skill/create`）  
> **路径 canonical**：以 Controller `@PostMapping` / `@GetMapping` 为准（保存为 **`/saveAndUpdate`**，非 `/save`）。  
> 适用页面：技能创建/编辑页（分类、归属、资源选择、Prompt、试运行、创建技能）

---

## 1. 整体架构流程图

前端需理解：**保存与 SSE 解耦，数据库是唯一真相源**。异步任务只负责调第三方写库；SSE 只负责把库中状态推给浏览器。用户断线、重连、关页后再进，都以 **查库 + SSE 重连** 恢复，不依赖内存中的任务引用。

```mermaid
flowchart TB
    subgraph FE["前端（浏览器）"]
        UI[创建/编辑页]
        ES["EventSource<br/>GET /status/:code/stream"]
    end

    subgraph BE["agenticorcha-console-service"]
        CTRL[FunctionCreatePortalController]
        SAVE[FunctionPortalCreateService<br/>saveOrUpdate]
        ASYNC[AsyncProcessDescService<br/>@Async 生成 process_desc]
        FIX[fixIfStaleGenerating<br/>三方查询 + 超时兜底]
        REG[SseEmitterRegistry<br/>本机 SSE + Redis Pub/Sub]
    end

    subgraph EXT["第三方（预留）"]
        GEN[process_desc 生成 API]
        QUERY[任务状态查询 API]
    end

    DB[(function_detail<br/>function_property<br/>关联表)]

    UI -->|POST /saveAndUpdate| CTRL
    CTRL --> SAVE
    SAVE -->|state=3 写库| DB
    CTRL -->|触发异步| ASYNC
    ASYNC --> GEN
    ASYNC -->|成功 state=4 / 失败 state=5| DB
    ASYNC --> REG

    UI -->|建立连接| ES
    ES --> CTRL
    CTRL --> FIX
    FIX --> QUERY
    FIX --> DB
    CTRL -->|state=3 注册等待| REG
    REG -->|status / result 事件| ES
    ES --> UI

    UI -->|"GET /detail/:code"| CTRL
    CTRL --> FIX
    CTRL --> DB

    UI -->|POST /publish| CTRL
    CTRL -->|state→1| DB
```

---

## 2. 状态流转图

技能以系统 **`code`**（UUID）作为对外主键，**不用 `functionId`** 调门户创建相关接口。

```mermaid
stateDiagram-v2
    [*] --> DEVELOPING: 历史/其他入口 state=2
    DEVELOPING --> GENERATING: POST /saveAndUpdate
    GENERATION_FAILED --> GENERATING: 重新 POST /saveAndUpdate
    GENERATION_COMPLETE --> GENERATING: 再次 POST /saveAndUpdate（重新生成）

    GENERATING --> GENERATION_COMPLETE: 异步成功 / 三方 query SUCCESS
    GENERATING --> GENERATION_FAILED: 异步失败 / 三方 query FAILED / 超时兜底(15min)

    GENERATION_COMPLETE --> PUBLISHED: POST /publish
    PUBLISHED --> [*]

    note right of GENERATING
        state=3
        前端：全页按钮冻结 + SSE 等待
    end note

    note right of GENERATION_COMPLETE
        state=4
        可展示 processDesc，可发布
    end note

    note right of GENERATION_FAILED
        state=5
        展示失败，可重试保存
    end note
```

### 状态码对照表

| state | 枚举 | 含义 | 列表标签建议 |
|------:|------|------|-------------|
| -1 | DELETED | 已删除 | — |
| 0 | INACTIVE | 已下线 | 已下线 |
| 1 | PUBLISHED | 已发布 | 已发布 |
| 2 | DEVELOPING | 开发中 | 开发中 |
| 3 | GENERATING | 技能生成中 | 技能生成中... |
| 4 | PRELIMINARY_CREATED | 技能初步创建完成 | 待验证/待发布 |
| 5 | CREATION_COMPLETE | 技能创建完成 | 技能创建完成 |
| 6 | CREATION_FAILED | 创建失败 | 创建失败 |

---

## 3. 主流程时序图（新建技能）

对应 UI：**点击「创建技能」/「保存」** 后的完整链路。

```mermaid
sequenceDiagram
    autonumber
    participant U as 用户
    participant FE as 前端
    participant API as 后端 API
    participant DB as 数据库
    participant ASYNC as 异步任务
    participant TP as 第三方

    U->>FE: 填写表单，点击「创建技能」
    FE->>FE: 校验必填（name、englishName 等）
    FE->>API: POST /saveAndUpdate（code 为空=新建）
    API->>DB: saveOrUpdate，state 强制设为 3
    API->>ASYNC: generateProcessDescAsync（不阻塞响应）
    API-->>FE: { code, state: 3 }

    FE->>FE: 记录 code；禁用保存/发布/取消编辑等按钮
    FE->>FE: 展示「生成中」Loading
    FE->>API: EventSource GET /status/{code}/stream

    API->>DB: 查 state，fixIfStaleGenerating
    alt state 仍为 3
        API-->>FE: SSE event: status { state:3, stateDesc:"生成中" }
        Note over FE,API: 连接保持，最长 10 分钟
    else 已变为 4/5/1
        API-->>FE: SSE event: result { state, processDesc? }
        API-->>FE: 连接关闭
    end

    ASYNC->>TP: generateProcessDesc
    TP-->>ASYNC: processDesc 或失败
    ASYNC->>DB: 写 process_desc，state→4 或 5
    ASYNC->>API: SSE push result 并关闭连接

    API-->>FE: SSE event: result { state:4, processDesc:"..." }
    FE->>FE: 关闭 EventSource；启用按钮；展示 processDesc

    U->>FE: 点击「发布」
    FE->>API: POST /publish { code }
    API->>DB: state→1
    API-->>FE: success
```

---

## 4. 用户退出后重新进入

```mermaid
flowchart TD
    A[从列表/链接打开编辑页] --> B["GET /detail/:code"]
    B --> C{返回 state}

    C -->|3 生成中| D[展示 Loading + 禁用按钮]
    D --> E["建立 SSE /status/:code/stream"]
    E --> F{SSE 结果}
    F -->|result state=4| G[展示 processDesc，启用按钮]
    F -->|result state=5| H[失败提示，可重试保存]
    F -->|status state=3| I[继续等待异步推送]

    C -->|4 生成完成| G
    C -->|5 生成失败| H
    C -->|2 开发中| J[正常编辑态]
    C -->|1 已发布| K[走已发布管理流程]
```

**要点：** `GET /detail/{code}` 在 `state=3` 时会执行 `fixIfStaleGenerating`（先查第三方任务状态，再 15 分钟超时兜底），返回的 `state` 可能已从 3 变为 4 或 5，前端应以接口返回值为准，不要只用本地缓存。

---

## 5. SSE 连接决策流程（后端逻辑，前端需知晓结果）

```mermaid
flowchart TD
    START["GET /status/:code/stream"] --> LOAD[按 code 查 function_detail]
    LOAD --> FIX[fixIfStaleGenerating]
    FIX --> CHECK{当前 state}

    CHECK -->|4 生成完成| R4[推送 result，含 processDesc，立即关闭]
    CHECK -->|5 生成失败| R5[推送 result，无 processDesc，立即关闭]
    CHECK -->|1 已发布| R1[推送 result，立即关闭]
    CHECK -->|3 生成中| WAIT[注册 SSE，先推 status 事件]

    WAIT --> ASYNC{异步任务完成?}
    ASYNC -->|是| PUSH[推送 result，关闭连接]
    ASYNC -->|断线| RECON[浏览器自动重连]
    RECON --> START
```

### SSE 事件说明

| event 名 | 触发时机 | data 字段（JSON 字符串） |
|----------|----------|-------------------------|
| `status` | `state=3` 且需等待异步 | `state`, `stateDesc` |
| `result` | 终态（4/5/1）或异步完成 | `state`, `stateDesc`, `processDesc`（成功时有） |
| `error` | code 不存在等错误 | `msg` |

**连接特性：**

- 超时：**10 分钟**（`SseEmitter` 配置）
- 重连：浏览器 `EventSource` 自动重连；后端对首次连接与重连**逻辑相同**（均查 DB + fixIfStaleGenerating）
- 多实例：后端通过 Redis Pub/Sub 跨实例推送，前端无感
- 无活跃连接时：异步任务仍会写 DB；用户下次 `GET /detail` 或重连 SSE 即可拿到最新 state

---

## 6. 通用约定

### 6.1 Base URL 与鉴权

| 项 | 说明 |
|----|------|
| 前缀 | `/api/portal/v1/skill/create` |
| 鉴权 | CAS 登录，`withCredentials: true` 携带 Cookie |
| 未登录 | `SysResult.code !== 0`，`msg`: `"用户未登录"` |

### 6.2 统一响应体 `SysResult`

```json
{
  "code": 0,
  "msg": "操作成功",
  "data": {}
}
```

| code | 含义 |
|------|------|
| 0 | 成功 |
| 非 0 | 失败，`msg` 为错误文案（直接展示给用户） |

### 6.3 对外主键

- 创建/编辑/发布/SSE：**一律使用系统 `code`**（后端新建时 UUID 生成）
- **不要使用 `functionId`** 调用本模块四个核心接口
- 英文名称 **`englishName`** 由用户手动填写，与系统 `code` 不同

---

## 7. 核心接口

### 7.1 保存技能（创建 / 更新）

**`POST /api/portal/v1/skill/create/saveAndUpdate`**

保存后 **强制 `state=3`（生成中）**，并触发异步生成 `process_desc`。

#### 请求体 `SkillSaveRequest`

| 字段 | 类型 | 必填 | 说明 |
|------|------|:----:|------|
| `code` | string | 更新必填 | **空=新建**；非空=按 code 更新 |
| `name` | string | ✅ | 技能名称 |
| `englishName` | string | 新建✅ | 英文名称，用户填写；编辑不传则沿用库中值 |
| `ownerType` | number | 建议传 | 数据归属：`1` 系统 / `2` 个人；`ownerId` 后端写入 |
| `description` | string | | 描述 |
| `icon` | string | | 图标 URL |
| `prompt` | string | | 技能提示词 |
| `roleDefinition` | string | | 角色定义 |
| `instruction` | string | | 操作说明 |
| `homepageFunctionRelationIdList` | number[] | | 首页分类 id → `function_relation` |
| `toolIds` | number[] | | 关联工具 id 列表 |
| `datasetIds` | string[] | | 关联数据集 id 列表 |
| `resourceBindType` | number | | `1` 仅工具 / `2` 仅数据集 / `3` 工具+数据集 |
| `businessTypeCode` | string | | 业务分类编码 |
| `introduce` | string | | 介绍 |
| `frequentQuestions` | string[] | | 常见问题 |
| `greeting` | string | | 问候语 |
| `skillExecuteType` | number | | 执行类型 |

#### englishName 校验规则

- 不能为空（新建）
- 长度 ≤ 100
- 不能含中文
- 同一 `ownerType` + `ownerId` 下唯一

#### 请求示例（新建）

```json
{
  "name": "猪场出栏分析",
  "englishName": "pig_slaughter_analysis",
  "ownerType": 2,
  "description": "分析猪场出栏数据",
  "icon": "https://example.com/icon.png",
  "prompt": "你是养殖数据分析助手...",
  "homepageFunctionRelationIdList": [12],
  "toolIds": [101, 102],
  "datasetIds": ["ds-001", "ds-002"],
  "resourceBindType": 3
}
```

#### 成功响应 `data`

```json
{
  "code": "a1b2c3d4-e5f6-7890-abcd-ef1234567890",
  "state": 3
}
```

#### 常见失败 `msg`

| msg | 场景 |
|-----|------|
| 用户未登录 | 未带登录态 |
| 技能名称不能为空 | `name` 为空 |
| 英文名称不能为空 | 新建且未传 `englishName` |
| 英文名称不能含有中文 | 格式校验 |
| 英文名称长度不能超过100 | 格式校验 |
| 英文名称不能重复 | 同归属下重复 |
| 数据归属类型无效 | `ownerType` 非 1/2 |
| 技能不存在 | 更新时 code 无效 |

#### 前端保存后必做

1. 保存返回的 `data.code`（新建后用于详情、SSE、发布）
2. **立即禁用**保存、发布、取消编辑等（`state=3` 全冻结，见 §9）
3. 建立 SSE 连接等待 `result`
4. 不要假设 `processDesc` 在 save 响应里返回

---

### 7.2 查询技能详情（编辑回显）

**`GET /api/portal/v1/skill/create/detail/{code}`**

#### 路径参数

| 参数 | 说明 |
|------|------|
| `code` | 系统 code |

#### 成功响应 `data`：`SkillSaveRequest`

与保存入参字段对齐，并额外包含（`READ_ONLY`，保存请求体传了也会忽略）：

| 字段 | 类型 | 说明 |
|------|------|------|
| `state` | number | 当前状态（可能经 fixIfStaleGenerating 修正） |
| `processDesc` | string | 标准流程 Markdown，`state=4` 时有值 |

#### 响应示例

```json
{
  "code": 0,
  "msg": "操作成功",
  "data": {
    "code": "a1b2c3d4-e5f6-7890-abcd-ef1234567890",
    "name": "猪场出栏分析",
    "englishName": "pig_slaughter_analysis",
    "ownerType": 2,
    "description": "分析猪场出栏数据",
    "prompt": "你是养殖数据分析助手...",
    "homepageFunctionRelationIdList": [12],
    "toolIds": [101, 102],
    "datasetIds": ["ds-001"],
    "resourceBindType": 3,
    "state": 4,
    "processDesc": "## 标准流程\n\n1. 获取数据..."
  }
}
```

#### 前端进入编辑页

```text
1. GET /detail/{code}
2. 根据 state 渲染 UI（§9）
3. 若 state === 3 → 建立 SSE，等待 result
4. 若 state === 4 → 展示 processDesc，发布按钮可用
5. 若 state === 5 → 展示失败，允许重新保存
```

---

### 7.3 发布技能

**`POST /api/portal/v1/skill/create/publish`**

#### 请求体

```json
{
  "code": "a1b2c3d4-e5f6-7890-abcd-ef1234567890"
}
```

#### 业务规则

| 当前 state | 结果 |
|-----------|------|
| 3 生成中 | 拒绝：`技能流程生成中，请等待完成后再发布` |
| 1 已发布 | 拒绝：`技能已发布，无需重复操作` |
| 4 / 5 / 2 等 | 成功，`state → 1` |

#### 成功响应

```json
{ "code": 0, "msg": "操作成功", "data": null }
```

---

### 7.4 删除技能

**`POST /api/portal/v1/skill/create/delete`**

#### 请求体

```json
{
  "code": "a1b2c3d4-e5f6-7890-abcd-ef1234567890"
}
```

#### 业务规则

| 归属 | 行为 |
|------|------|
| 系统级（`owner_type` 系统） | 物理删除 + `publishDeleted` + 缓存失效 |
| 个人级 | 逻辑删除（`state=-1`），同名可复活为 update |

需登录；`code` 必填。成功返回 `SysResult.success`。

---

### 7.5 SSE 订阅生成状态（设计态，**当前未暴露 HTTP 端点**）

> **源码事实（2026-07-06）**：`SseEmitterRegistry` / Redis PubSub 已实现，但 **`FunctionCreatePortalController` 尚无 `GET .../status/{code}/stream`**。前端请用 **`GET /api/portal/v1/skill/create/detail/{code}`** 轮询 `state` / `processDescEmpty`；以下 SSE 协议为设计文档保留，落地后路径以 Controller 为准。

**`GET /api/portal/v1/skill/create/status/{code}/stream`**（待实现）

> 注意：这是 **SSE 流**，不是普通 JSON 接口；`axios` 不适用，请用原生 `EventSource` 或 `@microsoft/fetch-event-source`。

#### 请求

| 项 | 说明 |
|----|------|
| Method | GET |
| Path | `/api/portal/v1/skill/create/status/{code}/stream` |
| Credentials | `withCredentials: true`（Cookie 鉴权） |
| Header | 重连时浏览器自动带 `Last-Event-ID`（可选，后端仅打日志） |

#### 事件 payload 解析

**`status` 事件（等待中）**

```json
{ "state": 3, "stateDesc": "生成中" }
```

**`result` 事件（终态）**

```json
{
  "state": 4,
  "stateDesc": "生成完成",
  "processDesc": "## 标准流程\n..."
}
```

```json
{ "state": 5, "stateDesc": "生成失败" }
```

**`error` 事件**

```json
{ "msg": "技能不存在" }
```

#### 前端 EventSource 示例

```typescript
function subscribeSkillGeneration(code: string, handlers: {
  onStatus?: (data: { state: number; stateDesc: string }) => void
  onResult?: (data: { state: number; stateDesc: string; processDesc?: string }) => void
  onError?: (msg: string) => void
}) {
  const url = `/api/portal/v1/skill/create/status/${encodeURIComponent(code)}/stream`
  const es = new EventSource(url, { withCredentials: true })

  es.addEventListener('status', (e) => {
    handlers.onStatus?.(JSON.parse(e.data))
  })

  es.addEventListener('result', (e) => {
    const data = JSON.parse(e.data)
    handlers.onResult?.(data)
    es.close()
  })

  es.addEventListener('error', (e: MessageEvent) => {
    if (e.data) {
      try {
        const { msg } = JSON.parse(e.data)
        handlers.onError?.(msg)
      } catch { /* 网络错误等 */ }
    }
    es.close()
  })

  es.onerror = () => {
    // 浏览器会自动重连；若需手动控制可在此判断
  }

  return () => es.close()
}
```

#### SSE 与 save 的调用顺序

```text
POST /saveAndUpdate 成功
  → 拿到 code
  → 立即 new EventSource(/status/{code}/stream)
  → 收到 result 后关闭连接
```

**不要**在 save 之前建立 SSE（尚无 code）。

---

## 7.5 三方结果推送（服务端对服务端，前端无需对接）

三方生成完成后 **HTTP POST** 本服务回调，前端仍只通过 **SSE** 或 **GET /detail** 感知结果。

| 项 | 说明 |
|----|------|
| 路径 | `POST /api/portal/v1/skill/create/process-desc/callback` |
| 鉴权 | 不经 CAS；仅允许内网 IP 访问 |
| 请求体 | `{ functionId, code, status: "SUCCESS\|FAILED\|RUNNING", processDesc? }` |

前端同学只需了解：保存后 state 变 3，等 SSE `result` 即可；回调由后端与三方联调。

---

## 8. 创建页辅助接口（资源选择 / 列表）

以下接口与核心四接口同 Controller，创建页左侧「选择资源」、顶部分类下拉会用到。

| 方法 | 路径 | 说明 |
|------|------|------|
| GET | `/homepage/category/all` | 首页技能分类字典（顶部分类下拉） |
| POST | `/home/dataset/options-tree` | 数据集树；body 需 `groupId` |
| POST | `/home/options-tree` | 可 @ 技能/工具权限树；body 需 `groupId` |
| POST | `/page/homepage/category` | 技能商店分页列表（含 state，用于列表标签） |
| POST | `/page/my` | 当前用户已开通技能分页 |
| POST | `/detail` | **旧接口**，按 `functionId` 查详情；本需求编辑页请用 `GET /detail/{code}` |

### 8.1 数据集树 `POST /home/dataset/options-tree`

```json
{ "groupId": 123456 }
```

需登录；`groupId` 不能为空。

### 8.2 技能商店列表 `POST /page/homepage/category`

列表项含 `state` 字段，建议展示：

| state | 标签文案 |
|------:|---------|
| 3 | 生成中... |
| 4 | 待发布 |
| 5 | 生成失败 |

---

## 9. 状态与 UI 控件映射

设计文档约定：**`state=3` 时全部冻结**。

| state | 保存 | 发布 | 编辑表单 | 删除 | 页面表现 |
|------:|:----:|:----:|:--------:|:----:|---------|
| 2 开发中 | ✅ | ✅ | ✅ | ✅ | 正常编辑 |
| 3 生成中 | ❌ | ❌ | ❌ | ❌ | 全页 Loading，SSE 等待 |
| 4 生成完成 | ✅ | ✅ | ✅ | ✅ | 展示 `processDesc` 预览区 |
| 5 生成失败 | ✅ | ✅ | ✅ | ✅ | 错误提示 + 可重试保存 |
| 1 已发布 | — | — | — | — | 已发布流程，非本页主路径 |

### 推荐页面状态机（前端本地）

```mermaid
stateDiagram-v2
    [*] --> Idle: 进入页面
    Idle --> LoadingDetail: GET /detail/:code
    LoadingDetail --> Editing: state in (2,4,5)
    LoadingDetail --> Generating: state=3

    Editing --> Generating: 用户点击保存 POST /saveAndUpdate
    Generating --> Success: SSE result state=4
    Generating --> Failed: SSE result state=5

    Success --> Published: POST /publish 成功
    Failed --> Generating: 用户修改后再次保存

    Generating --> Generating: SSE 断线自动重连
```

---

## 10. 故障场景与前端处理

| 场景 | 现象 | 前端处理 |
|------|------|---------|
| 保存后网络闪断 | EventSource 断开 | 依赖浏览器自动重连；或根据 `code` 重新 `GET /detail` + 重建 SSE |
| 用户关页再打开 | 本地无 SSE | `GET /detail/{code}` 读 state；3 则重建 SSE |
| 生成成功但 SSE 未收到 | DB 已是 4 | 重进详情或 SSE 重连会收到 `result` state=4 |
| 服务重启任务丢失 | 超 15 分钟后 state→5 | 详情/SSE 返回 state=5，提示「生成失败，请重新保存」 |
| 三方已完成本地仍 3 | 打开详情或 SSE | 后端 query 同步为 4，前端收到 `processDesc` |
| SSE 10 分钟超时 | 连接关闭 | 轮询 `GET /detail/{code}` 或提示用户刷新 |
| 发布时仍在生成 | API 失败 | 展示 `技能流程生成中，请等待完成后再发布` |

---

## 11. TypeScript 类型建议

可与 `nxin-manage-back-ui` 中 `src/api/digital/type/function.ts` 对齐扩展：

```typescript
/** 与后端 FunctionDetailStateEnum 一致 */
export const FUNCTION_DETAIL_STATE = {
  DELETED: -1,
  INACTIVE: 0,
  PUBLISHED: 1,
  DEVELOPING: 2,
  GENERATING: 3,
  PRELIMINARY_CREATED: 4,
  CREATION_COMPLETE: 5,
  CREATION_FAILED: 6
} as const

export interface SkillSaveRequest {
  code?: string
  name: string
  englishName?: string
  ownerType?: number
  description?: string
  icon?: string
  prompt?: string
  roleDefinition?: string
  instruction?: string
  homepageFunctionRelationIdList?: number[]
  toolIds?: number[]
  datasetIds?: string[]
  resourceBindType?: number
  businessTypeCode?: string
  introduce?: string
  frequentQuestions?: string[]
  greeting?: string
  skillExecuteType?: number
}

/** GET /detail 响应；state、processDesc 仅读 */
export interface SkillDetailResponse extends SkillSaveRequest {
  state: number
  processDesc?: string
}

export interface SkillSaveResult {
  code: string
  state: number
}

export interface ProcessDescSsePayload {
  state: number
  stateDesc: string
  processDesc?: string
}
```

---

## 12. 前端对接检查清单

- [ ] 新建：`code` 不传；`englishName`、`name` 必填
- [ ] 编辑：`code` 传系统 code；`englishName` 可不传（沿用原值）
- [ ] 保存成功后用返回的 `code` 建 SSE，不等待 save 响应里的 `processDesc`
- [ ] `state=3` 时禁用保存、发布及表单编辑
- [ ] SSE 监听 `status` 与 `result`；收到 `result` 后关闭 EventSource
- [ ] `result.state===4` 时渲染 `processDesc`（Markdown）
- [ ] `result.state===5` 时展示失败，允许用户改表单后再次 save
- [ ] 发布只传 `{ code }`，且仅在 `state=4`（或业务允许的非 3/1 态）启用
- [ ] 进入编辑页先 `GET /detail/{code}`，再按 state 决定是否 SSE
- [ ] 列表页对 state 3/4/5 展示对应标签
- [ ] 所有请求 `withCredentials: true`
- [ ] 失败时展示 `SysResult.msg`，不自行猜测错误文案

---

## 13. 联调顺序建议

1. `GET /homepage/category/all` + 资源树接口 — 确认左侧资源可选
2. `POST /saveAndUpdate` 新建 — 确认返回 `code` + `state:3`
3. `EventSource /status/{code}/stream` — 确认先 `status` 后 `result`，含 `processDesc`
4. `GET /detail/{code}` — 确认字段与 save 入参对齐且 `processDesc` 已落库
5. `POST /publish` — 确认 `state→1`
6. 模拟断网重连 — 确认仍能拿到终态
7. `POST /saveAndUpdate` 更新同一 `code` — 确认再次进入 `state=3` 并重新生成

---

*文档版本：与 plan-skill-save-async-generation 实现对齐（2026-06-09）*
