# function_detail 数据归属、english_name 与双资源绑定 — 详细设计

**日期**：2026-06-09
**范围**：`function_detail`（产品「技能」）管理端创建/编辑/列表；`function_property` 标准流程 Markdown；`resource_bind_type=3` 放开；`nxin-manage-back-ui` 对应表单与列表。
**不在范围**：试运行面板、prompt `@` 引用与自动生成、三栏新页面（可二期）、`skill_detail`（工具）owner 字段、**标准流程自动生成的算法**（本期仅落库与编辑；生成规则二期）。
**状态**：已定案，供 AI / 研发按本文实现代码。
**增量 SQL**：
- [`docs/sql/sqlupdate/2026/2026-06-09-function-detail-owner-english-name.sql`](../../sql/sqlupdate/2026/2026-06-09-function-detail-owner-english-name.sql)（含 `function_detail` 与 `function_property.process_desc`，段内标注 `[2026-06-09]`）

---

## 1. 背景与目标

### 1.1 产品背景
管理端需支持「添加技能」能力：用户选择**数据归属**（个人/系统），填写英文名称与名称，绑定数据集与工具，配置 prompt。现有 `function_detail` 主档、工具/数据集绑定、prompt 等能力已具备，缺：
1. **数据归属**（个人 vs 系统）及列表/鉴权；
2. **英文名称**与**系统内部标识**分离（用户可跨用户复用英文名称，运行时仍用稳定 `code`）；
3. **工具 + 数据集同时绑定**（`resource_bind_type = 3` 当前管理端锁定）；
4. **技能标准流程**（Markdown）持久化到 `function_property`（与 prompt / instruction 区分，见 §2.4）。
### 1.2 技术目标
| 目标 | 说明 |
|------|------|
| 兼容存量 | 历史 `code` 不改写；LLM、调度、Redis、`digital_function.function_code` 等**继续只认 `code`** |
| 用户编码 | 原「技能 code」表单迁至 **`english_name`**，归属内唯一，不同用户可相同 |
| 系统标识 | **新建**技能时 **`code` 由后端 UUID 生成**；用户不可填 |
| 归属 | `owner_type` + `owner_id` 控制可见范围与查重作用域 |
### 1.3 术语对照
| 产品 | 代码实体 | 说明 |
|------|----------|------|
| 技能 | `function_detail` / Function | 本文主体 |
| 工具 | `skill_detail` / Skill | 本期不加 owner |
| 技能归属 | `function_category` / `categoryList` | **展示渠道**，与数据归属无关 |
| 数据归属 | `owner_type` + `owner_id` | **个人/系统**，本文新增 |
---

## 2. 数据模型
### 2.1 `function_detail` 新增/变更字段
| 列名 | Java 属性 | 类型 | 默认 | 说明 |
|------|-----------|------|------|------|
| `owner_type` | `ownerType` | `TINYINT NOT NULL` | `1` | `1`=系统级，`2`=用户级 |
| `owner_id` | `ownerId` | `BIGINT NOT NULL` | `0` | 系统级固定 `0`；用户级为 `boId` |
| `english_name` | `englishName` | `VARCHAR(100) NOT NULL` | `''` | 英文名称，用户填写；**禁止空串入库**（应用层） |
| `code` | `code` | 已有 | — | **全局唯一**；新建系统生成；存量不变 |
| `name` | `name` | 已有 | — | 展示名；唯一性改为归属内 |
### 2.2 索引变更
| 操作 | 索引名 | 列 |
|------|--------|-----|
| **保留** | `uni_code` | `(code)` |
| **删除** | `uni_name` | `(name)` |
| **新增** | `uni_owner_english_name` | `(owner_type, owner_id, english_name)` |
| **新增** | `uni_owner_name` | `(owner_type, owner_id, name)` |
| **新增** | `idx_owner_type_id` | `(owner_type, owner_id)` |
### 2.3 完整 DDL（实现须写入 sqlupdate）
```sql
ALTER TABLE `function_detail`
  ADD COLUMN `english_name` VARCHAR(100) NOT NULL DEFAULT '' COMMENT '英文名称（归属内唯一；用户填写）' AFTER `code`,
  ADD COLUMN `owner_type` TINYINT NOT NULL DEFAULT 1 COMMENT '数据归属类型：1-系统级 2-用户级' AFTER `resource_bind_type`,
  ADD COLUMN `owner_id` BIGINT NOT NULL DEFAULT 0 COMMENT '归属主体ID：系统级为0，用户级为boId' AFTER `owner_type`;
UPDATE `function_detail`
  SET `owner_type` = 1,
      `owner_id` = 0,
      `english_name` = `code`;
ALTER TABLE `function_detail`
  DROP INDEX `uni_name`;
ALTER TABLE `function_detail`
  ADD UNIQUE KEY `uni_owner_english_name` (`owner_type`, `owner_id`, `english_name`),
  ADD UNIQUE KEY `uni_owner_name` (`owner_type`, `owner_id`, `name`),
  ADD INDEX `idx_owner_type_id` (`owner_type`, `owner_id`);
```
**存量规则**：仅 `english_name = code` 回填；**不修改**已有 `code` 值。
### 2.4 `function_property` 新增：标准流程 Markdown
#### 2.4.1 字段定义
| 列名 | Java 属性 | 类型 | 默认 | 说明 |
|------|-----------|------|------|------|
| `process_desc` | `processDesc` | `TEXT NOT NULL` | `''` | 技能**标准流程**正文；**初期格式为 Markdown**；系统生成或用户编辑后保存 |
- 存 **MD 正文**，不是文件 URL；后续若改 OSS 存储须新字段。
- 存量默认为空串，**无需 UPDATE 迁移**。
#### 2.4.2 与现有文本字段区分
| 字段 | 表 | 用途 |
|------|-----|------|
| `prompt` | `function_detail` | LLM 执行提示语 |
| `instruction` | `function_detail` | Skill 操作说明（Markdown） |
| `introduce` | `function_property` | 技能广场「技能介绍」 |
| **`process_desc`** | **`function_property`** | **标准流程**（步骤、数据流、工具调用顺序等，Markdown） |
#### 2.4.3 DDL
```sql
ALTER TABLE `function_property`
  ADD COLUMN `process_desc` TEXT NOT NULL COMMENT '技能标准流程（Markdown 正文）' AFTER `introduce`;
```
#### 2.4.4 读写路径
- **实体**：`FunctionProperty.java` 增 `processDesc`。
- **入参**：`FunctionPropertyParam` 继承实体，无额外 Param 类。
- **持久化**：现有 `FunctionPropertyService.saveOrUpdateFunctionProperty` 随技能 insert/update 写入。
- **MyBatis**：`FunctionPropertyDao.xml` 全链路补列。
- **联查 VO**：`FunctionDetailDao.xml` 的 `VoResultMap` → `functionPropertyParam` 增映射；联查 SQL 的 SELECT 列表增加 `fp.process_desc`；`SquareDetailDao.xml` 若有 `functionPropertyParam` association 同步。
#### 2.4.5 API 透传
```json
{
  "functionPropertyParam": {
    "processDesc": "# 标准流程\n\n1. …"
  }
}
```
- **选填**；insert 默认 `''`；update 使用 `updateByPrimaryKeySelective` 时不传则不覆盖。
- 建议在 `ConstantsSystem` 增加 `FUNCTION_PROPERTY_PROCESS_DESC_MAX_LEN`（如 65535），超长拒绝。
#### 2.4.6 生成策略
| 阶段 | 行为 |
|------|------|
| **本期** | 管理端 Markdown 编辑器手工维护；字段可空内容 |
| **二期** | 按已绑数据集/工具自动生成 MD 写入（独立接口，本文不实现） |
**兼容**：旧前端不传该字段，库表默认 `''`，不影响现网。
#### 2.4.7 LLM meta（本期）
- **不写入** `FunctionSkillMetaInfo`；避免 meta 膨胀。后续按需只读接口或 meta 扩展。
#### 2.4.8 前端
- 类型：`functionPropertyParam.processDesc?: string`。
- UI：DetailDialog 新增 Tab「标准流程」，复用 `MdFormEditor`（同 `instruction` Tab）。
### 2.5 常量（`ConstantsSystem`）
在 `com.nxin.chatbot.common.constants.ConstantsSystem` 增加分区注释，例如：
```java
/** function_detail 数据归属：系统级 */
public static final int FUNCTION_OWNER_TYPE_SYSTEM = 1;
/** function_detail 数据归属：用户级 */
public static final int FUNCTION_OWNER_TYPE_USER = 2;
public static boolean isFunctionOwnerSystem(Integer ownerType) {
    return ownerType == null || ownerType == FUNCTION_OWNER_TYPE_SYSTEM;
}
/** function_property.process_desc 最大长度（与 TEXT 上限一致） */
public static final int FUNCTION_PROPERTY_PROCESS_DESC_MAX_LEN = 65535;
```
**禁止**新建仅含上述常量的独立类。
---

## 3. 字段语义与唯一性
### 3.1 三字段分工
```mermaid
flowchart LR
  UserInput[用户输入 englishName + name]
  Owner[ownerType ownerId]
  Gen[generateFunctionCode]
  CodeCol[code 全局唯一]
  EnglishNameCol[english_name 归属内唯一]
  UserInput --> EnglishNameCol
  Owner --> EnglishNameCol
  UserInput --> NameCol[name 归属内唯一]
  Gen --> CodeCol
  EnglishNameCol -.->|仅新建时| Gen
```
| 字段 | 唯一性 | 创建 | 更新 | 用户可见 |
|------|--------|------|------|----------|
| `code` | 全库 | 后端 `generateFunctionCode()` | **不可改** | 管理端可不展示 |
| `english_name` | `(owner_type, owner_id, english_name)` | 用户必填 | 可改（同 owner 内查重） | 是（原「技能 code」位） |
| `name` | `(owner_type, owner_id, name)` | 用户必填 | 可改 | 是 |
### 3.2 `generateFunctionCode()` 规范
- 实现：`UUID.randomUUID().toString().replace("-", "")`（32 位小写十六进制）。
- 写入前 `functionDetailDao.selectByCode(code)`；非 null 则重试（最多 3 次）。
- 失败返回：`SysResult.fail("系统繁忙，请重试")` 或等价文案。
- **禁止**用 `english_name` 直接当 `code`（避免与用户英文名称耦合及全局冲突）。
### 3.3 `owner` 写入规则
| 场景 | owner_type | owner_id | 校验 |
|------|------------|----------|------|
| 系统级技能 | `1` | `0` | 本期不做 owner 鉴权；`ownerId` 固定 `0` |
| 用户级技能 | `2` | `loginBoId` | **忽略前端传入的 ownerId**，强制设为当前登录 `boId`；鉴权后续迭代 |
前端可传 `ownerType`；`ownerId` 由后端写入，响应中可回显。
---

## 4. 业务规则
### 4.1 创建技能 `insertFunction`
**顺序（须有关键步骤注释）：**
1. 校验通道/数字人绑定（现有逻辑保留）。
2. 解析 `ownerType`（默认 `1`）；按 §3.3 设置 `ownerId`。
3. **兼容旧前端（可选，一个小版本内）**：若 `englishName` 为空且 `code` 非空，则 `englishName = code`（trim）。
4. 校验 `englishName` 非空、长度 ≤100、**不含中文**（与现网 code 规则一致，可抽同一正则）。
5. `selectByEnglishNameAndOwner(englishName, ownerType, ownerId)` → 存在则 `fail("英文名称不能重复")`。
6. `selectByNameAndOwner(name, ownerType, ownerId)` → 存在则 `fail("名称不能重复")`。
7. `code = generateFunctionCode()`；写入 `param`。
8. `resource_bind_type`：若 null 默认 `1`；允许 `1/2/3`（见 §4.5）。
9. 技能广场 category 校验（现有 `categoryListContainsFunctionSquare` 逻辑保留）。
10. `insertSelective` + category/property/relation 等现有后续步骤。
**禁止**：使用用户提交的 `code` 作为主键标识（除步骤 3 兼容外）。
### 4.2 更新技能 `updateFunction`
1. `selectByPrimaryKey(param.getId())` → 不存在则 `fail("该function不存在！")`。
2. **禁止更新 `code`**：`param.setCode(null)` 或在 XML 中不更新 code 列。
3. `englishName` / `name` 归属内查重（排除自身 `id`）。
4. `resource_bind_type` 校验（允许 3）。
5. 其余：category、property、homepage relation、缓存失效等**保持现有逻辑**，缓存键仍用 `existing.getCode()`。
**废弃**：通过 `selectByCode(param.getCode())` 定位更新主档。
### 4.3 删除 `deleteFunction(code)`
- **路径与参数不变**：`/{code}/delete`。
- 按 `selectByCode(code)` 查记录 → 现有删除逻辑（owner 鉴权本期不做）。
- 无需改为按 id 删除。
### 4.4 列表 `getManageFunctionDetailPageList`
**入参 `FunctionDetailParam` 新增可选：**
| 字段 | 类型 | 说明 |
|------|------|------|
| `ownerType` | Integer | 筛选 |
| `ownerId` | Long | 筛选（管理员可查指定用户；普通用户忽略入参 ownerId，强制本人） |
| `englishName` | String | 精确或模糊（与现网 `code` 筛选并列；建议 `english_name LIKE`） |
**出参列表项须含**：`englishName`、`ownerType`、`ownerId`、`code`（内部仍返回 code 供删除等）。
**列表可见性**：本期与现网一致（不按 owner 强制过滤）；`ownerType` / `ownerId` 仅作可选筛选条件。
### 4.5 `resource_bind_type`
| 值 | 含义 | 管理端 |
|----|------|--------|
| `1` | 仅工具 | 允许 |
| `2` | 仅数据集 | 允许 |
| `3` | 工具 + 数据集 | **本期放开** |
**后端：**
- `ResourceBindTypeEnum.isAllowedForManageSave()`：对 `BOTH_RESERVED(3)` 返回 `true`。
- `FunctionDetailServiceImpl.validateResourceBindTypeForUpdate`：允许写入 3。
- `FunctionSkillServiceImpl` 组装 meta 时已支持按 type 裁剪，**无需改 LLM 下发语义**。
**前端：**
- 移除 type=3 的 warning 锁定与 radio disabled。
- type=3 时「工具列表」「数据集列表」Tab **同时可用**。
### 4.6 鉴权（个人 vs 系统）— **本期暂不实现**
归属字段（`owner_type` / `owner_id`）本期**仅落库与列表展示/筛选**；按 owner 的创建/改/删鉴权、列表可见性强制过滤等**后续迭代**再补。实现时 `insert`/`update`/`delete` 等行为与现网一致，不因 owner 拦截。
<!-- 后续定案参考：
| 操作 | 系统级 owner | 用户级 owner |
|------|--------------|--------------|
| 创建系统级 | 管理员 | — |
| 创建用户级 | — | 登录用户 |
| 改/删系统级 | 管理员 | 拒绝 |
| 改/删用户级 | 管理员或本人 | 本人 |
-->
---

## 5. API 约定
前缀：`/api/manage/v1/function/detail`（[`FunctionDetailManageController`](../../../core/src/main/java/com/nxin/chatbot/digital/controller/function/FunctionDetailManageController.java)）。
### 5.1 创建 `POST /insert`
**Request Body（`FunctionDetailParam` 关键字段）：**
```json
{
  "ownerType": 2,
  "englishName": "report_gen",
  "name": "报告生成",
  "description": "...",
  "prompt": "...",
  "resourceBindType": 3,
  "categoryList": ["function_list"],
  "channelId": 1,
  "humanId": 0
}
```
**不要求**：`code`、`ownerId`（后端生成/填充）。
**Response**：`SysResult` 成功；data 可含新 `id`、`code`（可选，供调试）。
### 5.2 更新 `POST /update`
**必须带**：`id`。
**须带**：`englishName`、`name`、`ownerType`（本期不校验跨 owner 篡改）。
**勿依赖**：`code` 定位记录。
### 5.3 详情 `GET /{id}/info`
**Response data 增加**：`ownerType`、`ownerId`、`englishName`。
`code` 仍返回（前端删除用）。
### 5.4 删除 `POST /{code}/delete`
**不变**。路径参数仍为 **`code`**（系统标识，非 englishName）。
### 5.5 列表 `POST /pageList`
**Request 增加可选**：`ownerType`、`ownerId`、`englishName`（或 keyword 搜 englishName+name）。
**Response list item 增加**：`englishName`、`ownerType`、`ownerId`。
---

## 6. 持久层设计
### 6.1 Dao 新增方法
```java
FunctionDetail selectByEnglishNameAndOwner(
    @Param("englishName") String englishName,
    @Param("ownerType") Integer ownerType,
    @Param("ownerId") Long ownerId);
FunctionDetail selectByNameAndOwner(
    @Param("name") String name,
    @Param("ownerType") Integer ownerType,
    @Param("ownerId") Long ownerId);
```
### 6.2 `FunctionDetailDao.xml` 修改点
| 片段 | 改动 |
|------|------|
| `BaseResultMap` | 增加 `owner_type`、`owner_id`、`english_name` |
| `Base_Column_List` | 同上 |
| `insert` / `insertSelective` | 三列 |
| `updateByPrimaryKeySelective` | 三列；**不要**在 update 中开放改 `code` |
| `Page_Condition_Sql` | `ownerType`、`ownerId`、`englishName` 条件 |
| 新增两个 `select` | 见 §6.1 |
### 6.3 保持不变的 Dao 方法
- `selectByCode(String code)` — SQL 仍 `WHERE code = #{code}`。
- `deleteByCode` — 仍按 code 删（若仍在使用）。
---

## 7. 兼容边界（实现时禁止破坏）
以下模块 **不要** 改为按 `english_name` 或 `owner` 查询：
| 模块 | 引用方式 |
|------|----------|
| `LLMChannelFactory` | `functionDetailService.selectByCode(functionCode)` |
| `ScheduleTaskServiceImpl` / `AgentTaskHandler` | `skillId` 存 **code** |
| `RedisConstants.getFunctionByCodeKey(code)` | 键仅含 code |
| `DigitalFunctionDao.xml` | `function_code = fd.code` |
| `KimiServiceImpl` 等 | `functionWorking.getCode()` |
| 管理端 `reqDelFunction(code)` | URL 路径 code |
**存量数据**：迁移后 `english_name === 原 code`，用户感知「编码」不变；新建技能 `code` 为 UUID，用户只见 `englishName`。
---

## 8. 前端设计（nxin-manage-back-ui）
### 8.1 类型 `src/api/digital/type/function.ts`
```typescript
export interface FunctionDetailRow {
  id: number
  code: string           // 系统标识，删除用
  englishName: string      // 展示与编辑
  ownerType: number      // 1 | 2
  ownerId?: number
  name: string
  // ...existing
}
```
### 8.2 `Function/DetailDialog/index.vue`
| 项 | 现网 | 目标 |
|----|------|------|
| 表单项 | `技能code` / `detailForm.code` | **`英文名称` / `detailForm.englishName`** |
| 校验 | `functionRules.code` | `functionRules.englishName`（required + validateContainChinese） |
| 新建 reset | `detailForm.code = undefined` | `detailForm.englishName = undefined` |
| 编辑加载 | 展示 code | 展示 **englishName**；code 可 hidden 字段保留供删除 |
| submit insert/update | 传 `code` | 传 **`englishName`、`ownerType`**；不传 code |
**新增表单项**：「数据归属」`el-select`：`1` 系统 / `2` 个人（本期不做管理员限制，均可选）。
**UI 文案**：现有「技能归属」= `categoryList`，**不要**与「数据归属」混用标签。
### 8.3 `views/digital/function/index.vue`
- 列表列：增加「数据归属」「英文名称」(`englishName`)。
- 筛选：ownerType、englishName（可选）。
- 删除：`reqDelFunction(row.code)` **不变**。
### 8.4 `resource_bind_type`
- 去掉 type=3 禁止切换的 alert 与 disabled。
- `functionSkill.vue` + `functionDatasetBinding.vue`：type=3 时均展示。
### 8.5 标准流程 `processDesc`
- 在 `functionPropertyParam` 上增字段；submit 时随 `insert`/`update` 提交。
- DetailDialog 新增 Tab **「标准流程」**，绑定 `detailForm.functionPropertyParam.processDesc`，编辑器复用 `MdFormEditor`（参考「Skill说明」`instruction` Tab）。
- 列表页**不必**展示全文；详情/编辑即可。
---

## 9. 实现文件清单（AI 代码生成检查表）
### 9.1 后端必改
- [ ] `core/.../domain/function/FunctionDetail.java`
- [ ] `core/.../domain/function/FunctionProperty.java` — **`processDesc`**
- [ ] `core/.../domain/param/FunctionDetailParam.java`
- [ ] `core/.../dao/FunctionDetailDao.java`
- [ ] `core/.../dao/FunctionPropertyDao.java`（随 XML 即可，接口无新方法）
- [ ] `core/.../resources/sqlmap/digital/FunctionDetailDao.xml`
- [ ] `core/.../resources/sqlmap/digital/FunctionPropertyDao.xml`
- [ ] `core/.../resources/sqlmap/digital/SquareDetailDao.xml`（联查 fp 列，按需）
- [ ] `core/.../common/constants/ConstantsSystem.java`
- [ ] `core/.../service/impl/function/FunctionDetailServiceImpl.java`
- [ ] `core/.../service/impl/function/FunctionPropertyServiceImpl.java`（长度校验，若有）
- [ ] `core/.../enums/ResourceBindTypeEnum.java`
- [ ] `docs/sql/sqlupdate/2026/2026-06-09-function-detail-owner-english-name.sql`（含 process_desc）
### 9.2 后端按需
- [ ] `FunctionDetailManageController.java`（若需在 Controller 层补 owner 参数日志）
- [ ] `FunctionSkillManageController` / `FunctionExternalBindingManageController`（绑资源；owner 鉴权后续迭代）
- [ ] `FunctionDetailVo`（若列表 VO 与实体分离）
### 9.3 前端必改
- [ ] `src/api/digital/type/function.ts`
- [ ] `src/components/Function/DetailDialog/index.vue` — 含 **标准流程** Tab（`processDesc`）
- [ ] `src/views/digital/function/index.vue`
### 9.4 前端按需
- [ ] `src/hooks/function/useFunctionOptions.ts`（归属下拉）
- [ ] `src/api/digital/function.ts`（类型导出）
### 9.5 明确不改
- [ ] `selectByCode` 及 LLM/Schedule/Redis/DigitalFunction 调用链
- [ ] `DELETE .../{code}/delete` 路径
---

## 10. 验收标准
| # | 用例 | 预期 |
|---|------|------|
| 1 | 迁移后任意存量行 | `english_name = code`，`owner_type=1`，`owner_id=0` |
| 2 | 新建用户技能，englishName=`report_gen` | 成功；`code` 为 32 位 UUID 串；同用户重复 englishName 失败 |
| 3 | 用户 A/B 均 englishName=`report_gen` | 均成功；`code` 不同 |
| 4 | 更新技能改 englishName | 成功；`code` 不变 |
| 5 | 按 code 调 LLM/调度（存量 code） | 行为与迁移前一致 |
| 6 | 删除 `/{code}/delete` | 成功 |
| 7 | resource_bind_type=3 | 工具与数据集绑定均可用 |
| 8 | insert 仅传 code 不传 englishName（旧前端） | 兼容成功（englishName=code） |
| 9 | 保存 processDesc 后 detail 回读 | 内容与入库一致；超长拒绝 |
| 10 | 不传 processDesc 的旧前端 update | 不覆盖已有流程内容 |
---

## 11. 二期（本文不实现）
- **按 owner 的鉴权与列表可见性强制过滤**（§4.6 定案后实现）。
- 三栏「添加技能」独立页（左资源 / 中 prompt）。
- 未保存前绑定资源（草稿 functionId）。
- prompt 选择资源自动生成、`@` 引用。
- **根据资源自动生成 `process_desc`**。
- 试运行面板。
- `skill_detail` 增加 owner，工具侧「个人/系统」标签。
- 门户 API 按 owner 过滤个人技能。
---

## 12. 修订记录
| 日期 | 说明 |
|------|------|
| 2026-06-09 | 初稿：owner + english_name + code 系统生成 + type=3 + 兼容边界 |
| 2026-06-09 | 修订：english_name 100；鉴权本期不做；SQL 与 process_desc 脚本拆分 |
