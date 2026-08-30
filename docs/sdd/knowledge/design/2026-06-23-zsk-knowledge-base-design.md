# 管理后台 ZSK 知识库接入设计方案

## 1. 背景与目标

知识中台（WeKnora / ZSK）已提供用户可见知识库列表接口（见 [`接口文档.md`](./接口文档.md) §2）。**管理端拉取 ZSK 候选列表采用 CAS Cookie 用户态认证**（`cas_t_sid`、`_cas_t_uid`，与管理后台登录态一致），由浏览器经 agenticorcha-console-service 代理转发至 ZSK，**不使用**前端直连 ZSK 域名。agenticorcha-console-service 侧 LLM 通道（`Zxh2Channel`、`FastChannelRequestBuilder`）已支持通过 `msgInput.knowledge_base_ids` 写入 `zsk_knowledge` 参数，但**管理端尚未支持将 ZSK 知识库登记进本地 `knowledge_base` 池**，运营无法像自建 / RAGFlow 一样统一管理、筛选、绑定数字人。

**目标：**

- 管理后台「知识库管理」页（`nxin-manage-back-ui/src/views/digital/knowledge/index.vue`）增加 **ZSK 知识库导入**能力。
- 调用 ZSK 列表接口拉取当前登录用户可见库，支持**多选**写入本地 `knowledge_base`，`base_type = 3`。
- **去重、幂等、部分失败**等行为明确，避免重复导入与脏数据。
- 与现有数字人绑定、会话召回链路对齐（登记 → 绑定 → 运行时注入 `knowledge_base_ids`）。

**不在本期范围：**

- 在 agenticorcha-console-service 内上传 / 编辑 ZSK 知识内容（内容生命周期在 ZSK 平台）。
- 调用 ZSK 侧删除知识库 API（本地仅解除登记与数字人绑定）。

---

## 2. 现状分析

### 2.1 数据模型（已有，无需改表）

`knowledge_base` 表关键字段（见 `KnowledgeBase.java`、`KnowledgeBaseDao.xml`）：

| 字段 | 自建 (1) | RAGFlow (2) | ZSK (3) |
|------|----------|-------------|---------|
| `knowledge_name` | 用户输入，英文唯一 | 用户输入，英文唯一 | **= ZSK `id`（UUID）**，与 `business_id` 相同 |
| `knowledge_title` | 展示标题 | 展示标题 | **= ZSK `name`**（中文标题） |
| `business_id` | 空或与 name 相同 | RAGFlow dataset `id` | **= ZSK `id`（UUID）** |
| `base_type` | 1 | 2 | **3** |
| `belong_type` | 0/1/2 | 0/1/2 | **0（农信知识库）** |
| `encode_title_only` | 必填 | 不用 | 不用（默认 1 即可） |

**ZSK 字段映射（与线上一致，见管理端列表示例）：**

| ZSK 接口字段 | 本地字段 | 管理端列表列 |
|--------------|----------|--------------|
| `id` | `knowledge_name`、`business_id` | **知识库名称** |
| `name` | `knowledge_title` | **知识库标题** |
| — | `base_type = 3` | **知识库类型** → `zsk` |
| — | `belong_type = 0` | **知识库所属类型** → 农信知识库 |

**线上样例（`base_type=3`，`belong_type=0`）：**

| knowledge_id | knowledge_title | knowledge_name / business_id | base_type |
|--------------|-----------------|------------------------------|-----------|
| 51 | 市场事件档案 | `5ced7f22-1408-4ea7-8a8b-add446cc52df` | 3 |
| 55 | 农业法律与行政法规与标准 | `8b6bfe3e-9346-4453-87e1-6d303ca7651e` | 3 |

说明：

- `knowledge_name` 存 **带连字符的 UUID**（36 字符），满足 `varchar(40)` 与「英文」约束；**不再**使用 `zsk_` 前缀派生名。
- `knowledge_name` 与 `business_id` **同值**，会话侧 `knowledge_base_ids`、缓存 V3 的 `id` 均取该 UUID。
- 唯一约束 `uk_name_status (knowledge_name, status)`：同一 ZSK id 在 `status=1` 下只能登记一次；与 `business_id` 去重等价。

`digital_knowledge` 关联表不变：数字人通过 `knowledge_id` 绑定池中记录。

### 2.2 后端现状

| 模块 | 现状 | 缺口 |
|------|------|------|
| `DigitalHumanKnowledgeServiceImpl.addKnowledgeBase` | 仅处理 `baseType` 1、2；其它类型打日志后仍 `insert`（**bug 风险**） | 增加 `baseType=3` 分支：不调外部创建 API，只写库 |
| `deleteKnowledgeBase` | 1、2 调外部删除；其它返回「不支持」 | 3：**仅删本地记录**，不调 ZSK |
| `importKnowledge` | 1、2 支持 | 3：拒绝并提示「请在 ZSK 平台维护内容」 |
| `updateKnowledgeBase` | 仅改 `knowledge_title` | 3：允许改标题（或 UI 禁编辑，与现前端一致） |
| `getKnowledgeCacheInfoByHumanIdV3` | `id` ← `business_id`，`type` ← `base_type` | ZSK 登记后**已兼容** |
| `Zxh2Channel` / FastChannel | 从 **`msgInput`** 读 `knowledge_base_ids` | **未**从数字人绑定自动合并 ZSK id（见 §5） |
| ZSK HTTP 代理 | 无 | 需新增（见 §4.1） |

### 2.3 前端现状

**知识库管理页** `src/views/digital/knowledge/index.vue`：

- 筛选项 `knowledgeBaseType` 仅 1、2；`zsk` 选项被注释（约 L234）。
- 列表操作已对 `baseType === 3` **禁用**编辑、上传、删除（约 L63–70）——与 ZSK「只登记、不维护内容」一致；**删除应改为允许**（仅删本地登记，见 §4.4）。
- `parseKnowledgeBaseType`（`src/utils/knowledge.ts`）已支持 `3 → zsk`。

**数字人知识库组件** `src/components/Digital/Knowledge/index.vue`：

- 筛选已含 `zsk知识库 (3)`，绑定流程复用 `pageList` + `human/add`，**登记进池后即可选用**。

### 2.4 类型枚举约定

| baseType | 含义 | 前端文案 |
|----------|------|----------|
| 1 | 自建向量库 | 自建知识库 |
| 2 | RAGFlow | ragflow知识库 |
| 3 | ZSK / WeKnora | zsk知识库 |

### 2.5 认证方式（管理端 → ZSK 列表）— 初版（已修订）

> **初版（v1）**：列表经 agenticorcha-console-service 代理转发 BMS CAS Cookie（`GET .../zsk/candidates`）。  
> **现版（v2，已实现）**：**列表改由管理端浏览器直连 ZSK**，用户可在弹窗选择 ZSK 认证方式；agenticorcha-console-service 仅提供 `imported-ids` 与 `import`。

### 2.6 认证方式（v2：前端直连 ZSK 列表）

与 [`接口文档.md`](./接口文档.md) §1.1 对齐；**用户在导入弹窗选择一种 ZSK 认证**，列表按该身份返回可见库。

| 认证方式（UI 可选） | 请求 | 说明 |
|---------------------|------|------|
| **ZSK Cookie**（默认） | `withCredentials: true` → `{VITE_APP_ZSK_API}/api/v1/knowledge-bases/user` | 用户已在 ZSK 门户 CAS 登录；需 ZSK 配置 CORS 允许 BMS 域名 |
| **Bearer Token** | `Authorization: Bearer <JWT>` | 用户在 ZSK 获取 JWT，sessionStorage 暂存（勿写进 `VITE_*`） |
| **API Key** | `X-API-Key: <key>` | 租户级密钥，弹窗输入、sessionStorage 暂存 |

**agenticorcha-console-service 仍负责：**

| 接口 | 认证 | 作用 |
|------|------|------|
| `GET .../zsk/imported-ids` | BMS CAS | 返回本地已登记 `business_id[]`，前端合并 `alreadyImported` |
| `POST .../zsk/import` | BMS CAS | 批量写入 `knowledge_base`（不变） |

**废弃（保留 fallback）：**

- `GET .../zsk/candidates` — 后端代理列表，标记 `@Deprecated`。

**前置条件：**

- ZSK / 网关需为 BMS 域名配置 CORS（Cookie 模式需 `Allow-Credentials`）。
- 环境变量 `VITE_APP_ZSK_API`（仅域名，如 `https://zsk.t.nxin.com`）。

```mermaid
sequenceDiagram
    participant Browser as 管理后台浏览器
    participant ZSK as ZSK WeKnora
    participant CS as agenticorcha-console-service

    Browser->>ZSK: GET /knowledge-bases/user<br/>（用户所选 Bearer/Cookie/API Key）
    ZSK-->>Browser: { success, data }
    Browser->>CS: GET .../zsk/imported-ids（BMS CAS）
    CS-->>Browser: businessId[]
    Browser->>Browser: 合并 alreadyImported，多选
    Browser->>CS: POST .../zsk/import
```

---

## 3. 业务流程

### 3.1 管理端：导入 ZSK 知识库（v2）

```mermaid
sequenceDiagram
    participant Admin as 管理后台
    participant ZSK as ZSK WeKnora
    participant CS as agenticorcha-console-service

    Admin->>Admin: 选择 ZSK 认证方式
    Admin->>ZSK: GET /api/v1/knowledge-bases/user
    ZSK-->>Admin: { success, data: [...] }
    Admin->>CS: GET .../zsk/imported-ids
    CS-->>Admin: 已登记 businessId[]
    Admin->>Admin: 多选未导入项
    Admin->>CS: POST .../zsk/import { items }
    CS-->>Admin: { successCount, skipCount, failures[] }
```

### 3.2 数字人绑定（已有）

登记后的 ZSK 记录与自建 / RAGFlow 相同：在数字人详情「知识库」Tab 从分页列表勾选 → `POST .../human/{humanId}/add`。

### 3.3 会话召回（需补齐，见 §5）

数字人绑定 ZSK 库后，应在 Webhook 处理阶段将 `business_id` 合并进 `msgInput.knowledge_base_ids`，供 `Zxh2Channel` / FastChannel 使用。

---

## 4. 接口设计

### 4.1 查询 ZSK 候选列表

**v2（现行）：前端直连 ZSK**

- 路径：`GET {VITE_APP_ZSK_API}/api/v1/knowledge-bases/user?include_shared={bool}`
- 认证：用户在弹窗选择 Cookie / Bearer / API Key（见 §2.6）
- 实现：`nxin-manage-back-ui/src/utils/zskRequest.ts` → `fetchZskKnowledgeBases`

**v1（废弃 fallback）：后端代理**

**路径：** `GET /api/manage/v1/digital/knowledge/zsk/candidates`（`@Deprecated`）

### 4.1.1 查询本地已登记 ZSK id（v2 新增）

**路径：** `GET /api/manage/v1/digital/knowledge/zsk/imported-ids`

**鉴权：** BMS CAS（与现有管理端一致）

**响应 `data`：** `string[]`，为 `knowledge_base.business_id`（`base_type=3` 且 `status=1`）

前端与 ZSK 列表合并，设置 `alreadyImported = importedSet.has(item.id)`。

---

### 4.1.2 查询 ZSK 候选列表（v1 代理，已废弃）

**路径：** `GET /api/manage/v1/digital/knowledge/zsk/candidates`

| 参数 | 类型 | 必填 | 说明 |
|------|------|------|------|
| `include_shared` | boolean | 否 | 默认 `true`，对应 ZSK `include_shared` |

**后端行为：**

1. 读取 Apollo 配置 `zsk.domain`（示例：`https://zsk.t.nxin.com`），请求  
   `GET {zsk.domain}/api/v1/knowledge-bases/user?include_shared={bool}`。
2. 请求头：`Cookie: <来自管理端请求的 CAS Cookie，含 cas_t_sid、_cas_t_uid>`。  
   若 Cookie 为空 → 直接 `SysResult.fail("未携带 CAS 登录信息")`，不调用 ZSK。  
   可选：Apollo `zsk.api.key` 作为 **服务端兜底** `X-API-Key`（非前端路径）。
3. 解析 ZSK 响应 `{ success, data: [...] }`；`success != true` 或 HTTP 非 2xx → `SysResult.fail`（401/403 映射为 §2.5 提示文案）。
4. 查询本地 `knowledge_base` 中 `base_type = 3 AND status = 1` 的 `business_id`（与 `knowledge_name` 同值）集合，为每条候选附加：
   - `alreadyImported: boolean`
   - `localKnowledgeId: number | null`（已导入时返回）

**响应 `data` 元素（VO）：**

| 字段 | 来源 | 说明 |
|------|------|------|
| `businessId` | ZSK `id` | 写入 `business_id` 与 `knowledge_name` |
| `name` | ZSK `name` | 写入 `knowledge_title` |
| `type` | ZSK `type` | 原样透传，列表展示 |
| `visibility` | ZSK `visibility` | 原样透传 |
| `knowledgeCount` | ZSK `knowledge_count` | 可选展示 |
| `chunkCount` | ZSK `chunk_count` | 可选展示 |
| `isOwner` | ZSK `is_owner` | 可选展示 |
| `memberRole` | ZSK `member_role` | 共享库场景 |
| `alreadyImported` | 本地计算 | 去重 UI |
| `localKnowledgeId` | 本地 | 已导入时 |

### 4.2 批量导入 ZSK 知识库（新增）

**路径：** `POST /api/manage/v1/digital/knowledge/zsk/import`

**鉴权：** 仅 agenticorcha-console-service 管理端 CAS 登录即可；**不再次调用 ZSK**（入库字段来自 §4.1 已选候选或请求体中的 `businessId` + `name`）。

**请求体：**

```json
{
  "items": [
    {
      "businessId": "5fd65106-fdf8-40c7-9f97-60966a080773",
      "name": "多智能体混合底座"
    }
  ]
}
```

| 字段 | 必填 | 说明 |
|------|------|------|
| `items` | 是 | 至少 1 条 |
| `items[].businessId` | 是 | ZSK 知识库 ID，非空 UUID 字符串 |
| `items[].name` | 是 | 标题，写入 `knowledge_title` |

**服务端处理（逐条，幂等）：**

```
FOR each item IN items:
  IF businessId 为空 → failures += { businessId, reason: "ID为空" }; CONTINUE
  IF EXISTS knowledge_base WHERE (business_id = businessId OR knowledge_name = businessId)
                            AND base_type = 3 AND status = 1
     → skipCount++; CONTINUE   // 幂等跳过（name 与 business_id 同值，任一命中即可）
  INSERT knowledge_base (
    knowledge_name  = businessId,      // ZSK id
    knowledge_title = item.name,       // ZSK name
    business_id     = businessId,      // ZSK id
    base_type       = 3,
    belong_type     = 0,               // 农信知识库
    status          = 1,
    create_by, update_by, create_name, update_name
  )
  successCount++
RETURN { successCount, skipCount, failures }
```

**响应示例：**

```json
{
  "code": 0,
  "msg": "ok",
  "data": {
    "successCount": 2,
    "skipCount": 1,
    "failures": [
      { "businessId": "bad-id", "reason": "名称冲突" }
    ]
  }
}
```

前端：若 `successCount > 0` 提示成功并刷新列表；`skipCount > 0` 可 Toast「x 条已存在已跳过」；`failures` 非空逐条展示。

### 4.3 ZSK 入库字段赋值（与线上一致）

自建 / RAGFlow 由运营手填 `knowledge_name`（英文）；ZSK **导入时系统赋值**，规则如下：

| 写入字段 | 值 | 说明 |
|----------|-----|------|
| `knowledge_name` | `item.businessId` | ZSK 知识库 `id`（UUID，带 `-`） |
| `business_id` | `item.businessId` | 与 `knowledge_name` **相同** |
| `knowledge_title` | `item.name` | ZSK 知识库 `name`（可为中文，≤40 字） |
| `base_type` | `3` | ZSK |
| `belong_type` | `0` | 农信知识库 |
| `encode_title_only` | `1` | 默认即可，ZSK 不使用 |

**示例（写入后管理端展示）：**

```text
knowledge_title = "市场事件档案"
knowledge_name  = "5ced7f22-1408-4ea7-8a8b-add446cc52df"
business_id     = "5ced7f22-1408-4ea7-8a8b-add446cc52df"
base_type       = 3
belong_type     = 0
```

管理端列表：**标题列** = `knowledge_title`，**名称列** = UUID（即 ZSK id），与现网 id 51、55 一致。

### 4.4 删除 ZSK 登记记录（调整现有接口）

**路径：** 沿用 `DELETE /api/manage/v1/digital/knowledge/base/del`

**`baseType = 3` 行为：**

1. 校验是否绑定数字人（现有 `selectHumanNameStr` 逻辑不变）。
2. **不调用** ZSK / RAGFlow / 自建删除 API。
3. 物理删除或 `status=0`（与现网 1、2 保持一致，当前为物理 delete）。
4. 清理 `digital_knowledge` 关联（现有逻辑已有 `deleteByKnowledgeId`）。

**前端：** 对 `baseType === 3` **开放删除按钮**（当前误禁用，需改回可用）。

### 4.5 现有接口行为补充

| 接口 | baseType=3 |
|------|------------|
| `POST .../base/add` | **禁止**前端直接调用创建 ZSK（统一走 `zsk/import`）；若误入则 `SysResult.fail("请使用 ZSK 导入接口")` |
| `PUT .../base/edit` | 仅允许改 `knowledge_title`（可选：完全禁止，与 UI 禁编辑一致） |
| `POST .../base/import` | 返回「ZSK 知识库请在知识中台维护文档」 |
| `POST .../base/pageList` | 支持 `baseType=3` 筛选（已支持） |

### 4.6 Apollo 配置（新增）

| Key | 说明 | 示例 |
|-----|------|------|
| `zsk.domain` | ZSK 服务根 URL | `https://zsk.t.nxin.com` |
| `zsk.api.key` | 可选，**仅服务端** Cookie 不可用时的 `X-API-Key` 兜底 | （密钥，勿下发前端） |

> 管理端正常链路依赖 **CAS Cookie 转发**；`zsk.api.key` 不参与浏览器请求。

---

## 5. 运行时：数字人绑定 → `knowledge_base_ids`

### 5.1 问题

`Zxh2Channel.handleParams` 仅从 **`webhookVo.msgInput`** 解析 `knowledge_base_ids`，不会读取数字人已绑定的 ZSK 库。管理端只完成「登记 + 绑定」时，**会话仍不会走 ZSK 召回**。

### 5.2 建议方案（本期一并实现）

在 Webhook 入参组装处（如 `Zxh2Channel` 构建 params 前，或统一 `MsgInputKnowledgeSupport`）：

1. 查询数字人绑定知识库：`knowledgeBaseDao.selectHumanBaseList(humanId)`。
2. 过滤 `base_type == 3` 且 `business_id` 非空。
3. 合并到 `msgInput`：
   - 若 `msgInput` 无 `knowledge_base_ids` → 设为绑定库 id 数组。
   - 若已有 → **并集去重**（门户显式指定 + 数字人绑定）。
4. 后续现有逻辑写入 `zsk_knowledge` / FastChannel `use_kb`。

**注意：** 自建 (1) / RAGFlow (2) 仍走原有 `knowledge_base` / `knowledgeType` 分支，与 ZSK 并行不互斥。

### 5.3 缓存

绑定变更时已调用 `deleteKnowledgeApiCache(humanId)`；若运行时合并逻辑带缓存，需在绑定时失效。

---

## 6. 去重与边界情况

| 场景 | 策略 |
|------|------|
| 同一 ZSK `businessId` 重复导入 | `skipCount++`，幂等成功 |
| 候选列表已导入项 | `alreadyImported=true`，前端默认不可选或灰色 |
| 同批 `items` 内重复 `businessId` | 服务端去重后只处理一次 |
| ZSK 列表接口 401/403 | Cookie 未转发或账号无 ZSK 权限 → 按 §2.5 提示重新登录或联系管理员 |
| ZSK 域不可达 | 提示配置 / 网络错误，不写入部分数据 |
| 导入后 ZSK 侧重命名 | 本地 `knowledge_title` 不自动同步（二期可做「同步」按钮调 candidates 刷新标题） |
| 删除登记 | 不影响 ZSK 平台数据；已绑定数字人需先解绑 |
| `knowledge_name`（UUID）与自建 / RAGFlow 英文名冲突 | 极低概率；UUID 格式与运营手填名不同 |
| ZSK `name` 超过 40 字 | 入库前截断或 `fail` 并提示（与 `knowledge_title` 字段长度一致） |

### 6.1 DAO 补充

新增（建议）：

```sql
-- KnowledgeBaseDao
selectByBusinessId(@Param("businessId") String businessId,
                   @Param("baseType") Integer baseType,
                   @Param("status") Boolean status)
```

用于导入幂等与 `alreadyImported` 批量查询（`business_id IN (...)`）。

**索引建议（可选）：** `knowledge_base(business_id, base_type)` 组合索引，数据量增大后加速去重。

---

## 7. 前端设计（nxin-manage-back-ui）

### 7.1 知识库管理页改动

| 项 | 说明 |
|----|------|
| 筛选 | `knowledgeBaseType` 增加 `{ value: 3, label: 'zsk知识库' }` |
| 工具栏 | 新增按钮「导入 ZSK 知识库」（权限码建议 `knowledge:common:add`） |
| 操作列 | `baseType===3`：**禁用**编辑、上传；**启用**删除 |
| 新建弹窗 | 不提供 `baseType=3`（ZSK 仅能通过导入） |

### 7.2 导入 Dialog（v2）

- 认证方式：Cookie / Bearer / API Key（sessionStorage 记忆，不含密钥进 bundle）
- 打开时：`fetchZskKnowledgeBases` + `reqListZskImportedIds` 并行
- 表格多选，已导入行不可选
- 确定 → `POST .../zsk/import`

### 7.3 API 封装

- `src/utils/zskRequest.ts` — 直连 ZSK 列表
- `reqListZskImportedIds()` — 本地已登记 id
- `reqImportZskKnowledge()` — 入库（不变）

### 7.4 类型（`src/api/digital/type/index.ts`）

补充 `KnowledgeBase.baseType`、`businessId`；新增 `ZskKnowledgeCandidate` 等（按需）。

---

## 8. 后端实现清单

| 序号 | 任务 | 文件 / 模块 |
|------|------|-------------|
| 1 | Apollo `zsk.domain` / `zsk.api.key` | 配置中心 |
| 2 | `ZskKnowledgeUtils` 或扩展 `KnowledgeBaseUtils`：HTTP 调 ZSK 列表 | `common/utils` |
| 3 | `KnowledgeBaseDao.selectByBusinessId` / `selectByBusinessIds` | Dao + XML |
| 4 | `GET zsk/candidates`、`POST zsk/import` | `KnowledgeManageController` |
| 5 | `listZskCandidates`、`importZskKnowledgeBases`（`knowledge_name` = `business_id` = ZSK id） | `DigitalHumanKnowledgeService(Impl)` |
| 6 | 修正 `addKnowledgeBase`：`baseType=3` 拒绝；`else` 分支禁止 silent insert | `DigitalHumanKnowledgeServiceImpl` |
| 7 | `deleteKnowledgeBase`：`baseType=3` 仅删本地 | 同上 |
| 8 | `importKnowledge`：`baseType=3` 明确 fail | 同上 |
| 9 | 运行时合并 ZSK `business_id`（= `knowledge_name`）→ `msgInput.knowledge_base_ids` | `Zxh2Channel` 或独立 Support |
| 10 | 单元测试：字段映射、导入幂等、合并逻辑 | `core/src/test/...` |

---

## 9. 测试计划

### 9.1 后端

- [ ] candidates：Mock ZSK 返回 3 条，本地已导入 1 条 → `alreadyImported` 正确。
- [ ] import：写入后 `knowledge_name`、`business_id` 均为 ZSK `id`，`knowledge_title` 为 ZSK `name`，`belong_type=0`。
- [ ] import：同 `businessId` 连续两次 → 第二次 `skipCount=1`。
- [ ] import：批量 5 条含 1 条非法 → `successCount=4`，`failures` 含 1 条。
- [ ] delete：绑定数字人的 ZSK 登记不可删；解绑后可删。
- [ ] 会话：数字人绑定 2 个 ZSK 库，空 `msgInput` → params 含 `zsk_knowledge.knowledge_base_ids` 长度 2。

### 9.2 前端

- [ ] 导入 Dialog 多选、已导入不可选。
- [ ] 列表筛选 baseType=3 仅 ZSK 记录。
- [ ] ZSK 行无编辑 / 上传，删除可用。

### 9.3 联调

- [ ] 联调：管理端已 CAS 登录 → `candidates` 能拉到与 ZSK 门户一致的可见库列表。
- [ ] 联调：清 Cookie / 未登录 → `candidates` 返回明确失败，不 silent 空列表。
- [ ] 数字人绑定 ZSK 库 → 门户 / Webhook 发问 → 模型侧收到 `zsk_knowledge`。

---

## 10. 与现有文档关系

- ZSK 外部 HTTP 契约：[`接口文档.md`](./接口文档.md)。
- 门户 `msgInput.knowledge_base_ids` 说明：[`api-portal-ai-brain-frontend.md`](../接口文档/api-portal-ai-brain-frontend.md) §2。
- 项目总览 §6.5 / §13.2 需在实现完成后补充 **baseType=3** 说明。

---

## 11. 实施顺序建议

1. **后端** DAO + import/candidates + 修正 add/delete/import 分支（可独立联调 Postman）。
2. **后端** 运行时 `knowledge_base_ids` 合并（否则绑定无效果）。
3. **前端** 导入 Dialog + 列表筛选 / 操作列修正。
4. **联调** ZSK 测试域 + 数字人绑定 + 会话验证。

---

**文档版本：** 2026-06-23（v2 前端直连 ZSK 列表）  
**状态：** 已实现（v2 前端直连 + imported-ids）
