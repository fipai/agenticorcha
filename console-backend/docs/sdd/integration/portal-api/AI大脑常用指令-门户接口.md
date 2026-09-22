# 门户 AI 大脑 — 前端对接接口文档

本文档面向 **前端联调**：给出每条接口的 **完整请求路径**、**请求参数及含义**、**HTTP 方法**、**成功时返回体说明**（在统一 `SysResult` 之下 **`data` 字段的含义**）。非 HTTP 协议内容（如对话 `msgInput`、开放平台 PDPI）单独成章，避免与 REST 接口混淆。

**通用约定**

- 路径均为 **相对服务根路径** 的 URI；浏览器或 App 中完整 URL 为 **`{网关或域名}{路径}`**（如 `https://chatbot.example.com/api/portal/v1/...`，具体域名以各环境为准）。
- 除 **四、附属数字人列表** 中说明的接口外，文中标注「需门户登录」的接口须在 **已登录门户** 的会话下调用（与现网一致的 Cookie / 凭证，通常由 axios `withCredentials` 等携带）。
- `POST` / `PUT` 请求体一般为 **`Content-Type: application/json`**。

---

## 一、统一响应 `SysResult`

所有接口外层均为 `SysResult`：

| 字段 | 类型 | 含义 |
|------|------|------|
| `code` | number | **`0` 表示成功**；非 `0` 表示失败 |
| `msg` | string | 失败时的原因说明；成功时多为空或提示文案 |
| `data` | any | 成功时的业务数据；可能为 `null`、`{}`、对象或数组 |

下文「**响应 `data`**」均指 **`SysResult.data`**，不再重复外层三字段。

---

## 二、接口索引（完整路径一览）

索引表中 **完整路径** 列为站内锚点链接，点击可跳转到下文对应接口说明。

| 模块 | 说明 | 方法 | 完整路径 |
|------|------|------|----------|
| 技能/首页 | 首页技能分类字典 | `GET` | [`/api/portal/v1/skill/ai-brain/homepage/category/all`](#idx-skill-homepage-category-all) |
| 技能/首页 | 按首页分类分页查技能（技能商店） | `POST` | [`/api/portal/v1/skill/ai-brain/page/homepage/category`](#idx-skill-page-homepage-category) |
| 技能/首页 | 我已开通的技能分页 | `POST` | [`/api/portal/v1/skill/ai-brain/page/my`](#idx-skill-page-my) |
| 技能/首页 | 按技能分类编码全量列表（不分页、无需登录；纯分类可缓存） | `POST` | [`/api/portal/v1/skill/ai-brain/list/by-function-category`](#idx-skill-list-by-function-category) |
| 技能/首页 | 全量推荐技能列表（不按分类、无需登录；按推荐时间倒序） | `POST` | [`/api/portal/v1/skill/ai-brain/list/recommended`](#idx-skill-list-recommended) |
| 技能/首页 | 技能详情 | `POST` | [`/api/portal/v1/skill/ai-brain/detail`](#idx-skill-detail) |
| 技能/首页 | 首页可 @ 的技能（按首页功能分组） | `POST` | [`/api/portal/v1/skill/ai-brain/home/options`](#idx-skill-home-options) |
| 技能/首页 | 首页数据集选项（权限树子节点） | `POST` | [`/api/portal/v1/skill/ai-brain/home/dataset/options`](#idx-skill-home-dataset-options) |
| 技能/首页 | 全量推荐技能简报列表 | `POST` | [`/api/portal/v1/skill/ai-brain/list/recommended`](#idx-skill-list-recommended) |
| 常用指令 | 指令分组列表 | `GET` | [`/api/portal/v1/command/ai-brain/group/list`](#idx-command-group-list) |
| 常用指令 | 指令列表 | `GET` | [`/api/portal/v1/command/ai-brain/list`](#idx-command-list) |
| 常用指令 | 新建用户自定义指令 | `POST` | [`/api/portal/v1/command/ai-brain/create`](#idx-command-create) |
| 常用指令 | 更新用户自定义指令 | `PUT` | [`/api/portal/v1/command/ai-brain`](#idx-command-update) |
| 常用指令 | 删除用户自定义指令 | `DELETE` | [`/api/portal/v1/command/ai-brain/{id}`](#idx-command-delete) |
| 数字人 | 附属数字人列表 v1 | `POST` | [`/api/portal/v1/digital/human/affiliate/list`](#idx-digital-affiliate-list) |
| 数字人 | 附属数字人列表 v2 | `POST` | [`/api/portal/v1/digital/human/affiliate/list/v2`](#idx-digital-affiliate-list-v2) |

---

## 三、公共请求体：`FunctionAIBrainParam`

下列 **`POST`** 技能类接口（**四.2 ～ 四.6** 及 **四.3.1**）的请求体 JSON 映射为该类型（Java 类 `FunctionAIBrainParam`，继承分页 `PageInfo`）。
下列 **`POST`** 技能类接口中，**四.2**、**四.5**、**四.6**（以及索引中的 **`/page/my`** 等同类入口）的请求体 JSON 映射为该类型（Java 类 `FunctionAIBrainParam`，继承分页 `PageInfo`）。**四.1**、**四.3** 不适用本章请求体。

**说明：`boId`（用户 id）**：除 **四.3.1** 外，需登录的接口由服务端根据登录用户写入，前端不必传；若传入也会被覆盖。**四.3.1** 与登录无关，不传、不写入 `boId`。
**说明：`boId`（用户 id）由服务端根据登录用户写入，前端不必传**；若传入也会被覆盖。

### 3.1 分页与基类字段（`PageInfo` / `BaseEntity`）

| 字段 | 类型 | 必填 | 含义 |
|------|------|------|------|
| `pageNum` | number | 否 | 页码，**从 1 开始**；不传时服务端默认按 **1** 处理 |
| `pageSize` | number | 否 | 每页条数；不传时服务端默认 **10** |
| `boId` | number | 否 | 用户 boId；**勿传**，服务端赋值 |

### 3.2 业务查询字段

| 字段 | 类型 | 必填 | 含义 |
|------|------|------|------|
| `functionId` | number | 见接口 | 技能/功能主键；**技能详情接口必填** |
| `isFarm` | boolean | 否 | 是否场级 |
| `enterpriseId` | number | 否 | 企业 id |
| `groupId` | number | 见接口 | 集团 id；**数据集树接口**必填 |
| `functionCategory` | string | 见接口 | 技能分类编码，对应 `function_category.category_code`；**四.3.1 全量列表接口必填** |
| `homepageTypeCategory` | string | 见接口 | 首页分类编码，与分类字典项的 `dictValue` 一致；**技能商店分页（四.2）等接口使用** |
| `groupId` | number | 见接口 | 集团 id；**数据集树接口必填** |
| `homepageTypeCategory` | string | 否 | 首页分类编码，与分类字典项的 `dictValue` 一致 |
| `name` | string | 否 | 按技能名称模糊查询（对应 `function_detail.name`） |
| `keywords` | string | 否 | 按名称或描述模糊（`name` / `description`） |
| `type` | number | 否 | `1` 功能 `2` 技能 `3` 首页功能分类 |
| `homepageFunctionId` | number | 否 | 爱思首页功能 id |
| `filterBoundSkill` | boolean | 否 | 为 `true` 时只取已绑定技能，须配合 **`humanId`**（见首页可 @ 接口） |
| `humanId` | number | 条件必填 | 数字人 id；当 `filterBoundSkill === true` 时 **必填** |

---

## 四、技能与首页选项（`FunctionAIBrainPortalController`）

控制器类路径前缀：**`/api/portal/v1/skill/ai-brain`**。

<a id="idx-skill-homepage-category-all"></a>

### 4.1 首页技能分类字典
### 4.1 首页技能分类字典（技能商店 Tab）

对应 `getAIBrainAllHomepageCategory`：拉取 **AI 大脑** 场景下，可作为技能商店 **首页分类 Tab** 的 **`homepage_function` 列表**（经 `HomepageFunctionService#selectHomepageCategoryListByType` 与功能主数据关联后映射为字典形态）。

| 项目 | 说明 |
|------|------|
| **完整路径** | `GET /api/portal/v1/skill/ai-brain/homepage/category/all` |
| **需登录** | 否（以现网网关策略为准；若网关统一鉴权则仍需登录） |
| **Query** | 无 |
| **请求体** | 无 |
| **需登录** | **否** |
| **Query / 请求体** | 无 |

**响应 `data`：** `SysDictData[]`（数组），每项字段含义如下：
**响应 `data`：** **`SysDictData[]`**（无数据时为 `[]`）。实现上 **仅填充以下三字段**（其余继承字段多为 `null` 或默认值，以前端序列化结果为准）：

| 字段 | 类型 | 含义 |
|------|------|------|
| `dictCode` | number | 字典编码 |
| `dictSort` | number | 排序值 |
| `dictLabel` | string | 展示用标签（名称） |
| `dictValue` | string | **字典键值**；分页列表请求里的 `homepageTypeCategory` 与此对应 |
| `dictType` | string | 字典类型 |
| `cssClass` | string | 样式扩展 |
| `listClass` | string | 表格字典样式 |
| `isDefault` | string | 是否默认项，`Y` / `N` |
| `status` | boolean | `true` 正常 / `false` 停用（以前端实际 JSON 为准） |
| `remark` | string | 备注 |
| `createBy` / `updateBy` | string | 创建者 / 更新者 |
| `createTime` / `updateTime` | string | 创建 / 更新时间（常见格式 `yyyy-MM-dd HH:mm:ss`，东八区） |
| `dictValue` | string | 首页分类编码，与 **`homepage_function.code` 一致**；分页接口 **`homepageTypeCategory`** 传此值 |
| `dictLabel` | string | 首页分类展示名，对应 **`homepage_function.name`** |
| `dictCode` | number | **首页功能主键** **`homepage_function.id`**（此处复用 `SysDictData.dictCode` 存 id，**不是**系统字典表里的 dict_type） |

**说明：** 数据来源为 **`FunctionCategoryEnum.AI_BRAIN`**（`code = "ai_brain"`）维度的首页分类配置；若后台未配置关联功能，可能得到空数组。

---

<a id="idx-skill-page-homepage-category"></a>

### 4.2 按首页分类分页查询技能（技能商店）

对应 `getFunctionPageInfoByCategory`：`POST /page/homepage/category`，按 **技能分类 `function_category.category_code = "ai_brain"`** 与可选 **首页分类编码**、名称/关键词条件分页查询 **`function_detail`**（与 `function_property` 左联），并经由 **`function_relation` + `homepage_function`** 约束首页分类（当传入 `homepageTypeCategory` 时）。

| 项目 | 说明 |
|------|------|
| **完整路径** | `POST /api/portal/v1/skill/ai-brain/page/homepage/category` |
| **需登录** | **是**；未登录时 `code ≠ 0`，`msg` 如：`用户未登录` |
| **需登录** | **是**；未登录时 `code ≠ 0`，`msg`：`用户未登录` |
| **Content-Type** | `application/json` |
| **请求体** | `FunctionAIBrainParam`（见 **第三章**）。常用：`pageNum`、`pageSize`、`homepageTypeCategory`、`name`、`keywords`、`type` 等按页面筛选需要传 |
| **请求体** | `FunctionAIBrainParam`（见 **第三章**）。**须传合法 JSON 对象**（可为 `{}`），避免 body 缺失导致框架/赋值异常 |

**本接口实际参与查询的字段（其余入参如 `type`、`homepageFunctionId`、`filterBoundSkill` 等在此方法中不参与 SQL）：**

| 字段 | 必填 | 含义 |
|------|------|------|
| `pageNum` / `pageSize` | 否 | 分页：页码 **从 1 开始**、每页条数；继承 `PageInfo`，服务端转换为 `LIMIT` 偏移与条数（默认与第三章一致） |
| `homepageTypeCategory` | 否 | 首页分类编码，**`trim` 后**参与条件；与 **4.1** 返回项的 **`dictValue`** 一致。**不传或空白**：不按首页 Tab 过滤，在 **`ai_brain` 技能分类** 下返回符合状态的 **全部** 功能（仍受 `name` / `keywords` 约束） |
| `name` | 否 | 非空时：`function_detail.name` **模糊** |
| `keywords` | 否 | 非空时：`function_detail.name` **或** `description` **模糊**（同一关键词，`OR`） |

**数据与排序：**

**响应 `data`：** JSON 对象，结构与字段含义：
- **`function_detail.state`** 仅 **`IN (1, 2)`**（与 `FunctionAIBrainServiceImpl` 中 `AI_BRAIN_DETAIL_STATE_LIST` 一致）。
- **`function_category`**：**`category_code = "ai_brain"`** 且 **`status = 1`**。
- 当 **`homepageTypeCategory` 有值**：额外要求存在 **`function_relation`**（`relation_type = 1`）关联到 **`homepage_function`**，且 `hf.state = 1`、`hf.is_show = 1`、`hf.classification_type = 2`，**`hf.code` 等于该编码**。
- 排序：`function_detail.order` **升序**，`function_detail.update_time` **降序**。

**响应 `data`：** `JSONObject` 形态，与前端约定为：

| 字段 | 类型 | 含义 |
|------|------|------|
| `total` | number | 符合条件的总条数 |
| `list` | array | 当前页技能列表，元素类型为 **`FunctionDetailVo`**（字段见 **附录 A**） |

---

### 4.3 我已开通的技能分页
| `total` | number | 符合条件的总条数；无数据或 `param == null`（仅 Service 层）时为 **0** |
| `list` | array | 当前页 **`FunctionDetailVo[]`**（字段见 **附录 A**）；无数据时为 **`[]`** |

<a id="idx-skill-page-my"></a>

| 项目 | 说明 |
|------|------|
| **完整路径** | `POST /api/portal/v1/skill/ai-brain/page/my` |
| **需登录** | **是** |
| **Content-Type** | `application/json` |
| **请求体** | `FunctionAIBrainParam`（见 **第三章**） |

**响应 `data`：** 与 **4.2** 相同：`{ total, list }`，`list` 为 **`FunctionDetailVo[]`**（见 **附录 A**）。
**说明：** Controller 在登录通过后将 **`boId`** 写入 `param`，当前实现 **本查询 SQL 未使用 `boId`**，列表为 **配置维度全量**，与「我已开通」等按权限过滤的接口不同。

---

<a id="idx-skill-list-by-function-category"></a>

### 4.3.1 按技能分类编码全量列表（不分页、无需登录）

| 项目 | 说明 |
|------|------|
| **完整路径** | `POST /api/portal/v1/skill/ai-brain/list/by-function-category` |
| **需登录** | **否**（不做用户权限过滤；以现网网关策略为准） |
| **Content-Type** | `application/json` |
| **请求体** | `FunctionAIBrainParam`（见 **第三章**）。**`functionCategory`（`function_category.category_code`）必填**；可选 `name`、`keywords`（模糊语义与 **4.2** 一致）。**无需 `groupId`**。与 **4.2** 不同：本接口不按 `homepageTypeCategory` 过滤。 |

**失败示例：** `functionCategory` 为空或纯空白 → `msg`：`功能分类编码不能为空`；请求体缺失 → `msg`：`请求体不能为空`。

**响应 `data`：** **`FunctionDetailVo[]`**（与 **4.2** 列表元素类型一致，字段见 **附录 A**）。

**缓存说明：** 仅当 **未传** `name`、**未传** `keywords`（或二者均为空白）时，按 **`functionCategory`** 维度做 **Redis 短 TTL（约 5 分钟）** 缓存；**只要传了名称或关键词（搜索）即不走缓存**，每次直查库。管理端 **技能分类**、**首页分类** 或 **功能/技能（function_detail）** 等影响列表的写操作成功后，由 **`CacheManageService#deletePortalAIBrainSkillBriefByFunctionCategoryCache`** **主动删除** 本接口及 **4.3.2 推荐全量列表** 相关缓存，不依赖仅等 TTL 过期。

---

<a id="idx-skill-list-recommended"></a>

### 4.3.2 全量推荐技能列表（不按分类、无需登录）
### 4.3 全量推荐技能简报列表

| 项目 | 说明 |
|------|------|
| **完整路径** | `POST /api/portal/v1/skill/ai-brain/list/recommended` |
| **需登录** | **否**（不做用户权限过滤；以现网网关策略为准） |
| **Content-Type** | `application/json`（可无请求体，或传 `{}`） |
| **请求体** | 无必填字段；与 **4.3.1** 不同，**不要传 `functionCategory`**。 |
| **需登录** | **否**；不读取登录态，**无用户维度过滤** |
| **Content-Type** | 无请求体时可不传；若客户端统一带 `application/json`，传空体即可 |
| **请求体** | **无**（Controller 无 `@RequestBody`）；**不使用** **第三章** `FunctionAIBrainParam` |

**查询语义：** 所有满足 `function_property.is_recommended = 1` 且 `function_detail.state = 1`（已发布）的技能；**不按** `function_category` 过滤；排序为 **`recommend_update_time` 降序**，其次 `order`、`update_time`。
**数据范围（与实现一致）：**

**响应 `data`：** **`FunctionDetailVo[]`**（字段见 **附录 A**）。
- `function_detail` 与 `function_property` **内连接**，且 **`function_property.is_recommended = 1`**（推荐）。
- **`function_detail.state = 1`**（与 `selectRecommendedSkillBriefsList` 入参及门户其它「已发布」技能列表约定一致）。
- 排序：**`function_property.recommend_update_time` 倒序**，其次 `function_detail.order`、`function_detail.update_time` 倒序。
- 单次查询 **最多 10000 条**（服务端常量上限）；实际条数以库内符合条件的数据为准。

**缓存说明：** 全量结果单 key 短 TTL（约 5 分钟），与 **4.3.1** 同一失效入口 **`CacheManageService#deletePortalAIBrainSkillBriefByFunctionCategoryCache`**。
**缓存：** 全量结果写入 Redis **短 TTL（300 秒）**；与「按技能分类、无名称/关键词」的简报列表缓存策略同类，推荐位或技能数据变更后前端可能短暂读到旧列表。

**条数上限：** 单次最多返回约 **10000** 条（与实现常量一致）；超出部分请后续若需再扩展分页接口。
**响应 `data`：** **`FunctionDetailVo[]`**（无数据时为 `[]`）；元素字段见 **附录 A**。本查询在 SQL 层将结果行的 **`type` 固定为 `1`**（与 `FunctionDetailVo.type` 约定：`1` 功能、`2` 技能一致时，此处恒为 **`1`**）。

---

<a id="idx-skill-detail"></a>

### 4.4 技能详情

| 项目 | 说明 |
|------|------|
| **完整路径** | `POST /api/portal/v1/skill/ai-brain/detail` |
| **需登录** | **是** |
| **Content-Type** | `application/json` |
| **请求体** | `FunctionAIBrainParam`，其中 **`functionId` 必填** |

**失败示例：** 未传 `functionId` 时 `msg`：`功能id不能为空`。

**响应 `data`：** 单个对象 **`FunctionDetailVo`**（字段见 **附录 A**）。

---

<a id="idx-skill-home-options"></a>

### 4.5 首页可 @ 的技能（按首页功能分组）
### 4.5 首页可 @ 的技能（AI大脑）

| 项目 | 说明 |
|------|------|
| **完整路径** | `POST /api/portal/v1/skill/ai-brain/home/options` |
| **需登录** | **是** |
| **Content-Type** | `application/json` |
| **请求体** | `FunctionAIBrainParam`（见 **第三章**） |

**业务校验：** 当 `filterBoundSkill === true` 时，**`humanId` 必填**，否则 `msg`：`数字人id不能为空`。

**响应 `data`：** `HomeFunctionOptionGroupVo[]`（数组），每项字段：

| 字段 | 类型 | 含义 |
|------|------|------|
| `homepageFunctionNameStr` | string | 分组标题（首页功能分类名称）；可能为空串 |
| `homepageFunctionId` | number | 首页功能分类 id |
| `homepageFunctionCode` | string | 首页功能分类编码 |
| `list` | array | 该组下的技能列表，元素为 **`FunctionDetailVo`**（见 **附录 A**） |

---

<a id="idx-skill-home-dataset-options"></a>

### 4.6 首页数据集选项（权限树子节点列表）
### 4.6 首页数据集选项（AI大脑）

| 项目 | 说明 |
|------|------|
| **完整路径** | `POST /api/portal/v1/skill/ai-brain/home/dataset/options` |
| **需登录** | **是** |
| **Content-Type** | `application/json` |
| **请求体** | `FunctionAIBrainParam`，其中 **`groupId`（集团 id）必填** |

**失败示例：** `groupId` 为空时 `msg`：`集团id不能为空`。

**响应 `data`：** **对象数组** `object[]`（实现上为 `List<JSONObject>`）。数据来自开放平台权限树解析后的子节点，**每个元素的键由上游权限服务定义**，后端尽量原样透出。联调时可关注常见键：

| 常见键 | 含义 |
|--------|------|
| `id` | 节点 id |
| `children` | 子节点数组（若上游返回树结构则可能存在） |
| `node_type` / `nodeType` | 节点类型（后端解析可能兼容两种命名） |
| `name` | 节点展示名 |

若配置缺失或上游调用失败，可能得到 **空数组**；以前端抓包为准。

---

## 五、发对话时的 `msgInput`（非 HTTP 接口说明）

走 **猪小慧 2.0** 等通道时，后端用字符串 **`msgInput`**（内容为 **JSON**）承载扩展参数。仅当 JSON 中存在 **`sourceKey`** 且值为 **`"ai_brain"`** 时按 AI 大脑逻辑解析；否则不生效、不报错。

### 5.1 `msgInput` 内 JSON 字段（前端拼装）

| 字段 | 类型 | 含义 |
|------|------|------|
| `sourceKey` | string | 必须为 **`"ai_brain"`** |
| `datasetToken` | string | 数据集侧令牌；获取方式见 **5.3** |
| `atSkillId` | string | 单个 @ 技能 id |
| `skillIds` | string | 多个技能 id，**英文逗号**分隔 |
| `atMetadataIds` | string | @ 数据集 id，**英文逗号**分隔 |
| `metadataIds` | string | 数据集 id，**英文逗号**分隔 |
| `expert_channel` | string | 与现网约定一致即可（示例 `"0"`） |
| `knowledge_base_ids` | string[] | 知识库场景 |
| `knowledge_ids` | string[] | 知识库场景 |

**组合规则：**

- **技能：** 有 `atSkillId` 时优先按 **单技能 @**；否则用 `skillIds`。
- **数据集：** `atMetadataIds` 非空则优先；否则用 `metadataIds`。
- 技能与数据集 **独立判断**，可同时携带。

### 5.2 拼装示例

**@ 单技能 + 数据集：**

```json
{
  "sourceKey": "ai_brain",
  "datasetToken": "<PDPI 返回的 token>",
  "atSkillId": "123456",
  "atMetadataIds": "meta-1,meta-2",
  "expert_channel": "0"
}
```

**多技能：**

```json
{
  "sourceKey": "ai_brain",
  "datasetToken": "<token>",
  "skillIds": "10,20,30",
  "metadataIds": "a,b"
}
```

**知识库：**

```json
{
  "knowledge_base_ids": ["uuid-..."],
  "knowledge_ids": []
}
```

### 5.3 获取 `datasetToken`（开放平台 PDPI）

在 **已登录门户** 上下文请求开放平台网关 **PDPI** 接口，将返回的 token 写入 `msgInput.datasetToken`。

| 项目 | 说明 |
|------|------|
| **路径** | `GET /api/nxin.architecture.pdpi/1.0`（完整域名以环境为准，如测试环境 `https://open.t.nxin.com/...`） |
| **Query** | `e`、`m`、`ce`、`g`、`open_req_src` 等，与开放平台配置一致 |
| **鉴权** | 携带 **门户登录 Cookie**（或与该环境一致的登录态） |
| **成功判断** | 开放平台响应 **`code === 200`**（注意：不是本系统 `SysResult` 的 `0`） |
| **取值** | 响应体中的 **`data.token`** 字符串；`data` 中可能还有 `token_type`、`expires_in` 等 |

### 5.4 后端解析行为摘要（联调参考）

| `msgInput` | 条件 | 行为摘要 |
|------------|------|----------|
| `atSkillId` | 有值 | 按单技能 id + `datasetToken` 解析元数据 |
| `skillIds` | 无 `atSkillId` 时有值 | 按逗号拆分 id 列表批量解析 |
| 皆无/空 | — | 打日志告警，保持默认 |
| `atMetadataIds` | 非空白 | 逗号拆分后按数据集接口拉元数据（@ 语义） |
| `metadataIds` | 无 `atMetadataIds` 时非空白 | 同上，非 @ 列表语义 |
| 皆无/空 | — | 打日志告警，保持默认 |

实现涉及 `Zxh2Channel` 等，此处不展开。

---

## 六、AI 大脑常用指令（`CommandAiBrainPortalController`）

- 指令业务类型 **`commandType = 4`** 表示 AI 大脑（枚举 `DigitalCommandTypeEnum.AI_BRAIN`）。
- 用户自定义指令依赖配置 **`command.ai-brain.custom-command-group-id`**；未配置时部分接口会失败（`msg` 如：`未配置自定义指令分组`）。
- 用户自定义指令写入服务端配置的 **「自定义指令」分组**；该分组在库表 `command_group` 中须 **`command_type = 4`** 且 **`status = 1`（有效）**，其主键由配置项 **`command.ai-brain.custom-command-group-id`**（`Long`，多在 Apollo `application` 等命名空间）注入。**未配置或配置为无效分组时**：列表接口返回 `未配置自定义指令分组`；增删改返回带维护说明的长文案（见各小节）。
- 分组列表接口 **仅查询 `command_group.status = 1`** 的记录，故返回项的 `status` 一般为 **`true`**（与库 `1` 对应；`false` 表示逻辑删除 `0`，列表中不会出现）。

控制器类路径前缀：**`/api/portal/v1/command/ai-brain`**。

<a id="idx-command-group-list"></a>

### 6.1 指令分组列表

| 项目 | 说明 |
|------|------|
| **完整路径** | `GET /api/portal/v1/command/ai-brain/group/list` |
| **需登录** | **是**；未登录 `msg`：`用户未登录` |
| **Query** | 无 |
| **请求体** | 无 |

**响应 `data`：** `CommandGroup[]`，每项字段：
**响应 `data`：** `CommandGroup[]`（无数据时为 `[]`），按 **`sort`、`update_time` 降序、`group_id` 降序** 排序。每项字段：

| 字段 | 类型 | 含义 |
|------|------|------|
| `groupId` | number | 分组主键 |
| `name` | string | 分类名称 |
| `summary` | string | 概要（建议 100 字内） |
| `summary` | string | 分组概要（库表注释建议 **100 字以内**，与单条指令 `summary` 最长 500 字不同） |
| `commandType` | number | `1` 常用指令 `2` ai首页 `3` 报表 **`4` AI 大脑** |
| `rendererType` | number | 渲染类型 |
| `rendererType` | number | 渲染类型（前端按产品约定展示即可） |
| `fontsColor` / `backgroundColor` | string | 文字色 / 背景色 |
| `iconUrl` | string | 图标地址 |
| `iconUrl` | string | 分组图标地址 |
| `propertyType` | number | `1` 常用指令 `2` 附属数字人 |
| `sort` | number | 排序 |
| `status` | boolean | 是否有效（以前端实际 JSON 为准） |
| `createBy` / `updateBy` | number | 创建人 / 更新人 id |
| `createTime` / `updateTime` | string | 创建 / 更新时间 |
| `sort` | number | 排序权重，升序优先 |
| `status` | boolean | `true`：有效（`1`）；`false`：已删除（`0`）；本接口结果集中通常为 `true` |
| `createBy` / `updateBy` | number | 创建人 / 更新人 boId |
| `createTime` / `updateTime` | string | 创建 / 更新时间（具体为时间戳字符串或 ISO 格式取决于全局 JSON 序列化配置） |

---

<a id="idx-command-list"></a>

### 6.2 指令列表

| 项目 | 说明 |
|------|------|
| **完整路径** | `GET /api/portal/v1/command/ai-brain/list` |
| **需登录** | **是** |
| **Query 参数** | 见下表 |
| **请求体** | 无 |

**Query 参数：**

| 参数名 | 类型 | 必填 | 含义 |
|--------|------|------|------|
| `groupId` | number | 否 | 分组 id；无效或非 AI 大脑分组时接口会失败 |
| `keyword` | string | 否 | 关键词；服务端会做 `trim` |
| `groupId` | number | 否 | **不传或 `≤0` 视为未传**：返回 **所有 AI 大脑类型分组** 下的有效指令，其中 **自定义分组** 仅包含 **当前登录用户** 创建的指令；其它分组为全量有效指令。**传入合法 `groupId`**：仅返回该分组下指令；若该分组即配置的「自定义」分组，则同样 **仅本人** 创建的指令。**传入的分组须存在、`status` 有效且 `command_type = 4`**，否则失败 |
| `keyword` | string | 否 | 关键词；服务端 **`trim`** 后参与查询；非空时对指令 **`name`、`summary` 做模糊匹配**（`OR` 关系） |

**响应 `data`：** `CommandVo[]`，元素 = **`Command`** + 扩展字段。
**依赖：** 须已正确配置 **`command.ai-brain.custom-command-group-id`**，否则无法解析「自定义」分组边界，`msg`：**`未配置自定义指令分组`**。

**`Command` 基类字段：**
**响应 `data`：** `CommandVo[]`（无数据时为 `[]`），仅 **`command.status = 1`** 且关联分组 **`command_group.status = 1`、`command_type = 4`** 的指令。排序：**分组 `sort` 升序**，组内 **`update_time` 降序、`id` 降序**。

**`Command` 基类字段（列表 SQL 均会映射）：**

| 字段 | 类型 | 含义 |
|------|------|------|
| `id` | number | 指令 id |
| `groupId` | number | 所属分组 id |
| `name` | string | 指令名称，最多 **20** 字 |
| `summary` | string | 指令内容，最多 **500** 字 |
| `iconUrl` | string | 图标地址 |
| `iconUrl` | string | 图标地址；创建接口未传时可能为 `null` |
| `commandType` | number | **`4`**：AI 大脑 |
| `useNum` | number | 使用次数 |
| `status` | boolean | 是否有效 |
| `createBy` / `createName` | number / string | 创建人 id / 名称 |
| `updateBy` / `updateName` | number / string | 更新人 id / 名称 |
| `useNum` | number | 使用次数（`Long`，序列化为 number） |
| `status` | boolean | **`true`**：有效；列表中均为有效态 |
| `createBy` / `createName` | number / string | 创建人 boId / 名称 |
| `updateBy` / `updateName` | number / string | 更新人 boId / 名称 |
| `createTime` / `updateTime` | string | 创建 / 更新时间 |

**`CommandVo` 扩展字段：**

| 字段 | 类型 | 含义 |
|------|------|------|
| `groupName` | string | 所属分组名称 |
| `businessId` | string | 业务表主键 |
| `objectId` | string | 业务对象 id |
| `rendererType` | number | 渲染类型（分组维度） |
| `fontsColor` / `backgroundColor` | string | 分组样式 |
| `groupIconUrl` | string | 分组图标 |
| `groupPropertyType` | number | `1` 常用指令 `2` 附属数字人 |
| `groupPropertyType` | number | 分组维度：`1` 常用指令 `2` 附属数字人 |
| `groupSort` | number | 分组排序 |

**失败 `msg` 示例：** `未配置自定义指令分组`、`指令分组无效`（分组不存在、停用或类型不是 AI 大脑）。
**本列表 SQL 未关联查询的字段（响应中一般为 `null`，可忽略）：** `businessId`、`objectId`、`rendererType`（Vo 层该字段）、`fontsColor`、`backgroundColor`。若与其它业务线的 `CommandVo` 文档混用，以本接口为准。

**失败 `msg` 示例：**

| 场景 | `msg`（摘要） |
|------|----------------|
| 未配置自定义分组 id | `未配置自定义指令分组` |
| `groupId` 对应分组不存在、已停用或非 AI 大脑 | `指令分组无效` |

---

<a id="idx-command-create"></a>

### 6.3 新建用户自定义指令

| 项目 | 说明 |
|------|------|
| **完整路径** | `POST /api/portal/v1/command/ai-brain/create` |
| **需登录** | **是** |
| **Content-Type** | `application/json` |
| **请求体** | `CommandAiBrainRequest`（见下表） |

**请求体字段：**

| 字段 | 类型 | 必填 | 含义 |
|------|------|------|------|
| `name` | string | **是** | 指令名，最长 **20** 字 |
| `summary` | string | **是** | 指令内容，最长 **500** 字 |
| `name` | string | **是** | 指令名；首尾空格服务端会 **`trim`**；最长 **20** 字 |
| `summary` | string | **是** | 指令内容；首尾空格服务端会 **`trim`**；最长 **500** 字 |
| `id` | number | **勿传** | 创建场景不需要；传了也不作为创建主键使用 |

`groupId` 由服务端固定写入「自定义指令」分组。
`groupId`、`commandType`、`useNum`（初始 **0**）、`status`（**有效**）、`iconUrl`、创建/更新人及时间等均由服务端赋值。

**响应：** `code === 0` 表示成功；**`data` 多为空对象 `{}`**。
**响应：** `code === 0` 表示成功；**`data` 一般为 `null`**（无新建实体回传）；`msg` 多为 **`OK`**（与全局成功文案一致）。

**校验失败示例（HTTP 400 等，以网关为准）：** `指令名不能为空`、`指令内容不能为空`、`指令名称最多20字`、`指令内容最多500字`。
**参数校验失败：** 请求体不满足 `@Validated` 时多为 **HTTP 400**，`msg` 如：`指令名不能为空`、`指令内容不能为空`、`指令名称最多20字`、`指令内容最多500字`。

**业务失败（HTTP 200 + `code ≠ 0`）：** 自定义分组未配置或库中无效时，`msg` 形如：`未找到自定义指令分组或类型不匹配（请维护 command_group：groupId「…」且 command_type=4）`。

---

<a id="idx-command-update"></a>

### 6.4 更新用户自定义指令

| 项目 | 说明 |
|------|------|
| **完整路径** | `PUT /api/portal/v1/command/ai-brain` |
| **需登录** | **是** |
| **Content-Type** | `application/json` |
| **请求体** | `CommandAiBrainRequest` |

**请求体字段：**

| 字段 | 类型 | 必填 | 含义 |
|------|------|------|------|
| `id` | number | **是** | 要更新的指令主键 |
| `name` | string | **是** | 指令名，≤20 字 |
| `summary` | string | **是** | 指令内容，≤500 字 |
| `name` | string | **是** | 指令名；**`trim`**；≤20 字 |
| `summary` | string | **是** | 指令内容；**`trim`**；≤500 字 |

**业务约束：** 仅 **当前登录用户创建** 且属于 **自定义分组** 的指令可改；否则 `msg` 如：`无权限修改该指令`、`仅支持修改自定义分组下的指令`、`指令不存在`。
**业务约束：** 仅 **当前登录用户创建**（`createBy` 与登录 boId 一致）且 **`groupId` 等于配置的自定义分组** 的指令可改；否则 `msg` 如：`无权限修改该指令`、`仅支持修改自定义分组下的指令`、`指令不存在`（已删或不存在）。

**响应：** `code === 0`；**`data` 多为空**。
**响应：** `code === 0`；**`data` 一般为 `null`**；`msg` 多为 **`OK`**。

**业务失败：** 自定义分组无效时文案同 **6.3** 中带 `groupId「…」` 的维护说明。

---

<a id="idx-command-delete"></a>

### 6.5 删除用户自定义指令

| 项目 | 说明 |
|------|------|
| **完整路径** | `DELETE /api/portal/v1/command/ai-brain/{id}` |
| **需登录** | **是** |
| **路径参数** | 见下表 |
| **请求体** | 通常无 |

**路径参数：**

| 参数 | 类型 | 含义 |
|------|------|------|
| `id` | number | 指令主键 |
| `id` | number | 指令主键；**必填**；缺失时 `msg`：`指令id不能为空` |

权限约束同 **6.4**。
权限约束同 **6.4**（本人 + 自定义分组）。

**响应：** `code === 0`；`msg` 可能为 `删除成功！`（以实际为准）。
**响应：** `code === 0`；**`data` 一般为 `null`**；`msg`：**`删除成功！`**。

**业务失败：** `无权限删除该指令`、`仅支持删除自定义分组下的指令`、`指令不存在`；自定义分组无效时同 **6.3** 长文案。

---

## 七、附属数字人列表（门户数字人）

与主数字人 `code` 关联的 **附属数字人** 分页；实现：`DigitalHumanPortalController` → `DigitalHumanServiceImpl#getPortalDigitalHumanAffiliateList`。

<a id="idx-digital-affiliate-list"></a>

### 7.1 附属数字人列表 v1

| 项目 | 说明 |
|------|------|
| **完整路径** | `POST /api/portal/v1/digital/human/affiliate/list` |
| **需登录** | 当前实现中 Controller **登录校验已注释**，不强制门户登录；若后续开启，需按门户会话调用 |
| **Content-Type** | `application/json` |
| **请求体** | JSON 映射 **`DigitalHuman`**（含分页字段），见下表 |

**请求体字段：**

| 字段 | 类型 | 必填 | 含义 |
|------|------|------|------|
| `code` | string | **是** | 主数字人识别码（`digital_human.code`）。空则失败：`参数为空 code 不能为空` |
| `pageNum` | number | 否 | 页码，**从 1 开始** |
| `pageSize` | number | 否 | 每页条数，默认 10 |
| `businessType` | string | 否 | 按附属数字人业务分类（`h.business_type`）**精确**筛选 |

**说明：** 进入查询前服务端会将 **`listShow` 置为 `null`**，请求里传入的 `listShow` **不参与过滤**。

**失败 `msg` 示例：**

| 条件 | `msg` |
|------|--------|
| `code` 为空 | `参数为空 code 不能为空` |
| 库中不存在该 `code` 的主数字人 | `数字人不存在！` |

**响应 `data`：** JSON 对象：

| 字段 | 类型 | 含义 |
|------|------|------|
| `countTotal` | number | 符合条件的附属数字人 **总条数**（分页用） |
| `list` | array | 当前页 **`DigitalHuman[]`**；每条可能含流式应答地址等组装字段（见 **7.3**） |

列表查询条件摘要：`digital_human_affiliate` 与 `digital_human` 关联，`ha.human_code = 请求.code`；附属行 `h.status = 1`；**`h.jid` 非空**；按 `ha.sort`、`ha.id` 排序。

<a id="idx-digital-affiliate-list-by-arch-perm"></a>

### 7.1.1 附属数字人列表（按架构权限，AI 大脑）

| 项目 | 说明 |
|------|------|
| **完整路径** | `POST /api/portal/v1/digital/human/affiliate/list/by-architecture-permission` |
| **需登录** | **是**（`getLoginUserBoId()`） |
| **Content-Type** | `application/json` |
| **请求体** | JSON 映射 **`FunctionAIBrainParam`**（见下表） |

**请求体字段：**

| 字段 | 类型 | 必填 | 含义 |
|------|------|------|------|
| `code` | string | **是** | 主数字人识别码（等同 **7.1** 的 `code`；请求 JSON 字段名与 `FunctionAIBrainParam` 一致） |
| `groupId` | number | **是** | 集团 id；权限树使用 Apollo `skillConfig.humanCategoryRels` 根节点（数字人挂载树） |
| `businessType` | string | 否 | 透传附属列表 `business_type` 精确筛选（与 **7.1** 一致） |
| `listShow` | boolean | 否 | 非空时透传 `digital_human.list_show` 筛选；不传则不在 SQL 中加该条件 |

**说明：** 仅返回附属数字人中，在 `human_external_binding`（`binding_type=2` UniSphere，**每数字人仅一条绑定**）上 **`external_id` 与当前用户在数字人挂载架构树下的 privilege 节点 `id` 一致**的条目；**不分页**。`data` 中每一项为 **`HumanUniSphereExternalRow.AffHuman`**：在 **`DigitalHuman` 字段**基础上多该条绑定的 **`externalId`**。

**响应 `data`：** **数组** `AffHuman[]`；长度为 **权限过滤后的条数**（等价于旧版 `list.length`，不再返回 `countTotal` 包装对象）。

---

<a id="idx-digital-affiliate-list-v2"></a>

### 7.2 附属数字人列表 v2（可选）

| 项目 | 说明 |
|------|------|
| **完整路径** | `POST /api/portal/v1/digital/human/affiliate/list/v2` |
| **与 v1 差异** | 当 **`pageNum === 0` 且 `businessType` 为空** 时，会 **先把主数字人本人** 加入 `list`，再合并附属列表 |
| **其余** | 入参、校验、`data` 形态与 **7.1** 相同 |

---

### 7.3 `list` 单项：`DigitalHuman`（常见字段）

查询列来自 `Relevancy_Simple_Base_Column_List`（部分列可能为 `null`）；**嵌套集合** 由 MyBatis 二次查询填充。

**主对象常见字段：**

| 字段 | 类型 | 含义 |
|------|------|------|
| `id` / `code` | number / string | 附属数字人主键、识别码 |
| `enterpriseId` | number | 企业 id |
| `name` | string | 名称 |
| `type` / `roleType` | number | 数字人类型、角色类型 |
| `botId` / `modelName` / `scenario` / `temperature` | 多种 | 通道与模型相关 |
| `flowReply` | number | 流式应答等配置 |
| `summary` / `greetings` / `definition` | string | 简介、欢迎语、定义 |
| `portraitUrl` | string | 头像 |
| `imageType` / `imageUrl` / `pictureUrl` | 多种 | 形象相关 |
| `webVirtualImgUrl` / `appVirtualImgUrl` / `pushImgUrl` | string | 虚拟形象等 |
| `businessType` | string | 业务分类 |
| `accountId` / `jid` | number / string | 账号、JID（本查询要求 jid 非空） |
| `logicData` | string | 逻辑数据 |
| `listShow` / `backgroundUrl` / `searchRule` | 多种 | 列表展示、背景、检索规则 |
| `voice` / `voiceCode` | 多种 | 音色 |

**嵌套 `commandGroupList`：** 类型 `DigitalHumanCommandGroup[]`，元素含 `id`（数字人 id）、`groupId`、`name`、`commandType`、`rendererType`、`fontsColor`、`backgroundColor`、`iconUrl`、`propertyType`（`1` 常用指令 `2` 附属数字人）、`sort`、`createBy`、`createTime` 等。

**嵌套 `functionList`：** 类型 `FunctionSimpleDetailVo[]`，元素字段：

| 字段 | 含义 |
|------|------|
| `humanId` / `functionHumanId` | 数字人 id |
| `id` | 功能 id |
| `functionCode` / `functionName` / `functionIcon` | 功能编码、名称、图标 |
| `functionType` / `functionTypeName` | 功能分类 |
| `functionDescription` | 描述 |
| `isFarmFunction` | 是否场级功能 |

未出现在上述 SQL 中的其它 `DigitalHuman` 属性可能为默认值或 `null`，以前端实际抓包为准。

---

## 附录 A：`FunctionDetailVo`（技能列表/详情）

列表与详情中字段是否齐全以后端查询为准。结构 = **`FunctionDetail` 表字段** + **扩展字段**。

### A.1 基类 `FunctionDetail`（表 `function_detail`）

| 字段 | 类型 | 含义 |
|------|------|------|
| `id` | number | 主键 |
| `code` | string | 编码 |
| `name` | string | 名称 |
| `channelId` | number | 通道 id |
| `prompt` | string | 提示语 |
| `roleDefinition` | string | 角色定义 |
| `instruction` | string | Skill 操作说明（Markdown） |
| `description` | string | 描述 |
| `categorySimpleDescription` | string | 分类简述 |
| `color` | string | 颜色 |
| `handleName` | string | 处理名称 |
| `humanId` | number | 数字人 id |
| `icon` | string | 图标 |
| `isFarmFunction` | boolean | 是否场级功能 |
| `dataUrl` | string | 取数接口 url |
| `state` | number | `-1` 删除 `0` 发布 |
| `order` | number | 排序 |
| `createBoId` / `updateBoId` | number | 创建/更新者 boId |
| `createTime` / `updateTime` | string | 创建/更新时间 |

### A.2 `FunctionDetailVo` 扩展字段

| 字段 | 类型 | 含义 |
|------|------|------|
| `selected` | boolean | 是否已选中等业务态 |
| `categoryList` | string[] | 分类编码/名称类列表（展示用） |
| `categoryNameStr` | string | 分类名称聚合串 |
| `homepageFunctionNameStr` | string | 首页功能分类名称 |
| `homepageFunctionId` | number | 首页功能分类 id |
| `homepageFunctionCode` | string | 首页功能分类编码 |
| `homepageFunctionOrder` | number | 首页功能分类排序 |
| `homepageFunctionUpdateTime` | string | 首页功能分类更新时间 |
| `humanName` | string | 数字人名称 |
| `functionPropertyParam` | object | 功能属性，见 **附录 B** |
| `type` | number | `1` 功能 `2` 技能 |
| `businessTypeCode` / `businessTypeName` | string | 业务分类编码/名称 |
| `dataPermissionName` / `dataPermissionDescription` | string | 数据权限文案 |
| `boundDigitalHumanNameStr` | string | 已绑定数字人名称串 |
| `availableDigitalHumanList` | array | 可开通数字人列表；元素含 `id`、`code`、`name`、`type`、`roleType` 等 |
| `relationType` | number | 关联类型，`1`：爱思首页功能 |
| `homepageFunctionRelationIdList` | number[] | 关联的爱思首页功能 id 列表 |
| `freeUse` | boolean | 是否免费使用 |
| `uniSphereExternalId` | string | UniSphere 外部 id；未绑定为 null |
| `uniSphereBindingId` | number | 本地绑定表主键；未绑定为 null |

### 附录 B：`FunctionPropertyParam`（嵌套在 `functionPropertyParam`）

继承 `FunctionProperty`：

| 字段 | 类型 | 含义 |
|------|------|------|
| `id` | number | 属性行主键 |
| `functionId` | number | 功能 id |
| `freeUse` | boolean | 是否免费 |
| `frequentQuestions` | string | 常用问题（存储串） |
| `introduce` | string | 介绍 |
| `businessTypeCode` | string | 业务分类 code |
| `showcaseBadgeText` | string | 技能卡角标文案，空串表示不展示（最长 16 字） |
| `isRecommended` | boolean | 是否进入推荐技能区 |
| `recommendUpdateTime` | string | 推荐位刷新时间（`yyyy-MM-dd HH:mm:ss` 等） |
| `virtualNum` | number | 虚拟展示订阅数（后台维护） |
| `virtualNum` | number | 虚拟使用量 |
| `greeting` | string | 欢迎语 |
| `skillExecuteType` | number | `1` 顺序执行 `2` 并行执行 |
| `ex` | string | 扩展 JSON 串 |
| `updateBy` / `updateTime` | — | 更新人/时间 |

扩展：

| 字段 | 类型 | 含义 |
|------|------|------|
| `associateHumaIdList` | number[] | 绑定数字人 id 列表（`0` 表示全部语义由业务解释） |
| `frequentQuestionList` | string[] | 常用问题列表（解析后的列表形态） |

---

## 附录 C：后端类对照（排障）

| 能力 | Controller |
|------|------------|
| 技能分类、分页、详情、首页 @、数据集 | `FunctionAIBrainPortalController` |
| 技能分类、分页、详情、首页 @、数据集、推荐简报 | `FunctionAIBrainPortalController` |
| 常用指令分组与 CRUD | `CommandAiBrainPortalController` |
| 附属数字人列表（v1 / v2） | `DigitalHumanPortalController` |

