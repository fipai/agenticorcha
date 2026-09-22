# 管理端「工具方式」创建技能设计

> 日期：2026-07-20  
> 状态：实现中  
> 范围：`nxin-manage-back-ui` 技能创建页 + `agenticorcha-console-service` 管理端权限/保存校验  
> 参考：门户 `nxin-home` `/brain/skill/detail`；管理端现页 `function/generation`

---

## 1. 背景与目标

### 1.1 现状

| 端 | 页面 | 创建方式 |
|----|------|----------|
| 门户（nxin-home） | `/brain/skill/detail` | 选工具/企业数据 + 技能提示词 → 生成文档 → 发布 |
| 管理端（nxin-manage-back-ui） | `views/digital/function/generation` | 以 ZIP/tar **导入**技能文档为主（`FileEditorPanel`） |

管理端后端 `ManageStandardSkillCreateService` 已支持 `toolIds` 绑定，缺的是管理端 UI 把「工具 + 提示词」链路接上。

### 1.2 本期目标

1. 在管理端创建页增加 **导入创建 / 工具创建** 双模式（可切换）。
2. **工具创建**对齐门户：左侧选工具 + 右侧技能提示词（保存 / 按提示词重新生成技能文档）+ 现有试跑区。
3. 工具数据来源：**工具管理**同源接口（`/api/manage/v1/skill/detail/...`），不走门户企业工具树。
4. **不做**管理端「通过企业数据创建技能」（不移植企业数据集面板）。
5. 归属权限：
   - **个人技能**（`ownerType = 2`）：管理端默认人人可建。
   - **系统技能**（`ownerType = 1`，产品口语「企业技能」）：管理端独立 Apollo **人员 boId 集合**控制；仅名单内可**新建**系统归属。

### 1.3 非本期

- 门户 `nxin-home` 改造
- 管理端企业数据集绑定 / 企业数据创建
- 协助编辑（assist）改造成工具模式（assist 保持现有文档编辑行为）
- 跨端共享组件库抽取
- 改变门户 `register-permissions` / UniSphere 功能点逻辑

---

## 2. 决策摘要

| 项 | 决策 |
|----|------|
| 「企业技能」含义 | 现有 **系统** 归属（`ownerType = 1`） |
| 模式共存 | **A**：导入创建与工具创建并存，界面可切换 |
| 工具模式完整度 | **A**：对齐门户（工具面板 + PromptEditor + 保存/重生） |
| 工具数据源 | **B**：管理端工具管理列表/树同源 API |
| 取数方式 UI | **A**：工具模式隐藏；导入模式保留 |
| 系统技能权限 | 管理端独立 Apollo：可创建系统技能的 **boId 集合** |
| 个人技能权限 | 管理端默认允许（不查 UniSphere 个人功能点） |
| 名单约束范围 | **仅约束新建系统归属**；编辑已有系统技能不因不在名单而禁止 |
| 技术方案 | 方案 1：管理端双模式 UI + 轻量后端权限扩展 |

---

## 3. 页面交互

### 3.1 入口与模式

- 入口不变：`nxin-manage-back-ui` → `src/views/digital/function/generation/index.vue`
- 新建：提供「导入创建 / 工具创建」切换（如 Radio / Segmented）
- 编辑回显：
  - 存在工具绑定（`toolIds` 非空）且适合工具工作区 → 默认「工具创建」，回填工具与提示词
  - 纯导入技能 → 默认「导入创建」
- 协助编辑（`assist`）：不引入工具创建改造，继续现有标准流程编辑

### 3.2 导入创建（保持现网）

- `FileEditorPanel` + `SkillRunChatPanel`
- 表单展示「取数方式」（原接口 / DataHub）；创建后不可改规则不变

### 3.3 工具创建（新增）

- 左侧：仅「工具」选择（搜索、多选）；**不展示**企业数据区
- 右侧：技能提示词编辑区（锁行资源、自由文本、保存、重新生成确认）
- 试跑：复用 `SkillRunChatPanel`
- **不展示**取数方式；保存时 `datasetFetchMode` 固定默认「原接口」（`LEGACY = 1`）
- 保存/发布前建议至少选择 **1 个工具**（管理端工具模式硬性校验）

### 3.4 归属下拉

| 选项 | value | 可选条件 |
|------|-------|----------|
| 个人 | 2 | 始终可选 |
| 系统 | 1 | 当前登录人 boId ∈ Apollo 系统创建人员集合 |

---

## 4. Apollo 与权限

### 4.1 配置

- 挂在现有 `skillConfig`（或同级管理端专用节点，实现时与现有 Apollo 读取方式对齐）
- 建议 key：`manage.system.skill.creator.bo.ids`（点分隔）
- 值：人员 **boId** 的逗号分隔字符串（解析时 trim，忽略空项与非法 token）
- 示例：`"10001,10002"`

### 4.2 校验规则

| 场景 | 行为 |
|------|------|
| 新建个人技能 | 允许 |
| 新建系统技能且 boId ∈ 集合 | 允许 |
| 新建系统技能且 boId ∉ 集合 | 拒绝（明确文案） |
| 编辑已有系统技能 | 不因名单外禁止（沿用现有可编辑策略） |
| 门户创建 | 本期不改 |

### 4.3 管理端权限查询接口

- 新增轻量接口（或挂在现有 manage function 创建 Controller 下），供 generation 页初始化：
  - 返回形如：`{ registerPersonSkill: true, registerSystemSkill: boolean }`
  - `registerPersonSkill` 管理端固定 `true`
  - `registerSystemSkill` = 当前 boId ∈ Apollo 集合
- 前端仅用于渲染归属下拉；**真正拦截以保存接口后端校验为准**

---

## 5. 接口与数据流

### 5.1 工具列表

- 使用工具管理同源：`POST /api/manage/v1/skill/detail/pageList`（及如需分类的 `skillType/options`）
- 选中项的 id 为 `skill_detail.id`，写入保存请求的 `toolIds`
- 不调用门户企业数据集 options；工具模式不传 `datasetIds` / `datasetToken`（或传空）

### 5.2 保存 / 发布

- 继续：
  - `POST /api/manage/v1/function/detail/standard/saveAndUpdate`
  - `POST /api/manage/v1/function/detail/standard/publish`（路径以现网为准）
- 请求体沿用 `SkillSaveRequest`：名称、归属、图标、介绍、`instruction`/`prompt`、`toolIds`、`processDesc`（Base64 tar）、`datasetFetchMode` 等
- `resource_bind_type`：
  - 工具模式仅工具 → 「仅工具」
  - 导入模式可继续工具与数据集皆空（tar 自包含），保持现有 `normalizeAndValidateManageResourceBinding` 语义

### 5.3 提示词重新生成

- 语义对齐门户：确认后按新提示词重新生成技能文档并替换 `processDesc`
- 具体 endpoint 在实现计划中点名（复用门户同款生成 API 或管理端已有生成链路），设计层约定「与门户 regenerate 同语义、同产物」

### 5.4 落库要点

- `function_detail`：主档与归属、`dataset_fetch_mode`（工具模式默认 1）
- `function_skill`：按 `toolIds` 重写绑定
- `function_property.process_desc`：导入文件或提示词生成结果
- 不写企业数据集绑定（工具模式）

---

## 6. 前端组件拆分

路径：`nxin-manage-back-ui/src/views/digital/function/generation/`

| 组件 | 职责 |
|------|------|
| `index.vue` | 模式切换、归属权限、表单、保存/发布编排、子面板显隐 |
| `CreateModeSwitch`（可内联） | 导入 / 工具 切换 |
| `ToolPickerPanel` | 工具管理列表拉取、搜索、多选 |
| `PromptEditorPanel` | 自 nxin-home 移植到 Vue3：锁行、编辑、保存、重生确认 |
| 现有 `FileEditorPanel` | 仅导入模式 |
| 现有 `SkillRunChatPanel` | 两模式共用试跑 |

不移植门户 `EnterpriseDataPanel` 的数据集部分；若复用其工具区逻辑，应拆成「仅工具」面板，避免带入企业数据依赖。

---

## 7. 后端改动边界

| 模块 | 改动 |
|------|------|
| Apollo / ConfigAccessor | 读取 `manage.system.skill.creator.bo.ids` |
| Manage Controller | 权限查询接口 |
| `ManageStandardSkillCreateService` | 新建系统归属时 boId ∈ 集合校验 |
| 门户 Create / register-permissions | **不改** |

---

## 8. 错误处理

- 无系统创建权限却提交系统归属 → 后端拒绝 + 前端 toast
- 工具模式 0 个工具保存/发布 → 前端拦截并提示
- 工具列表或提示词生成失败 → 可见错误，保留已填表单
- Apollo 配置缺失或空集合 → `registerSystemSkill = false`（仅个人可建）

---

## 9. 验收标准

1. 任意管理端登录用户可创建**个人**技能（导入或工具模式）。
2. 仅 Apollo 名单内用户可**新建系统**技能；名单外系统选项不可选，强造请求被拒。
3. 名单外用户仍可编辑**已有**系统技能（若其原本有编辑入口）。
4. 工具模式可选工具管理中的工具，保存后 `function_skill` 绑定正确。
5. 提示词保存/重新生成可更新技能文档，并可发布；试跑可用。
6. 导入模式与取数方式行为与现网一致；工具模式无企业数据 UI、无取数方式 UI。
7. 协助编辑模式行为不受本次工具创建改造破坏。

---

## 10. 测试要点

- 权限：空名单 / 单人名单 / 多人名单；个人新建；系统新建成功与失败。
- 模式切换：新建默认、编辑回显；若另一模式工作区有未保存改动，切换前弹确认，确认后丢弃对方草稿。
- 绑定：多工具、取消工具后保存清空绑定。
- 回归：导入创建、assist 编辑、publish、已有 datasetFetchMode 不可改。

---

## 11. 风险与依赖

- Vue2（home）→ Vue3（manage）移植 PromptEditor 工作量需单独估时。
- 提示词重生依赖的生成服务可用性与门户一致。
- Apollo 配置上线前需运维写入名单，否则无人可建系统技能（符合预期）。

## 12. 运维配置（实现说明）

Apollo 配置项 `ai.brain.architecture.privileges.config` 的 JSON 中，在 `skillConfig` 下增加：

```json
"manage.system.skill.creator.bo.ids": "10001,10002"
```

配置 key 为点分隔；值为逗号分隔字符串。空串或未配置视为无人可建系统技能。

管理端权限接口：`GET /api/manage/v1/function/detail/standard/create-permissions`。
