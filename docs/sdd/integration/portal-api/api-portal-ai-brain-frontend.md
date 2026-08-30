# 门户 AI 大脑 — 前端接口说明

本文档对应门户端（`/api/portal/v1/...`）中与 **AI 大脑技能**、**常用指令** 相关的接口，来源：

- `FunctionAIBrainPortalController` — 技能分类、列表、详情、首页可 @ 选项、数据集树
- `CommandAiBrainPortalController` — AI 大脑常用指令分组与 CRUD

---

## `msgInput` 组装逻辑（猪小慧 2.0：`Zxh2Channel`）

下发对话 / Webhook 时，若走 **猪小慧 2.0**（`RoleType.ZXH2`），后端用 `WebhookVo.msgInput` 承载 **一段 JSON 字符串**。整体行为分三块：**并入本轮用户消息**、**拼模型侧 AI 大脑参数**、**其它通道字段**。其中 **AI 大脑专用补参** 在 `com.nxin.chatbot.llm.service.channel.Zxh2Channel#assembleAiBrainParams`。

### 1）`msgInput` 是什么

- 类型：**字符串**，内容为 **合法 JSON 对象**（非法则 `parseObject` 会异常）。
- 在 `Zxh2Channel#handleParams`（及 `handleParamsChatChannel`）中：先组「最新一条用户消息」`newQuestion`（含 `role`、`content`、可选 `fileUrl`/`fileType`），若 `msgInput` 非空，则 **`newQuestion.putAll(JSONObject.parseObject(msgInput))`**，即 **msgInput 里的所有键值都会合并到该条 `user_chats` 元素的顶层**。

### 2）`assembleAiBrainParams`：何时生效、如何决定模型参数

仅在 **数字人为 ZXH2** 且已执行 `handleParams` 里「技能 / function_skills_info」分支时调用。方法内 **无条件** 先写入默认值，再按需覆盖：

| 模型参数键 | 默认值 | 含义 |
|------------|--------|------|
| `at_general_skill_info` | `{}` | 用户 **@ 的单个** 技能元信息 |
| `general_skills_info` | `[]` | 用户选中的 **多个** 技能元信息列表 |
| `at_dataset_meta_list` | `[]` | **@ 的** 数据集元信息列表 |
| `dataset_meta_list` | `[]` | **选中的**（非 @）数据集元信息列表 |

随后解析 `msgInput`（`JSONObject.parseObject(webhookVo.getMsgInput())`）。**建议 ZXH2 场景始终传入非空 JSON 字符串（至少 `{}`）**，避免 `null` 与解析结果在下游 `containsKey` 上的兼容问题。

**仅当** 同时满足：

- JSON 中存在 **`sourceKey`**
- 且 `sourceKey === "ai_brain"`（与 `FunctionCategoryEnum.AI_BRAIN.getCode()` 一致）

才会按 AI 大脑逻辑填充上述四者；否则 **保持默认空对象/空数组**，不会报错退出。

在 `sourceKey === "ai_brain"` 时，还会使用 **`datasetToken`**（字符串）：拉取技能 `FunctionSkillMetaInfo`、调用 `apiSetClient.getDatasetMetaListForSkillMetabase` 拉数据集元数据时作为鉴权/租户上下文（具体语义以后端实现为准）。

#### 获取 `datasetToken`（开放平台「架构 PDPI」）

前端（或 BFF）需在 **已登录门户** 的上下文中请求开放平台网关上的 PDPI 接口，从响应里取出 token，再写入 `msgInput.datasetToken`。

- **路径（示例基座，环境以实际网关为准）**  
  `GET` [`https://open.t.nxin.com/api/nxin.architecture.pdpi/1.0`](https://open.t.nxin.com/api/nxin.architecture.pdpi/1.0)  
  等价路径：`/api/nxin.architecture.pdpi/1.0`（与 `ConstantConfig.OPEN_ARCHITECTURE_PDPI_PATH` 一致）。

- **Query 参数（开放平台入参配置摘要）**

| 参数名 | 类型 | 文档必填 | 含义 |
|--------|------|----------|------|
| `e` | string | 否 | 单位标识（示例 URL 中为具体单位 id） |
| `m` | string | 否 | 菜单标识 |
| `ce` | string | 否 | 子菜单标识（配置表中有；示例 URL 可不传） |
| `g` | string | 否 | 集团标识 |
| `open_req_src` | string | 否 | 请求来源标识（示例为 `pdpi`） |

示例（与开放平台配置一致，仅作格式参考）：

`https://open.t.nxin.com/api/nxin.architecture.pdpi/1.0?e=634086739144001721&m=2206231135580000109&g=957025251000000&open_req_src=pdpi`

- **鉴权**  
  须携带当前用户 **门户登录 Cookie**（与开放平台会话一致）。**未登录** 时接口会返回非成功业务码，例如 `code: 10011`、`msg` 为「未获取到登录信息」等，此时拿不到 token。

- **成功响应（与 `ArchitecturePrivilegesClient#fetchPdpiAccessToken` 解析一致）**  
  - 业务成功：`code === 200`（开放平台此处为 **HTTP 语义 200**，**不是**本系统 `SysResult` 的 `0`）。  
  - 取令牌：读取 **`data.token`** 字符串，作为 `msgInput` 里的 **`datasetToken`**。响应 `data` 中还可能包含 `token_type`、`expires_in` 等（以后端实际为准）。

- **与本仓库服务端代调的差异说明**  
  `ArchitecturePrivilegesClient` 在服务端代调时，使用配置的 `GATEWAY_URL` 拼接路径，Query 为 **`e=0`**、`**m**`、`**g**`、`**open_req_src=`** `URLEncode(Constants.PROJECT_NAME)`（当前工程为 `agenticorcha-console-service`），并传入 **完整 `Cookie` 请求头**。前端若按开放平台文档自行拼 URL，**`e` / `open_req_src` 可与示例或产品约定对齐**（如 `open_req_src=pdpi`），只要开放平台对该组合返回成功且 **`data.token`** 可用即可。

**技能（二选一优先级：`atSkillId` 优先于 `skillIds`）**

| msgInput 字段 | 条件 | 写入的模型参数 |
|---------------|------|----------------|
| `atSkillId` | 存在 | `at_general_skill_info` = `getFunctionSkillMetaInfo(Long.parseLong(atSkillId), datasetToken)` |
| `skillIds` | 无 `atSkillId` 但存在 `skillIds` | `general_skills_info` = 对逗号分隔 id 经 `listPublishedGeneralSkillsMetaInfo`（已发布过滤 + 同名消解） |
| 二者皆无 | | 打日志告警「传入的技能id列表为空」，保持默认 |

**数据集（二选一优先级：`atMetadataIds` 优先于 `metadataIds`）**

| msgInput 字段 | 条件 | 写入的模型参数 |
|---------------|------|----------------|
| `atMetadataIds` | 非空白字符串 | 按 **英文逗号** 拆成 id 列表 → `at_dataset_meta_list` = `getDatasetMetaListForSkillMetabase(..., datasetToken)` |
| `metadataIds` | 无 `atMetadataIds` 或为空，但 `metadataIds` 非空白 | `dataset_meta_list` = 同上接口结果 |
| 二者皆无/空 | | 打日志告警「传入的数据集id列表为空」，保持默认 |

说明：技能分支与数据集分支 **各自独立判断**，可同时带「@技能 + 数据集 id 列表」等组合。

### 3）同一份 `msgInput` 在其它位置的用途（便于前端一张表拼齐）

在 `handleParams` 中除 `assembleAiBrainParams` 外，同一解析结果还会参与：

- **`knowledge_base_ids` / `knowledge_ids`**：若存在且对应数组非空，会写入模型参数 **`zsk_knowledge`**（仅当有 `msgInput` 时解析）。
- **`expert_channel` / `exId`**：写入 **`env`**（专家分支等）；无 `expert_channel` 时默认 `expert_channel` 为 `"0"`。

### 4）前端拼装示例（结构示意）

**仅 AI 大脑会话且 @ 单个技能 + @ 数据集：**

```json
{
  "sourceKey": "ai_brain",
  "datasetToken": "<服务端下发的 token 或会话令牌>",
  "atSkillId": "123456",
  "atMetadataIds": "meta-1,meta-2",
  "expert_channel": "0"
}
```

**带多个技能 id（非 @ 单技能）：**

```json
{
  "sourceKey": "ai_brain",
  "datasetToken": "<token>",
  "skillIds": "10,20,30",
  "metadataIds": "a,b"
}
```

**知识库（走 zsk）时在同一个 JSON 上可加：**

```json
{
  "knowledge_base_ids": ["uuid-..."],
  "knowledge_ids": []
}
```

实际键名以后端 `WebhookVo` 入参及上游约定为准；上表与 `Zxh2Channel` 源码保持一致。

---

## 通用约定

### 统一响应 `SysResult`

| 字段 | 类型 | 说明 |
|------|------|------|
| `code` | `number` | `0` 成功；`-1` 失败（见 `Constants.SUCCESS` / `FAIL`） |
| `msg` | `string` | 提示文案 |
| `data` | `any` | 业务数据；失败时多为 `null` |

### 鉴权

上述接口均依赖门户登录态（与 `BaseController#getLoginUserBoId` 一致）。未登录时接口直接返回 `SysResult.fail("用户未登录")`（`code !== 0`），前端需按项目既有方式携带 Cookie / 会话（如 `withCredentials`）。

### 请求头

- `GET`：常规查询参数即可。
- `POST` / `PUT`：`Content-Type: application/json`。

---

## 一、AI 大脑技能（`FunctionAIBrainPortalController`）

**Base path：** `/api/portal/v1/skill/ai-brain`

### 1.1 查询首页技能全部分类

- **方法 / 路径：** `GET /api/portal/v1/skill/ai-brain/homepage/category/all`
- **说明：** 首页技能分类下拉/Tab 使用；数据来自 AI 大脑类型下的首页功能分类。
- **请求体：** 无。
- **成功 `data`：** `SysDictData[]`（后端由 `HomepageFunctionDetailVo` 映射生成，常用字段如下）

| 字段 | 说明 |
|------|------|
| `dictCode` | 分类主键（对应首页功能 `id`） |
| `dictLabel` | 分类名称 |
| `dictValue` | 分类编码 `code` |

> 注：`SysDictData` 上还有字典表其它字段，门户此场景主要使用前三个。

---

### 1.2 按首页分类分页查询技能列表（广场）

- **方法 / 路径：** `POST /api/portal/v1/skill/ai-brain/page/homepage/category`
- **鉴权：** 需要登录。
- **请求体：** `FunctionAIBrainParam`（JSON）

| 字段 | 类型 | 必填 | 说明 |
|------|------|------|------|
| `pageNum` | `number` | 否 | 页码，**从 1 开始**；默认 `1` |
| `pageSize` | `number` | 否 | 每页条数；默认 `10` |
| `homepageTypeCategory` | `string` | 视业务 | 首页分类编码（与 1.1 返回的 `dictValue` 对应） |
| `name` | `string` | 否 | 技能名称模糊（`function_detail.name`） |
| `keywords` | `string` | 否 | 名称或描述模糊（name / description） |
| `isFarm` | `boolean` | 否 | 是否场级 |
| `enterpriseId` | `number` | 否 | 企业 id |
| `groupId` | `number` | 否 | 集团 id |
| `type` | `number` | 否 | `1` 功能 `2` 技能 `3` 首页功能分类 |
| `homepageFunctionId` | `number` | 否 | 爱思首页功能 id |

> `boId` 由服务端根据登录用户写入，前端无需传。

- **成功 `data`：** `object`

| 字段 | 类型 | 说明 |
|------|------|------|
| `total` | `number` | 总条数 |
| `list` | `FunctionDetailVo[]` | 当前页列表 |

`FunctionDetailVo` 在 `FunctionDetail` 基础上扩展，除下表外还包含父类字段（如 `id`、`code`、`name`、`description`、`icon`、`humanId`、`state`、`order` 等）。扩展字段要点：

| 字段 | 说明 |
|------|------|
| `selected` | 是否已选中等业务态 |
| `categoryList` / `categoryNameStr` | 分类相关 |
| `homepageFunctionNameStr` / `homepageFunctionId` / `homepageFunctionCode` / `homepageFunctionOrder` / `homepageFunctionUpdateTime` | 首页功能分类展示 |
| `humanName` | 数字人名称 |
| `functionPropertyParam` | 属性参数对象 |
| `type` | `1` 功能 `2` 技能 |
| `businessTypeCode` / `businessTypeName` | 业务分类 |
| `dataPermissionName` / `dataPermissionDescription` | 数据权限文案 |
| `boundDigitalHumanNameStr` | 已绑定数字人名称串 |
| `availableDigitalHumanList` | 可开通数字人列表 |
| `relationType` / `homepageFunctionRelationIdList` | 与爱思首页关联 |
| `freeUse` | 是否免费 |
| `uniSphereExternalId` / `uniSphereBindingId` | UniSphere 绑定 |

---

### 1.3 当前用户已开通技能分页列表

- **方法 / 路径：** `POST /api/portal/v1/skill/ai-brain/page/my`
- **鉴权：** 需要登录。
- **请求体：** 与 **1.2** 相同（`FunctionAIBrainParam`），过滤为当前用户已授权技能后再分页。
- **成功 `data`：** 同 **1.2**：`{ total, list }`，`list` 元素为 `FunctionDetailVo`。

---

### 1.6 技能 / 功能详情

- **方法 / 路径：** `POST /api/portal/v1/skill/ai-brain/detail`
- **鉴权：** 需要登录。
- **请求体：**

| 字段 | 类型 | 必填 | 说明 |
|------|------|------|------|
| `functionId` | `number` | 是 | 功能/技能 id（即 `function_detail` 主键） |

- **成功 `data`：** `FunctionDetailVo`（结构见 **1.2**）。
- **失败示例：** `功能id不能为空`。


### 1.4 首页可 @ 的技能选项（按首页分类分组）

- **方法 / 路径：** `POST /api/portal/v1/skill/ai-brain/home/options`
- **鉴权：** 需要登录。
- **请求体：** `FunctionAIBrainParam`（常用：`name`、`keywords`、`isFarm`、`enterpriseId`、`groupId`、`type`、`homepageFunctionId`、`filterBoundSkill`、`humanId`）

| 字段 | 说明 |
|------|------|
| `filterBoundSkill` | 为 `true` 时只取已绑定技能，此时 **`humanId` 必填**，否则返回失败：`数字人id不能为空` |

- **成功 `data`：** `HomeFunctionOptionGroupVo[]`

| 字段 | 类型 | 说明 |
|------|------|------|
| `homepageFunctionNameStr` | `string` | 分组标题（首页功能分类名称） |
| `homepageFunctionId` | `number` | 首页功能分类 id |
| `homepageFunctionCode` | `string` | 首页功能分类编码 |
| `list` | `FunctionDetailVo[]` | 该组下的技能 |

---

### 1.5 首页数据集选项（权限树）

- **方法 / 路径：** `POST /api/portal/v1/skill/ai-brain/home/dataset/options`
- **鉴权：** 需要登录。
- **请求体：** `FunctionAIBrainParam`，**`groupId`（集团 id）必填**，否则 `集团id不能为空`。
- **成功 `data`：** `JSONArray` / 对象数组，为 `architecturePrivilegesService.treeUserDataset(boId, groupId)` 的树形结构（具体子节点字段以后端实现为准，一般为嵌套 `children` 与节点 id、名称等）。

---


---

## 二、AI 大脑常用指令（`CommandAiBrainPortalController`）

**Base path：** `/api/portal/v1/command/ai-brain`

指令类型与库表一致：`command_type = 4` 表示 AI 大脑（见 `DigitalCommandTypeEnum.AI_BRAIN`）。**用户自定义指令**写入服务端配置的「自定义分组」；列表接口依赖配置项 **`command.ai-brain.custom-command-group-id`**（未配置时列表接口会失败，见下文）。

### 2.1 指令分组列表

- **方法 / 路径：** `GET /api/portal/v1/command/ai-brain/group/list`
- **鉴权：** 需要登录。
- **成功 `data`：** `CommandGroup[]`

| 字段 | 说明 |
|------|------|
| `groupId` | 分组主键 |
| `name` | 分类名 |
| `summary` | 概要 |
| `commandType` | `4`：AI 大脑 |
| `rendererType` | 渲染类型 |
| `fontsColor` / `backgroundColor` / `iconUrl` | 样式与图标 |
| `propertyType` | `1` 常用指令 `2` 附属数字人 |
| `sort` | 排序 |
| `status` | `true` 正常 |
| `createBy` / `updateBy` / `createTime` / `updateTime` | 审计字段 |

---

### 2.2 指令列表

- **方法 / 路径：** `GET /api/portal/v1/command/ai-brain/list`
- **鉴权：** 需要登录。
- **Query：**

| 参数 | 类型 | 必填 | 说明 |
|------|------|------|------|
| `groupId` | `number` | 否 | 按分组筛选；无效或非 AI 大脑分组时返回失败 |
| `keyword` | `string` | 否 | 关键词（服务端 trim，用于匹配指令） |

- **成功 `data`：** `CommandVo[]`（继承 `Command` 并扩展分组展示字段）

`Command` 常用字段：

| 字段 | 说明 |
|------|------|
| `id` | 指令 id |
| `groupId` | 所属分组 |
| `name` | 指令名（最多 20 字） |
| `summary` | 指令内容（最多 500 字） |
| `iconUrl` | 图标 |
| `commandType` | 类型，AI 大脑为 `4` |
| `useNum` | 使用次数 |
| `status` | 是否有效 |
| `createBy` / `createName` / `updateBy` / `updateName` | 创建/更新人与 id |
| `createTime` / `updateTime` | 时间 |

`CommandVo` 扩展：

| 字段 | 说明 |
|------|------|
| `groupName` | 分类名称 |
| `businessId` / `objectId` | 业务关联 id |
| `rendererType` | 渲染类型（分组维度展示） |
| `fontsColor` / `backgroundColor` / `groupIconUrl` | 分组样式 |
| `groupPropertyType` / `groupSort` | 分组属性与排序 |

- **失败 `msg` 示例：** `未配置自定义指令分组`、`指令分组无效`（分组不存在、停用或类型不是 AI 大脑）。

---

### 2.3 新建用户自定义指令

- **方法 / 路径：** `POST /api/portal/v1/command/ai-brain/create`
- **鉴权：** 需要登录。
- **请求体：** `CommandAiBrainRequest`（创建校验分组）

| 字段 | 类型 | 必填 | 说明 |
|------|------|------|------|
| `name` | `string` | 是 | 非空，最长 20 |
| `summary` | `string` | 是 | 非空，最长 500 |
| `id` | — | **勿传** | 创建场景不需要 |

> `groupId` 不由前端指定，服务端固定写入「自定义指令」分组。

- **成功：** `data` 多为空对象（`SysResult.success()`）；`code === 0`。
- **失败：** 如未登录、分组配置缺失等，见 `msg`。

---

### 2.4 更新用户自定义指令

- **方法 / 路径：** `PUT /api/portal/v1/command/ai-brain`
- **鉴权：** 需要登录。
- **请求体：** `CommandAiBrainRequest`（更新校验分组）

| 字段 | 类型 | 必填 | 说明 |
|------|------|------|------|
| `id` | `number` | 是 | 指令主键 |
| `name` | `string` | 是 | 最长 20 |
| `summary` | `string` | 是 | 最长 500 |

- **业务约束：** 仅允许修改 **当前登录用户创建** 且属于 **自定义分组** 的指令；否则 `msg` 如：`无权限修改该指令`、`仅支持修改自定义分组下的指令`、`指令不存在`。
- **成功：** `code === 0`，`data` 多为空。

---

### 2.5 删除用户自定义指令

- **方法 / 路径：** `DELETE /api/portal/v1/command/ai-brain/{id}`
- **鉴权：** 需要登录。
- **路径参数：** `id` — 指令 id。
- **业务约束：** 与更新相同，仅本人创建的自定义分组指令可删。
- **成功：** `msg` 可能为 `删除成功！`（以实际返回为准），`code === 0`。

---

## 三、前端对接提示

1. **错误处理：** 统一判断 `code === 0`；非 0 时用 `msg` 提示用户。
2. **分页：** 技能列表请求使用 `pageNum`（从 1 开始）与 `pageSize`。
3. **指令列表：** 部署环境需已配置 `command.ai-brain.custom-command-group-id` 且库内存在对应 `command_group`，否则 `GET .../list` 会返回业务失败。
4. **OpenAPI：** 若环境开启 springdoc，可对照运行中的 Swagger 核对字段是否与版本一致。

文档生成依据：`FunctionAIBrainPortalController`、`CommandAiBrainPortalController` 及关联 `FunctionAIBrainParam`、`FunctionAIBrainServiceImpl`、`CommandServiceImpl`、`CommandAiBrainRequest` 等。
