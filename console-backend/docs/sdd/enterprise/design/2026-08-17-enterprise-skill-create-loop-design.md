# 企业级技能创建闭环设计

| 项 | 内容 |
| -- | ---- |
| **日期** | 2026-08-17 |
| **状态** | 已拍板 |
| **实施计划** | [2026-08-17-enterprise-skill-create-loop-plan.md](./2026-08-17-enterprise-skill-create-loop-plan.md) |
| **范围** | 企业端（爱思）技能创建 / 归属 / 绑数字人 / 运行时下发 / 工具代理参数 |
| **仓库** | `agenticorcha-console-service` + `nxin-manage-back-ui`（`src/views/aisi`） |
| **前置** | A-03 表级 `enterprise_id` + `group_org_id`；C-06 数字人技能 Tab 绑解；管理端标准创建双模式 |
| **易混术语** | 管理端文档口语「企业技能」= **系统归属** `ownerType=1`。本文「企业级技能」= **企业租户归属** `ownerType=3`。 |

---

## 1. 结论先行

| 问题 | 结论 |
| ---- | ---- |
| 现网个人 / 系统技能怎么建、怎么鉴权、怎么下发？ | 见 §2。个人靠自建合并；系统靠权限中心 / 订阅 / Apollo 默认名单。 |
| 归属类型要不要加企业级？ | **要加 `ownerType=3`**。隔离继续用 A-03 的 `enterprise_id` + `group_org_id`，二者不是同一轴。 |
| 「绑本企业数字人、不走权限」现网是否支持？ | **运行时已支持**（`mergeAssociateHumanBoundSkillIds`）。缺口在绑定时未校验技能归属、前端 `id` 字段对不齐。 |
| 企业创建页怎么做？ | **独立创建/编辑页，只建企业级技能**；复用管理端标准创建：**压缩包导入 + 选工具创建**；不走 UniSphere / Apollo 系统技能名单。 |
| 企业技能如何被数字人用上？ | 创建并发布 → 数字人详情技能 Tab 绑定 → 对话下发 `general_skills` 时并入绑定技能，**不再做权限中心校验**。 |
| 选工具后代理参数怎么传？ | **不在技能创建页再传一层。** 契约在工具表 `in_parameters`；运行时走 Tool Proxy（`X-Tool-Token` + 分桶注入）。见 §5。 |

---

## 2. 现网技能全流程（个人、系统）

### 2.1 对象与表

| 产品名 | 表 | 企业 API |
| ------ | -- | -------- |
| 技能 | `function_detail` | `/api/ent/v1/skill/` |
| 工具 | `skill_detail` | `/api/ent/v1/tool/` |
| 技能↔工具 | `function_skill` | 标准创建写绑定 |
| 技能↔数字人 | `digital_function` | `/api/ent/v1/human/{id}/skill/*` |

`function_detail.owner_type` 现仅两种：

| 值 | 常量 | 含义 | `owner_id` |
| -- | ---- | ---- | ---------- |
| 1 | `FUNCTION_OWNER_TYPE_SYSTEM` | 系统 / 平台目录 | `"0"` |
| 2 | `FUNCTION_OWNER_TYPE_USER` | 个人自建 | 创建人 `boId` |

A-03 另加组织轴：`enterprise_id`、`group_org_id`。平台存量 `enterprise_id=0`。企业端 list/写强制当前 BizEnv。

### 2.2 创建路径

```mermaid
flowchart TD
  subgraph portal [门户 nxin-home]
    P1[选工具 / 提示词 / 导入]
    P2[FunctionPortalCreateService]
    P3[ownerType 1 或 2]
    P1 --> P2 --> P3
  end

  subgraph manage [管理端]
    M1[导入 tar / 选工具]
    M2[ManageStandardSkillCreateService]
    M3{ownerType}
    M4[系统: Apollo boId 名单]
    M5[个人: 默认允许]
    M1 --> M2 --> M3
    M3 -->|1| M4
    M3 -->|2| M5
  end

  subgraph entNow [企业端爱思 现状]
    E1[抽屉: 名称/描述/分类]
    E2[insertFunction]
    E3[强制 channelId + ownerType 仅 1/2]
    E1 --> E2 --> E3
  end

  P3 --> Save[function_detail 标准版]
  M4 --> Save
  M5 --> Save
  E3 -.->|走不通标准创建| Gap[无 tar / 无工具 / 要通道]
```

| 端 | 入口 | 双模式 | 归属 | 权限门槛 |
| -- | ---- | ------ | ---- | -------- |
| 门户 | `/brain/skill/detail` | 工具 + 提示词（及导入） | 1 / 2 | 系统新建走 UniSphere 功能点 |
| 管理端 | `function/generation` | **导入 tar** + **选工具** | 1 / 2 | 系统新建：Apollo `canManageCreateSystemSkill` |
| 企业端 | `aisi/skill` 抽屉 | **无** | 未强制企业类型 | 菜单码 `aisi:skill`；`insertFunction` **必须 channelId** |

管理端标准保存：`POST /api/manage/v1/function/detail/standard/saveAndUpdate`  
- 导入：`processDesc` Base64 tar，`createMode=2`  
- 工具：`toolIds` + `instruction`，`createMode=1`  
发布：`/standard/publish` → `publishSkill`

企业端 `EnterpriseSkillController.insert` 只调 `insertFunction`：要通道、不写技能包、不绑工具、不走 IDEA_GENERATE。爱思页只填名称/描述/分类 → **建不出可下发的标准技能**。

### 2.3 使用与下发（权限校验发生在哪）

对话侧组装 `general_skills` 时，门户口径大致三层：

1. **权限中心 / 企业功能树 ∩ 订阅**（`resolvePortalAuthorizedFunctionIds`）
2. **用户自建已发布**（`ownerType=2`，不在权限内也合并）
3. **Apollo 默认系统技能**（可选）

数字人绑定技能是第四路，且**故意不走权限**：

```text
FunctionAIBrainServiceImpl.mergeAssociateHumanBoundSkillIds
  → digital_function 已绑技能 ID 并入 Set
  → 不再做 UniSphere / 订阅校验
```

同名冲突消解：`GeneralSkillsMetaMergeRules` 优先级 **个人(2) > 系统(1)**；未收录的 `ownerType` 视为最低。

### 2.4 企业端绑人现状

- 数字人详情技能 Tab 已能添加/移除（C-06）。
- 候选来自本企业技能分页（A-03）。
- **缺口 1**：`skill/add` 只 `assertHumanOwned`，**未** `assertSkillOwned`。
- **缺口 2**：前端传 `functionId`，`addHumanFunction` 用 `param.getId()` 查 `function_detail` → 易报「该功能不存在」。

---

## 3. 归属类型新增「企业级」的影响

### 3.1 方案对比

| 方案 | 做法 | 优点 | 缺点 |
| ---- | ---- | ---- | ---- |
| **A. 不加 ownerType** | 仅 `enterprise_id!=0` 表示企业技能，`ownerType` 仍用 1 | 改动面小 | 与平台系统技能语义混用；查重 `owner_id=0` 会撞平台；管理端「系统技能」名单/UniSphere 会误伤 |
| **B. ownerType=3 + 继续写 org 字段（推荐）** | `FUNCTION_OWNER_TYPE_ENTERPRISE=3`，`ownerId=enterpriseId`，同时写 `enterprise_id`/`group_org_id` | 归属轴与组织轴分离；查重、合并、UI 过滤干净 | 所有 `resolveOwnerType` / 优先级列表要扩 3 |
| **C. 仅 UI 写「企业」文案** | 库仍 1/2 | 零后端 | 无法表达租户归属，后续权限/门户会继续混淆 |

**推荐 B。** A-03 解决「属于哪家企业」；`ownerType=3` 解决「这是租户资产而非平台目录/个人自建」。两轴都要。

### 3.2 字段约定（方案 B）

| 字段 | 企业级技能取值 |
| ---- | -------------- |
| `owner_type` | **3** |
| `owner_id` | `String.valueOf(enterpriseId)` |
| `enterprise_id` | 当前 BizEnv 企业 |
| `group_org_id` | 当前 Token 集团 |
| `version_type` | 标准版（2） |
| `create_mode` | 1 工具 / 2 导入 |
| `create_bo_id` | 操作人 boId（审计，不是归属） |

查重口径保持「同一 `ownerType + ownerId` 下 `englishName` / `name` 唯一」。企业 A 与企业 B 可同名；企业与平台系统技能可同名，下发时按 §3.4 消解。

### 3.3 必须改动的校验点

下列逻辑目前 **只认 1/2**，非法即失败。加 3 后企业入口必须放行，管理端/门户入口默认仍禁止选 3（避免运营误建成「伪企业技能」且 `enterprise_id=0`）。

- `ConstantsSystem.resolveOwnerType` / `isFunctionOwnerSystem`
- `ManageStandardSkillCreateServiceImpl.resolveOwnerType` / `resolveOwnerId`
- `FunctionPortalCreateServiceImpl.resolveOwnerType`
- `FunctionDetailServiceImpl.applyOwnerFieldsForSave`
- 管理端、门户创建页归属下拉：**不出现**「企业级」（企业级只从爱思页创建）

企业标准创建门面：

- **忽略**请求体里的 `ownerType` / `ownerId` / `enterpriseId`
- 服务端强制 `ownerType=3`、`ownerId`、org 字段
- **不调用** `assertManageOwnerCreateAllowed`（Apollo 系统名单）
- **不注册** UniSphere 功能点

### 3.4 下发合并优先级

建议：

```text
个人(2) > 企业(3) > 系统(1)
```

理由：会话里用户自建覆盖租户技能；租户技能覆盖平台同名目录。`OWNER_TYPE_KEEP_PRIORITY` 未收录 3 时企业技能会被系统技能挤掉，**必须改列表**。

### 3.5 可见范围（本期边界）

| 端 | 企业级技能（ownerType=3） |
| -- | ------------------------ |
| 爱思技能列表 | 仅本企业 |
| 爱思数字人技能候选 | 仅本企业 **已发布** |
| 管理端技能列表 | 可按归属筛选看到（运维），**不在管理端新建 3** |
| 门户技能广场 / 订阅 / UniSphere | **不出现、不订阅、不注册** |
| 门户「我的技能」 | **不出现**（不是个人自建） |

本期使用路径只有一条：**绑到本企业数字人**。不把企业技能做成第二套权限中心目录。

### 3.6 工具（skill_detail）归属

工具已有 A-03 org 字段。本期 **不新增** 工具 `ownerType=3`（工具表若无对等枚举则保持 org 隔离即可）。  
选工具创建时：候选 = **本企业工具**；禁止绑 `enterprise_id=0` 的平台工具（避免企业技能依赖平台目录、停用后失效）。  
工具必须带可运行的 `code` + `in_parameters`（及输出参数），否则技能 meta 改写不出 Proxy URL、网关也无法注入身份。详见 §5。

---

## 4. 使用方案：绑数字人、不走权限

### 4.1 目标链路

```mermaid
sequenceDiagram
  participant Admin as 企业管理员
  participant Skill as 爱思技能页
  participant API as /api/ent/v1
  participant Human as 数字人详情
  participant Chat as 对话下发

  Admin->>Skill: 导入包或选工具创建
  Skill->>API: standard/saveAndUpdate（强制 ownerType=3）
  Admin->>Skill: 发布
  Skill->>API: standard/publish
  Admin->>Human: 绑定该技能
  Human->>API: human/{id}/skill/add（assertSkillOwned + 用 function_detail.id）
  Chat->>Chat: mergeAssociateHumanBoundSkillIds
  Note over Chat: 并入 general_skills，跳过 UniSphere/订阅
```

### 4.2 现网是否支持

| 环节 | 是否支持 | 说明 |
| ---- | -------- | ---- |
| 绑到 `digital_function` | 有 API | 缺技能归属校验；`id` 入参错位 |
| 运行时并入下发集 | **已支持** | `mergeAssociateHumanBoundSkillIds` 不查权限 |
| 创建出可发布的标准技能 | **不支持** | 企业 insert 不是标准创建 |
| 企业技能不进权限中心 | 天然 | 不注册 UniSphere 即可 |
| 仅本企业数字人可绑 | 半支持 | 人已 `assertHumanOwned`；技能未 assert |

结论：**使用侧「绑人即可用、不走用户技能权限」现网语义已成立**；要闭环必须补创建 + 绑定校验 + id 对齐。无需新的运行时权限开关。

### 4.3 绑定规则（本期）

1. 只能绑 **本企业** `ownerType=3` 且 **已发布** 的技能（`state` 与现网发布态一致）。
2. 不在企业端绑定平台系统技能（`ownerType=1` 且 `enterprise_id=0`）。平台技能若需给企业用，仍走开通/订阅/默认名单，不走本页。
3. `addHumanFunction` 入参统一为 `function_detail.id`（可兼容 `functionId` 字段，服务端归一）。
4. 绑后清数字人技能缓存（现网已做）。

### 4.4 不在本期

- 企业技能进门户广场、订阅、UniSphere 注册
- 集团共享技能（`group_org_id` 跨企业可见）
- DataHub / 问数 DSL 创建技能（数据模型暂缓）
- 管理端创建 `ownerType=3`
- 企业端新建/删除数字人

---

## 5. 工具代理与参数传递

关联设计：[工具认证 Token 与代理网关](../../action/design/2026-07-16-tool-auth-token-and-proxy-gateway-design.md)、[in_parameters.fromToken](../../action/design/2026-07-16-tool-auth-in-parameters-from-token-and-skill-code-design.md)。

### 5.1 结论

选工具创建技能 **不会** 再传一套代理参数。技能页只绑定 `toolIds` 并写入 skill-meta；身份与业务参数在 **工具注册** 时声明，对话时由 **Tool Proxy** 代发。

爱思工具页当前的「代理认证」绑定的是 `strategyContent`（Metabase Guid），**Proxy 不读该字段**。企业 API 工具要把契约配在 `in_parameters`。

### 5.2 运行时链路

```mermaid
sequenceDiagram
  participant Chat as 对话 Webhook
  participant Agent as Agent
  participant Proxy as ToolProxy
  participant DB as skill_detail
  participant Down as 下游 API

  Chat->>Chat: 签发 toolToken，写入 X-Tool-Token
  Chat->>Agent: skill-meta（创建时 url 已是 Proxy 入口）
  Agent->>Proxy: {method} /api/tool-proxy/v1/invoke/{toolCode}
  Note over Agent,Proxy: 真实 HTTP：query/header/body 原样带来<br/>头：X-Tool-Token: Bearer …
  Proxy->>Proxy: 验 JWT → Redis Session
  Proxy->>DB: 按 code 读 url / in_parameters
  Proxy->>Proxy: capture → stripIdentity → injectFromSession → applyDefaults
  Proxy->>Down: 代发 skill_detail.url（注入后的桶）
  Down-->>Agent: 透传下游 body（不包 SysResult）
```

- `toolCode` = `skill_detail.code`（企业 `insertSkill` 已服务端生成 UUID，禁止前端改）。
- Token 头 **不转下游**；`Authorization` 可透传给下游业务鉴权。
- `allowedToolCodes` 非空时，不在名单内 → 403。

### 5.3 参数分桶与处理顺序

Agent **没有** `{header,query,body}` 自定义信封。网关从 `HttpServletRequest` 采集五桶：

| 桶 | 采集 | 代发 |
| -- | ---- | ---- |
| `query` | URL querystring | 拼到下游 URL |
| `headers` | 入站头（跳过 Host / Cookie / `X-Tool-Token` / `Accept-Encoding`） | 转下游 |
| `path` | `/invoke/{code}` 后缀，对齐 `url` 中 `{id}` / `:id` | 替换占位 |
| `formData` | `x-www-form-urlencoded` | form 代发 |
| `body` | JSON 摊平；非 JSON 进 `_raw` / `_rawText` | JSON POST/PUT/PATCH |

顺序固定：

1. **capture**
2. **stripIdentity**：丢掉伪造的 `userId`/`boId`/`enterpriseId`/`groupId`/`humanId`/`accountId`/`datasetToken`/`token`/`X-Tool-Token`，以及 `factory*`、`*farmId`
3. **injectFromSession**：按 `in_parameters.fromToken` 用 Session 覆盖
4. **applyDefaults**：相对时间 / 静态默认值（**必填** fromToken 不补默认）
5. **Executor** 按 HTTP method + `contentType` 代发

例外：`fromToken` 且 **非必填** 的目标参数名剥离时保留，Session 无值时允许用客户端传入。

无 `in_parameters` 时走兜底：把 Session 已有的 `userId`、`enterpriseId`、`groupId`、`factoryKey` **全部打进 body**（精度不够，企业工具必须显式声明行）。

代发目标永远是表字段 `url`（非生产可用 `urlTest`），不是 invoke 地址。`contentType` 以枚举为准：**1 = JSON，2 = form**（`SkillsContentTypeEnum` / `ConstantConfig.CONTENT_TYPE_FORM=2`）。`ToolProxyExecutor`：form 桶非空 **或** `contentType==2` → form 代发。

### 5.4 `in_parameters` 契约（工具表，不是技能页）

| 字段 | 作用 |
| ---- | ---- |
| `name` | 下游参数名 |
| `location` | `query` / `header` / `path` / `formData` / `body`（默认 body） |
| `fromToken` | 是否从 toolToken Session 取值 |
| `tokenField` | Session 字段：`userId`、`enterpriseId`、`groupId`、`factoryId`、`humanId` 等 |
| `required` | 缺省 = true；必填 fromToken 进 `requiredContext`，Session 没有 → **40302** |
| `default` / `defaultType=relative` | Agent 未传时由网关补 |

`tokenField=factoryId` 且必填时，下游键名改为 Session 的 `factoryKey`（`pigFarmId` 等），规则与 `WebhookVo#getFactoryKey()` 相同。

两份 JSON：

| 库字段 | 谁用 |
| ------ | ---- |
| `in_parameters` | **Proxy** 注入 / location / 默认值 |
| `in_parameters_analysis` | **下发 Agent 的 schema**（枚举展开） |

下发前删除「必填 + fromToken」行，避免模型自己填身份。非必填 fromToken 仍暴露；回退：Session → 客户端入参 → default。

现网 `verifySkillParam`：API 工具（`type=2`）**请求参数、输出参数均不能为空**。爱思工具页不传 `inParametersList` / 输出参数时，保存会失败。

### 5.5 技能 meta 如何接到 Proxy

选工具创建（`overwriteUrlWithProxy=true`）写入 skill-meta：

```text
url       = {local.domain}/api/tool-proxy/v1/invoke/{skill_detail.code}
proxy_url = 同上
method / content_type = 工具表原值
in_parameters（分析后）= 去掉必填 fromToken 后的 Agent 可见参数
```

依赖 Apollo/`local.domain`；未配置则跳过改写并打日志。无 `code` 则无法拼 Proxy URL。

对话运行时组装 `general_skills` 用 `overwriteUrlWithProxy=false`：`url` 仍为下游地址，另带 `proxy_url`。**选工具创建闭环以创建时写入的沙箱 skill-meta 为准**（url 已是 Proxy）。

技能页只做绑定，不改工具入参。改代理行为 → 去爱思 **工具** 页改 `in_parameters`，再视情况重新保存/发布技能以刷新 skill-meta。

### 5.6 对话身份从哪来

对话签发 `toolToken`（JWT 指针 + Redis Session，TTL 120 分钟）。Webhook 写入 `X-Tool-Token`。  
企业技能「绑人即可用、不走权限中心」**不免除** Proxy 身份注入：Session 仍须有 `userId`；工具若声明 `enterpriseId`/`factoryId` required，Session 必须带上（对话数字人场景从登录态 + BizEnv/厂级上下文写入，禁止客户端指定 `userId`）。

### 5.7 爱思工具页缺口（纳入本闭环）

| 现状 | 正确契约 |
| ---- | -------- |
| 「代理认证」→ `strategyContent` | API 工具 **不展示** 该字段（仅 MetaBase Guid 才用） |
| 无请求/输出参数表 | 对齐管理端精简表：`inParametersList` + 输出参数；支持 `fromToken` / `tokenField` / `location` / `required` / 默认值 |
| contentType 下拉 json=2、form=1，默认 2 | 改为 **1=JSON、2=form**，默认 JSON=1 |
| 不传参数导致保存失败或兜底乱注入 | 保存前校验与后端 `verifySkillParam` 一致 |

本期企业工具页 **不移植** 管理端脚本/SQL/海豚/UniSphere；只做 API 工具（`type=2`）可被选进技能并走 Proxy。

选工具创建页：展示工具名，可提示「未配请求参数的工具不可选」；硬拦无 `code` 或无有效 `in_parameters` 的工具。

---

## 6. 企业级技能创建页（全流程）

### 6.1 产品约束

- **本页只创建企业级技能**，无归属下拉。
- **导入压缩包** 与 **选工具创建** 都要支持，交互对齐管理端 `function/generation`，但裁掉：归属、UniSphere、协助编辑、DataHub、企业数据集。
- 列表页抽屉「只填名称描述」**废弃**（无法形成可运行技能）。

### 6.2 信息架构

| 页面 | 路由（建议） | 职责 |
| ---- | ------------ | ---- |
| 技能列表 | `/aisi/skill` | 本企业技能；新增 / 编辑跳转全流程页；启停、删除 |
| 创建 | `/aisi/skill/create` | 仅企业级；双模式 |
| 编辑 | `/aisi/skill/edit/:code` | 回显；模式按 `create_mode` / 是否有 tar 锁定 |

页头沿用 `AisiPageHead`：标题「创建技能」/「编辑技能」；说明「创建本企业技能，绑定到数字人后即可调用，无需再开通权限」。

### 6.3 创建方式

**模式 A：导入压缩包**

- 上传 zip / tar（前端转现网 `processDesc` Base64 tar，与管理端同一校验 `validateProcessDescTar`）。
- 必填：名称、介绍。
- 取数方式：**固定 LEGACY**，页面不展示 DataHub（问数暂缓）。
- `createMode=2`。

**模式 B：选工具创建**

- 左侧：本企业工具多选（`/api/ent/v1/tool/pageList`）。
- 右侧：技能提示词 `instruction`（保存 / 按提示词生成技能文档，复用管理端同一后端）。
- 硬性：至少 1 个工具 + 非空提示词；工具须有 `code` 与有效请求参数（§5.7）。
- **不在本页配置** fromToken / 代理头；改工具入参去工具页。
- `createMode=1`，`datasetFetchMode=LEGACY`。

编辑：已有 `code` 后创建方式锁定（与管理端一致）。

### 6.4 后端 API（企业门面）

不直接打管理端 `/api/manage/v1/function/detail/standard/*`（管理端 cookie/权限/归属解析都按运营身份）。

新增（均带 BizEnv + `aisi:skill`）：

| 方法 | 路径 | 说明 |
| ---- | ---- | ---- |
| POST | `/api/ent/v1/skill/standard/saveAndUpdate` | 包装 `ManageStandardSkillCreateService.saveOrUpdate`，强制 owner/org |
| POST | `/api/ent/v1/skill/standard/publish` | 包装 `publishSkill`，先 `assertSkillOwnedByCode` |
| GET | `/api/ent/v1/skill/{id}/info` | 已有；编辑回显需带 `toolIds`、`instruction`、`createMode`、tar 是否存在 |

废弃企业页对 `insert` 轻量创建的依赖（接口可保留给兼容，爱思前端不再调用）。`update` / `updateStatus` / `delete` 继续，但更新企业级技能时禁止改 `ownerType`。

保存时服务端强制：

```text
ownerType = 3
ownerId   = String(enterpriseId)
enterpriseId / groupOrgId = BizEnv
忽略入参 ownerType、channelId（标准创建不绑通道）
toolIds 逐条 assertToolOwned
```

### 6.5 发布与启用

与管理端一致：**保存草稿 → 发布** 后才可被数字人绑定。  
列表开关沿用 `updateStatus`（已发布后的启停，不等于「未发布」）。

未发布技能：列表可见、标注草稿；数字人候选列表过滤掉。

### 6.6 全流程控制（页面状态机）

```text
[填写基本信息]
    ├─ 导入：上传包校验通过
    └─ 工具：已选工具 + 提示词非空
        → 可「保存」
        → 保存成功后可「发布」
        → 发布成功后可在数字人 Tab 绑定
        → 绑定后对话可用
```

按钮：

| 动作 | 条件 |
| ---- | ---- |
| 保存 | 名称+介绍；导入有合法包 **或** 工具模式有工具+提示词 |
| 发布 | 已保存且有 `code`；非协助/非管理端名单逻辑 |
| 绑定 | 在数字人详情；技能已发布且属本企业 |

开通台若关闭技能菜单：入口不可见（现网菜单包）；后端 `PERM_SKILL` 仍拦截。

### 6.7 前端实现原则

- 爱思页 **产品化精简**：不整页复制 `generation/index.vue` 的运营能力（归属、DataHub、UniSphere、协助编辑）。
- 可抽共用：压缩包转 tar、工具多选、提示词编辑、发布按钮状态。优先复制裁剪，避免把管理端运营逻辑带进企业端。
- 绑人入参改为 `{ id: skill.id }`（或后端同时认 `functionId`）。

---

## 7. 缺口清单（实施时按序）

| ID | 项 | 端 | 优先级 |
| -- | -- | -- | ------ |
| S-01 | `FUNCTION_OWNER_TYPE_ENTERPRISE=3` + `resolveOwnerId` + 全量 1/2 白名单扩 3 | 后端 | P0 |
| S-02 | `GeneralSkillsMetaMergeRules`：2 > 3 > 1 | 后端 | P0 |
| S-03 | 企业 `standard/saveAndUpdate` + `publish` 门面 | 后端 | P0 |
| S-04 | 工具创建校验 `assertToolOwned` | 后端 | P0 |
| S-05 | `skill/add`：`assertSkillOwned`；入参 `id`/`functionId` 归一；仅已发布企业技能 | 后端 | P0 |
| S-06 | 爱思创建/编辑全流程页（导入+工具） | 前端 | P0 |
| S-07 | 列表「新增」改跳转；废弃轻量抽屉新建 | 前端 | P0 |
| S-08 | 数字人 Tab 绑人传 `id`；候选仅已发布 | 前端 | P0 |
| S-09 | 企业 list 过滤 `ownerType=3`（或仅本企业且 3） | 后端 | P0 |
| S-10 | 单测：强制归属、禁 UniSphere、绑人 IDOR、同名消解 | 后端 | P0 |
| S-11 | 管理端/门户创建拒绝 ownerType=3 | 后端 | P1 |
| S-12 | 管理端列表可筛选企业级（只读运维，可选） | 两端 | P2 |
| S-13 | 爱思工具页：请求/输出参数表（含 fromToken/location）；去掉 API 工具的 strategyContent | 前端 | P0 |
| S-14 | 爱思工具 contentType 对齐枚举 1=JSON / 2=form，默认 1 | 前端 | P0 |
| S-15 | 选工具创建：过滤无 code / 无有效 in_parameters 的工具 | 前端 | P0 |
| S-16 | 企业 insert 工具时 skillProperty 空指针防护（与参数表一并） | 后端 | P1 |
| S-17 | OpenClaw `buildDesiredSkills` merge 数字人绑定技能 | 后端 | **P0** |
| S-18 | Webhook 缺 enterpriseId 时用数字人归属回填后再签发 Token | 后端 | **P0** |
| S-19 | 改工具后沙箱 skill-meta / OpenClaw deploy 刷新策略 | 后端 | P1 |
| S-20 | 企业技能（ownerType=3）ZXH2 下发强制 `url=proxy_url` | 后端 | **P0** |

DDL：`owner_type` 若为注释型 tinyint，**不必改列类型**；补增量 SQL 注释 + 常量即可。无需新表。

---

## 8. 验收口径

1. 企业管理员在爱思用 **压缩包** 创建技能 → 发布 → 绑本企业数字人 → 对话能调到该技能（权限中心无该功能点）。
2. 同一管理员用 **选工具** 创建另一技能 → 同样可绑可用。
3. 创建结果 `owner_type=3`，`owner_id`/`enterprise_id` 为本企业；管理端/门户创建接口传 3 被拒绝。
4. 跨企业 `skill/add`、跨企业改技能 → 403。
5. 未发布技能不能绑到数字人。
6. 爱思创建页 **没有** 归属下拉，不能建成个人或系统技能。
7. 同英文名：个人技能优先于企业技能，企业技能优先于系统技能。
8. 企业 API 工具保存必须带请求参数与输出参数；`contentType=1` 走 JSON 代发，`=2` 走 form。
9. 工具 `fromToken`+`tokenField=userId/enterpriseId` 时，对话打 Proxy：客户端伪造的身份被剥离，下游拿到 Session 值；`strategyContent` 不出现在下游头/query/body。
11. ZXH2 与 OpenClaw 问答都能调到已发布的企业绑定技能。
12. 企业技能下发的工具 `url` 为 Proxy 入口（有 `local.domain` 时）。
13. Webhook 未传 `enterpriseId` 时，用数字人归属回填，toolToken Session 含该企业 id。

---

## 9. 拍板结论（2026-08-17）

| # | 项 | 结论 |
| - | -- | ---- |
| 1 | 归属类型 | **新增 `ownerType=3`**，同时写 `enterprise_id` / `group_org_id` |
| 2 | 使用路径 | **只绑本企业数字人**；不进门户广场 / 订阅 / UniSphere |
| 3 | 数字人候选 | **本期不绑平台系统技能**；候选仅本企业 `ownerType=3` |
| 4 | 工具候选 | **仅本企业工具** |
| 5 | 取数方式 | **固定 LEGACY（原接口）**，页面隐藏 DataHub |
| 6 | 未发布 | **不能绑定** |
| 7 | 代理参数 | **契约在工具 `in_parameters`**；技能创建页不另传代理参数 |
| 8 | 爱思工具页 | **补请求/输出参数（含 fromToken）**；API 工具不展示 `strategyContent`；contentType **1=JSON / 2=form** |
| 9 | Token | 对话签发 `toolToken` 写入 `X-Tool-Token`；企业 required 字段须在 Session 中（禁止客户端指定 userId） |
| 10 | 通道 | 企业模板数字人 **ZXH2 与 OpenClaw 都支持**；两条通道都要下发 **数字人绑定技能** |
| 11 | OpenClaw | **S-17 为 P0**：`buildDesiredSkills` 必须 `mergeAssociateHumanBoundSkillIds` |
| 12 | 问答企业 id | Webhook 缺 `enterpriseId` 时，用当前数字人 `enterprise_id` 回填，再签发 toolToken |
| 13 | 企业技能 Proxy | **强制走 `proxy_url`**：ZXH2 下发企业技能（ownerType=3）时用 Proxy 覆盖 `url`；创建态 skill-meta 已覆盖 |

下一步：按实施计划编码。

---

## 10. 全流程闭环与断点（2026-08-17 复核）

四段必须串起来才算闭环：**工具 → 技能 → 绑数字人 → 问答下发**。

```text
[爱思工具] 注册 API + in_parameters（fromToken）+ 生成 code
    → [爱思技能] 选该工具 / 或导入包 → 发布 state=1
    → [数字人] digital_function 绑定 function_detail.id
    → [问答] 通道下发该技能 meta；工具 HTTP 经 Proxy 注入身份
```

### 10.1 问答实际吃哪份数据

| 通道 | 技能从哪来 | 是否合并数字人绑定 | 工具 URL |
| ---- | ---------- | ------------------ | -------- |
| **ZXH2**（`roleType=zxh2`） | `general_skills_info`：门户可用集 ∪ **绑人**，再滤 **已发布** | **会** `mergeAssociateHumanBoundSkillIds` | 企业技能（ownerType=3）**强制** `url=proxy_url`；平台技能仍双写（可直连） |
| **OpenClaw** | 沙箱 deploy：门户可用集 ∪ **绑人**，写 process_desc | **会** merge（S-17 P0） | 创建时 skill-meta 已把工具 `url` 写成 Proxy |
| ZXH2 另有 `skills` | `digital_skills`（工具直接绑人，旧表） | 与企业技能 Tab **不是同一张表** | 企业闭环不走这条 |

企业技能 `ownerType=3` **不进** 权限中心 / 企业功能树 /「我的技能(2)」。ZXH2、OpenClaw **都靠绑人 merge** 才能吃到企业技能。

绑人查询 SQL：`fd.state in (1,2)`（已发布 + 开发中）；问答 `listPublished` 再滤 `state=1`。开发中已绑的技能问答仍不可用。

Webhook 签发 `toolToken`：优先用 **WebhookVo.enterpriseId**；缺省时用数字人 `enterprise_id` 回填后再签发。未带回填后仍无企业 id 时，工具 `fromToken+enterpriseId` required → Proxy **40302**。

### 10.2 分步是否闭环

| 步骤 | 现状 | 闭环？ |
| ---- | ---- | ------ |
| 工具创建/编辑 | 后端 `insertSkill` 生成 `code`，`verifySkillParam` 要求 type=2 必须有请求/输出参数，并在校验时生成 `inParametersAnalysis`。爱思页不填参数、contentType 反了、误用 `strategyContent` | **产品页断**；补 S-13/S-14 后可接 Proxy |
| 工具改参后技能 | Redis `function_skill` meta 会失效，ZXH2 下次问答读新库。沙箱 skill-meta.json **不会**因改工具自动重写 | ZXH2 **半闭环**；OpenClaw/导入包 **须重新保存技能** |
| 技能创建 | 企业 insert 不是标准创建，无 tar/无工具绑定 | **断**（S-03/S-06） |
| 技能选工具 | 写 `function_skill` + skill-meta（创建时 url→Proxy） | 实现后门面闭环；依赖工具已有 code+参数 |
| 技能发布 | 现网 `publishSkill` 可复用 | 门面补归属校验后闭环 |
| 绑数字人 | API 有；未 assert 技能归属/已发布/ownerType=3；前端 `functionId` vs `id` | **半断**（S-05/S-08）；绑上后 ZXH2 才能 merge |
| 问答 ZXH2 | merge 绑人 + 只下发已发布；企业技能 url 强制 Proxy | **须实现覆盖 url** |
| 问答 OpenClaw | deploy 必须 merge 绑人 | **须实现 S-17** |
| 身份注入 | Token 回填企业 id；企业技能强制 Proxy | **须实现 S-18/S-20** |

### 10.3 实施时必须补的断点（相对原计划）

| ID | 断点 | 建议 |
| -- | ---- | ---- |
| S-17 | OpenClaw `buildDesiredSkills` merge 数字人绑定 | **P0**（ZXH2/OpenClaw 都支持） |
| S-18 | Webhook 缺 enterpriseId 时用数字人归属回填后再签发 Token | **P0** |
| S-19 | 改工具后沙箱 skill-meta / OpenClaw deploy 刷新策略 | P1 |
| S-20 | 企业技能（ownerType=3）ZXH2 下发强制 `url=proxy_url` | **P0** |

企业模板数字人通道 **ZXH2 与 OpenClaw 都支持**，两条都要携带绑定技能。

---

## 修订

| 版本 | 说明 |
| ---- | ---- |
| 2026-08-17 | 初版；六项拍板 |
| 2026-08-17b | 增补 §5 工具代理参数传递；缺口 S-13～S-16；拍板 7～9 |
| 2026-08-17c | 增补 §10 全流程闭环与断点（工具/技能/绑人/问答） |
| 2026-08-17d | 拍板：双通道都带绑人技能；OpenClaw S-17 P0；企业技能强制 proxy_url；Webhook 回填 enterpriseId |
