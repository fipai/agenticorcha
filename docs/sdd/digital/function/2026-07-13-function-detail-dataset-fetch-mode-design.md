# function_detail 数据集取数方式（dataset_fetch_mode）设计

> 日期：2026-07-13  
> 状态：待评审  
> 范围：agenticorcha-console-service（后端）+ 门户技能创建页前端（nxin-manage-back-ui 或 AI 大脑创建页）

---

## 1. 背景与目标

### 1.0 现状说明（重要）

**「原接口 vs DataHub」的区分发生在大模型/Agent 实际调用取数时**（下游按技能配置或上下文选择 apiSet 直连或 DataHub resolve），**并非** agenticorcha-console-service 在「技能绑定数据集」环节已实现两套并行取数链路。

在本项目（agenticorcha-console-service）当前代码中：

| 层级 | 现状 |
|------|------|
| 技能主档 / 绑定 | `function_detail` + `function_external_binding` 仅存数据集 ID；**无**取数方式字段 |
| 本服务内数据集相关 IO | 统一走 **apiSet**（如 `getDatasetMetaInnerJsonMapByIds`、`getDatasetMetaListForSkillMetabase`）；**未**接入 DataHub |
| 对话 SSE 响应 | citation 等结构可带 `provider: datahub`（见对话接口文档），属**下游回传约定**，非本仓库按技能配置分支 |

因此本期新增字段的目的，是**在技能主档预先配置取数方式**，并通过门户 save / `skill-meta.json` 传递给 Agent 生成与后续大模型调用侧；**agenticorcha-console-service 自身本期仍不据此切换取数实现**。

### 1.1 两套能力（概念层，供字段枚举对齐）

| 方式 | 含义（配置语义） |
|------|------------------|
| **原接口（apiSet）** | 大模型/Agent 取数走既有 apiSet 体系（与本项目现行元信息拉取一致） |
| **DataHub** | 大模型/Agent 取数走数据集中台 `POST /datahub/resolve`（SSE），见 `docs/sdd/integration/ai-brain/ai-datahub-integration.md` |

需在 `function_detail` 增加配置字段，供运营/用户在创建技能时指定上述方式，供下游读取；**非**指本仓库已具备双链路运行时。

### 1.2 本期目标（已确认）

| 项 | 决策 |
|----|------|
| 生效阶段 | **管理端配置期**；对话运行时不按该字段分支 |
| 本期行为 | **落库 + API 读写 + skill-meta.json 写入**；不切换 apiSet/DataHub 实际调用 |
| 适用范围 | **所有技能**均可配置（与 `resource_bind_type` 无联动校验） |
| 默认值 | **原接口（1）**；null/非法解析为 1 |
| **创建后不可改** | 更新时若入参与库中 `dataset_fetch_mode` 不一致则拒绝 |
| 管理端旧表单 UI | **本期不改** `DetailDialog` |
| 门户创建页 UI | **本期要改**：增加「取数方式」选择 |

### 1.3 非本期

- 对话运行时（`LLMChannelFactory`、`FunctionSkillMetaInfo` 下发、DataHub resolve 接入）
- 按 DataHub 切换数据集元信息拉取源
- UniSphere / 技能同步 payload 变更
- 管理端兼容版/标准版 DetailDialog 表单改造

---

## 2. 数据模型

### 2.1 库表变更

```sql
-- [2026-07-13] function_detail：数据集取数方式 dataset_fetch_mode
ALTER TABLE `function_detail`
  ADD COLUMN `dataset_fetch_mode` TINYINT NOT NULL DEFAULT 1
    COMMENT '数据集取数方式：1-原接口(数据集) 2-DataHub'
    AFTER `resource_bind_type`;
```

**存量数据**：依赖 `NOT NULL DEFAULT 1`，**无需**批量 `UPDATE`。

### 2.2 枚举 `DatasetFetchModeEnum`

| code | 常量 | 含义 |
|------|------|------|
| 1 | `LEGACY` | 原接口（数据集，默认） |
| 2 | `DATAHUB` | DataHub |

解析规则（对齐 `ResourceBindTypeEnum`）：

- `resolve(Integer raw)`：`null` 或非法 → `LEGACY`
- 管理端/门户 save：显式传 `1`/`2`；未传 → 新建用库默认 `1`，更新 `updateSelective` 不覆盖

校验：save 入参若显式传入且非 1/2 → 返回「数据集取数方式无效」。

### 2.3 增量脚本位置

`docs/sql/sqlupdate/2026/2026-07-13-function-detail-dataset-fetch-mode.sql`

---

## 3. 后端设计（agenticorcha-console-service）

### 3.1 实体与持久化

| 文件 | 改动 |
|------|------|
| `FunctionDetail.java` | 增加 `datasetFetchMode` |
| `FunctionDetailDao.xml` | `BaseResultMap`、列清单、insert/update/select |
| `DatasetFetchModeEnum.java` | 新建，放 `digital/enums` |

### 3.2 共享入参 `SkillSaveRequest`

增加字段：

```java
/** 数据集取数方式，见 DatasetFetchModeEnum；未传默认原接口 */
private Integer datasetFetchMode;
```

门户与管理端标准技能 **共用**（api-rest-conventions：分入口、不分模型）。

### 3.3 门户创建链路（必做）

涉及 `FunctionPortalCreateServiceImpl`：

| 步骤 | 改动 |
|------|------|
| 入参校验 | 可选：save 前校验 `datasetFetchMode ∈ {1,2}` |
| `buildDetail` | `detail.setDatasetFetchMode(DatasetFetchModeEnum.resolveCode(request.getDatasetFetchMode()))` |
| `getDetailByCode` | `vo.setDatasetFetchMode(detail.getDatasetFetchMode())` |
| `buildReqContent` | 写入 `dataset_fetch_mode`（snake_case，与 `FunctionSkillMetaInfo` 风格一致） |
| `persistPortalFunctionDetail` | 随 `FunctionDetail` 落库 |

**DataHub 英文名规则**：取数方式为 DataHub（`2`）时，保存前在 `english_name` 末尾追加 `-datahub`（已以 `-datahub` 结尾则不再追加，不区分大小写）；门户新建 LLM 生成、编辑、管理端标准 save 与兼容版 insert 均生效。

**skill-meta.json 示例片段**：

```json
{
  "code": "...",
  "dataset_fetch_mode": 1,
  "dataset_meta_list": [],
  "skill_meta_list": []
}
```

本期 `dataset_meta_list` **仍**通过 apiSet 拉取，不因 `dataset_fetch_mode=2` 改调 DataHub。

### 3.4 管理端标准技能链路

`ManageStandardSkillCreateServiceImpl#persistFunctionDetail`：读写 `datasetFetchMode`（与门户一致）。

`getDetailByCode` 经 `functionPortalCreateService.getDetailByCode` 已覆盖返回。

### 3.5 管理端兼容版链路

`FunctionDetailServiceImpl#insertFunction` / `updateFunction`：经 `FunctionDetailParam`（extends `FunctionDetail`）自动贯通；save 时同样校验 1/2。

列表/详情 VO（如 `FunctionDetailVo`、`selectPageList`）增加字段返回，便于后续管理端 UI 与排查。

### 3.6 缓存

- **不**写入 `function:skill_meta` 缓存内容与 cache key
- 主档写操作沿用现有 `evictFunctionDetailWriteCaches` / `clearCaches`

### 3.7 API 契约摘要

**门户 save** `POST /api/portal/v1/skill/create/saveAndUpdate`

| 字段 | 类型 | 必填 | 说明 |
|------|------|------|------|
| datasetFetchMode | Integer | 否 | 1 原接口 / 2 DataHub；默认 1 |

**门户 detail** `GET /api/portal/v1/skill/create/detail/{code}`：响应含 `datasetFetchMode`（缺省解析为 `1`）。

**门户 AI 大脑详情** `POST /api/portal/v1/skill/create/detail`（`AIBrainPortalFunctionDetailVo`）：响应含 `datasetFetchMode`。

**管理端标准 save/detail**：同上字段，路径 `/api/manage/v1/function/detail/standard/...`。

---

## 4. 前端设计（门户创建页）

### 4.1 页面范围

对应文档 [技能创建接口（通过提示词）.md](./技能创建接口（通过提示词）.md) 的**门户技能创建/编辑页**（数据集、Prompt、保存、试运行）。

实现仓库：**nxin-manage-back-ui**（与用户端创建页同构的 generation 模块，或独立门户创建路由）；若 AI 大脑独立前端另有创建页，按同一 API 字段对接。

### 4.2 UI 交互

在**数据集/资源绑定区域**（与 `resourceBindType`、数据集树同级）增加表单项：

| 标签 | 控件 | 选项 |
|------|------|------|
| 取数方式 | `el-radio-group` | 原接口（apiSet）= 1；DataHub = 2 |

- **默认值**：1（原接口）
- **编辑回显**：`GET detail` 的 `datasetFetchMode`，缺省展示为原接口
- **保存**：`POST saveAndUpdate` payload 增加 `datasetFetchMode`
- **提示文案**（建议）：「供大模型/Agent 取数时使用：原 apiSet 或 DataHub。本服务本期仅保存配置并写入 skill-meta，不在对话链路内切换取数。」

### 4.3 前端代码改动点（nxin-manage-back-ui）

| 路径 | 改动 |
|------|------|
| `src/api/digital/functionGeneration.ts` | 为 save/detail 入参补充 `datasetFetchMode` 类型（或独立 `SkillSaveRequest` 类型文件） |
| 常量 | 新增 `DATASET_FETCH_MODE`：`LEGACY=1`、`DATAHUB=2`（可放 `src/constants/function.ts` 或 generation 模块内） |
| 门户创建页 Vue | form 增加 `datasetFetchMode`；保存/详情读写；UI 单选 |
| `generation/index.vue` | 若该页走门户 `reqSkillCreateSave`，一并接入；若仍走 manage standard save，字段同样透传以保持主档一致 |

**本期不改**：`src/components/Function/DetailDialog`（管理端旧表单）。

### 4.4 类型示例

```typescript
export const DATASET_FETCH_MODE = {
  LEGACY: 1,
  DATAHUB: 2,
} as const

export type DatasetFetchMode = (typeof DATASET_FETCH_MODE)[keyof typeof DATASET_FETCH_MODE]
```

---

## 5. 测试要点

### 5.1 后端

- `DatasetFetchModeEnum.resolve`：null、1、2、99
- 门户 save 新建：未传 → 库中 1；传 2 → 库中 2
- 门户 save 更新：未传 → 保持原值；传 2 → 更新为 2
- `getDetailByCode` 返回与库一致
- `buildReqContent` 产出 JSON 含正确 `dataset_fetch_mode`
- 非法值 save → fail 文案正确

### 5.2 前端

- 新建默认选中「原接口」
- 选 DataHub 保存后刷新详情回显正确
- 保存请求 body 含 `datasetFetchMode`

---

## 6. 后续扩展（非本期）

1. **大模型/Agent 侧**：读取 `dataset_fetch_mode`（经 `FunctionSkillMetaInfo` 或 skill-meta）在**调用取数时**分支 apiSet / DataHub
2. **本服务（可选）**：若需在 save 阶段按 DataHub 拉元信息，再评估 `GET /datahub/datasets/{id}`；与 Agent 侧取数分支独立
3. **管理端 UI**：DetailDialog 增加同字段编辑
4. **同步**：UniSphere / 技能同步 payload 携带取数方式

---

## 7. 方案回顾（Brainstorming 结论）

曾评估三种存储方案，选定 **TINYINT + 枚举**（与 `create_mode`、`resource_bind_type` 一致），弃用 VARCHAR 与 `function_property` JSON 扩展。

---

## 8. 实施顺序建议

1. SQL + 枚举 + MyBatis + `FunctionDetail`
2. `SkillSaveRequest` + 门户/管理端 save & detail 贯通 + skill-meta.json
3. 门户创建页 UI（nxin-manage-back-ui）
4. 单测 + 联调（save → detail → skill-meta 内容抽检）
