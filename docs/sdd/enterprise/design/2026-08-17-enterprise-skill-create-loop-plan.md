# 企业级技能创建闭环 · 实施计划

> **For agentic workers:** 按任务顺序落地；每任务先写/改测试再改实现。提交仅在用户明确要求时执行。

**Goal:** 爱思技能页只创建 `ownerType=3` 企业技能（压缩包导入 + 选工具），发布后只能绑本企业数字人，对话下发不走权限中心。

**Architecture:** 企业门面 `/api/ent/v1/skill/standard/*` 包装管理端 `ManageStandardSkillCreateService`，强制归属与 org 字段；管理端/门户 `resolveOwnerType` 仍只认 1/2。绑人校验放在 `EnterpriseHumanController`，不改管理端绑人语义。运行时继续用现网 `mergeAssociateHumanBoundSkillIds`。

**Tech Stack:** JDK 21、Spring Boot 3.5.9、MyBatis、Vue 3 + TypeScript、JUnit 5。

**依据:** [设计（已拍板）](./2026-08-17-enterprise-skill-create-loop-design.md)

**不做:** 门户广场/UniSphere、绑平台系统技能、平台工具、DataHub、试跑面板、管理端新建 ownerType=3、企业新增数字人。

---

## 文件地图

| 仓库 | 路径 | 动作 |
| ---- | ---- | ---- |
| agenticorcha-console-service | `core/src/main/java/com/nxin/chatbot/common/constants/ConstantsSystem.java` | 加 `FUNCTION_OWNER_TYPE_ENTERPRISE=3` 与 helper |
| agenticorcha-console-service | `core/src/main/java/com/nxin/chatbot/digital/support/GeneralSkillsMetaMergeRules.java` | 优先级 2 > 3 > 1 |
| agenticorcha-console-service | `core/src/main/java/com/nxin/chatbot/digital/domain/function/SkillSaveRequest.java` | 注释；企业门面写入 `enterpriseId`/`groupOrgId` |
| agenticorcha-console-service | `core/src/main/java/com/nxin/chatbot/digital/service/function/ManageStandardSkillCreateService.java` | 新增 `saveOrUpdateForEnterprise` |
| agenticorcha-console-service | `core/src/main/java/com/nxin/chatbot/digital/service/impl/function/ManageStandardSkillCreateServiceImpl.java` | 企业保存：强制 3 + org；工具 `assertToolOwned` |
| agenticorcha-console-service | `core/src/main/java/com/nxin/chatbot/enterprise/controller/EnterpriseSkillController.java` | list 强制 ownerType=3；standard save/detail/publish |
| agenticorcha-console-service | `core/src/main/java/com/nxin/chatbot/enterprise/param/EnterpriseBindSkillParam.java` | 新建：绑人入参 `id`/`functionId` |
| agenticorcha-console-service | `core/src/main/java/com/nxin/chatbot/enterprise/controller/EnterpriseHumanController.java` | 绑人：归属 + 企业级 + 已发布 |
| agenticorcha-console-service | `docs/sql/sqlupdate/2026/2026-08-17-function-detail-owner-type-enterprise.sql` | 列注释 |
| agenticorcha-console-service | `core/src/test/java/com/nxin/chatbot/digital/support/GeneralSkillsMetaMergeRulesTest.java` | 新建 |
| agenticorcha-console-service | `core/src/main/java/com/nxin/chatbot/llm/openclaw/service/impl/OpenClawSkillDeployServiceImpl.java` | deploy merge 绑人技能 |
| agenticorcha-console-service | `core/src/main/java/com/nxin/chatbot/conversation/controller/ConversationChatChannelController.java` | Webhook 回填 enterpriseId |
| agenticorcha-console-service | `core/src/main/java/com/nxin/chatbot/enterprise/support/EnterpriseSkillMetaProxySupport.java` | 企业技能强制 proxy_url |
| nxin-manage-back-ui | `src/api/aisi/skill.ts` | standard save/detail/publish |
| nxin-manage-back-ui | `src/router/index.ts` | `/aisi/skill/create`、`/aisi/skill/edit` |
| nxin-manage-back-ui | `src/views/aisi/skill/edit.vue` | 创建/编辑全流程页 |
| nxin-manage-back-ui | `src/views/aisi/skill/index.vue` | 新增跳转；去抽屉新建 |
| nxin-manage-back-ui | `src/views/aisi/tool/index.vue` | 请求/输出参数；contentType 枚举；去掉 API 的 strategyContent |
| nxin-manage-back-ui | `src/views/aisi/human/detail.vue` | 候选已发布；绑人传 `id` |

---

### Task 1: ownerType=3 常量与同名消解

**Files:**
- Modify: `core/src/main/java/com/nxin/chatbot/common/constants/ConstantsSystem.java`
- Modify: `core/src/main/java/com/nxin/chatbot/digital/support/GeneralSkillsMetaMergeRules.java`
- Create: `core/src/test/java/com/nxin/chatbot/digital/support/GeneralSkillsMetaMergeRulesTest.java`
- Create: `docs/sql/sqlupdate/2026/2026-08-17-function-detail-owner-type-enterprise.sql`

- [ ] **Step 1: 写消解单测（先红）**

`GeneralSkillsMetaMergeRulesTest`：构造三条同 `skillEnglishName`、不同 `ownerType` 的 `FunctionSkillMetaInfo`（2 / 3 / 1），断言 `resolveByEnglishName` 只留 `ownerType=2`。再测仅 3 与 1 时留 3。

```java
@Test
void keepsUserOverEnterpriseOverSystem() {
    FunctionSkillMetaInfo user = meta(10L, "weather", ConstantsSystem.FUNCTION_OWNER_TYPE_USER);
    FunctionSkillMetaInfo ent = meta(20L, "weather", ConstantsSystem.FUNCTION_OWNER_TYPE_ENTERPRISE);
    FunctionSkillMetaInfo sys = meta(30L, "weather", ConstantsSystem.FUNCTION_OWNER_TYPE_SYSTEM);
    List<FunctionSkillMetaInfo> out = GeneralSkillsMetaMergeRules.resolveByEnglishName(List.of(sys, ent, user));
    Assertions.assertEquals(1, out.size());
    Assertions.assertEquals(10L, out.get(0).getFunctionId());
}

@Test
void keepsEnterpriseOverSystem() {
    FunctionSkillMetaInfo ent = meta(20L, "weather", ConstantsSystem.FUNCTION_OWNER_TYPE_ENTERPRISE);
    FunctionSkillMetaInfo sys = meta(30L, "weather", ConstantsSystem.FUNCTION_OWNER_TYPE_SYSTEM);
    List<FunctionSkillMetaInfo> out = GeneralSkillsMetaMergeRules.resolveByEnglishName(List.of(sys, ent));
    Assertions.assertEquals(20L, out.get(0).getFunctionId());
}
```

`meta(...)` 设置 `functionId`、`skillEnglishName`、`ownerType`。

- [ ] **Step 2: 跑测确认失败**

```bash
./gradlew :core:test --tests com.nxin.chatbot.digital.support.GeneralSkillsMetaMergeRulesTest
```

Expected: 编译失败（无 `FUNCTION_OWNER_TYPE_ENTERPRISE`）或断言失败（3 未进优先级，输给 1）。

- [ ] **Step 3: 常量与 helper**

在 `ConstantsSystem` 归属段追加：

```java
/** function_detail 数据归属：企业级（租户资产，owner_id=enterpriseId） */
public static final int FUNCTION_OWNER_TYPE_ENTERPRISE = 3;

public static boolean isFunctionOwnerEnterprise(Integer ownerType) {
    return ownerType != null && ownerType == FUNCTION_OWNER_TYPE_ENTERPRISE;
}

/** 管理端 / 门户创建允许的归属：仅系统、个人 */
public static boolean isManageOrPortalOwnerType(Integer ownerType) {
    return ownerType != null
        && (ownerType == FUNCTION_OWNER_TYPE_SYSTEM || ownerType == FUNCTION_OWNER_TYPE_USER);
}

public static String resolveEnterpriseOwnerId(Long enterpriseId) {
    return enterpriseId == null ? null : String.valueOf(enterpriseId);
}
```

`isFunctionOwnerSystem` **保持** `null || == 1`，不要把 3 当系统（沙箱 tar 走用户路径，`ownerId=enterpriseId`）。

- [ ] **Step 4: 改优先级列表**

```java
private static final List<Integer> OWNER_TYPE_KEEP_PRIORITY = List.of(
    ConstantsSystem.FUNCTION_OWNER_TYPE_USER,
    ConstantsSystem.FUNCTION_OWNER_TYPE_ENTERPRISE,
    ConstantsSystem.FUNCTION_OWNER_TYPE_SYSTEM
);
```

- [ ] **Step 5: 列注释 SQL（不改类型）**

```sql
-- 2026-08-17 function_detail.owner_type 增加企业级=3
-- 设计：docs/sdd/enterprise/design/2026-08-17-enterprise-skill-create-loop-design.md
ALTER TABLE `function_detail`
  MODIFY COLUMN `owner_type` TINYINT DEFAULT 1
    COMMENT '数据归属：1系统 2个人 3企业';
```

若现网列定义与 TINYINT 不一致，以 `SHOW CREATE TABLE` 为准只改 COMMENT。

- [ ] **Step 6: 再跑 Task 1 单测，应通过**

---

### Task 2: 管理端标准创建增加企业入口

**Files:**
- Modify: `SkillSaveRequest.java`（`ownerType` 注释改为 1/2/3；已有 `enterpriseId` 则复用，否则在请求上设企业门面写入的 org 字段——`FunctionDetail` 已有字段，保存时从 request 拷到 detail）
- Modify: `ManageStandardSkillCreateService.java`
- Modify: `ManageStandardSkillCreateServiceImpl.java`
- Modify: `FunctionPortalCreateServiceImpl.resolveOwnerType` / `FunctionDetailServiceImpl.applyOwnerFieldsForSave`：继续 `!isManageOrPortalOwnerType` 则拒绝（3 不可从门户/旧 insert 创建）

- [ ] **Step 1: 接口**

```java
/**
 * 企业端标准技能保存：忽略入参 ownerType/ownerId/enterpriseId；
 * 强制 ownerType=3、ownerId=enterpriseId、org 字段、datasetFetchMode=LEGACY。
 * 不校验 Apollo 系统技能名单，不注册 UniSphere。
 */
SysResult<?> saveOrUpdateForEnterprise(SkillSaveRequest request, Long boId,
    Long enterpriseId, Long groupOrgId);
```

- [ ] **Step 2: 实现要点（Impl）**

`saveOrUpdateForEnterprise`：

1. `enterpriseId == null || enterpriseId <= 0` → fail「企业上下文无效」
2. 若 `request.getToolIds()` 非空：对每个 id 调 `EnterpriseBindingScopeSupport.assertToolOwned`（注入该 Support）
3. `request.setDatasetFetchMode(DatasetFetchModeEnum.LEGACY.getCode())`
4. `request.setOwnerType(ConstantsSystem.FUNCTION_OWNER_TYPE_ENTERPRISE)`（仅作审计；真正归属由下一步强制）
5. 调用抽取出的 `saveOrUpdateInternal(request, boId, cookieHeader, OwnerMode.ENTERPRISE, enterpriseId, groupOrgId)`

将现 `saveOrUpdate` 改为 `OwnerMode.MANAGE`：仍 `resolveOwnerType`（只 1/2）+ `assertManageOwnerCreateAllowed`。

`OwnerMode.ENTERPRISE` 新建分支：

```java
ownerType = ConstantsSystem.FUNCTION_OWNER_TYPE_ENTERPRISE;
ownerId = ConstantsSystem.resolveEnterpriseOwnerId(enterpriseId);
// 不调用 assertManageOwnerCreateAllowed
```

编辑分支：若 `existing.ownerType` 不是 3，或 `existing.enterpriseId` 不等于当前企业 → fail「只能编辑本企业技能」。

`persistFunctionDetail` 新建时：

```java
if (enterpriseId != null) {
    detail.setEnterpriseId(enterpriseId);
    detail.setGroupOrgId(groupOrgId != null ? groupOrgId : 0L);
}
```

`insertSelective` 已映射 `enterprise_id` / `group_org_id`。

管理端 `saveOrUpdate` 不要设这两个字段（保持 0 默认）。

- [ ] **Step 3: 管理端/门户拒绝 3**

`resolveOwnerType` 改为：

```java
if (!ConstantsSystem.isManageOrPortalOwnerType(ownerType)) {
    throw new RuntimeException("数据归属类型无效");
}
```

`applyOwnerFieldsForSave` 同样只允许 1/2。

- [ ] **Step 4: 编译**

```bash
./gradlew :core:compileJava
```

Expected: SUCCESS

---

### Task 3: 企业技能 API 门面

**Files:**
- Modify: `EnterpriseSkillController.java`

- [ ] **Step 1: list 强制企业级**

`pageList` 在 set org 之后：

```java
param.setOwnerType(ConstantsSystem.FUNCTION_OWNER_TYPE_ENTERPRISE);
```

`FunctionDetailParam` 继承 `FunctionDetail`，`Page_Condition_Sql` 已有 `owner_type` 条件（见 `FunctionDetailDao.xml` 约 104 行）。

- [ ] **Step 2: 三个新接口**

均：`requireOrgContext` + `requireLoginBoId` + `requirePermi(..., PERM_SKILL)`。

| 方法 | 路径 | 行为 |
| ---- | ---- | ---- |
| POST | `standard/saveAndUpdate` | `manageStandardSkillCreateService.saveOrUpdateForEnterprise(body, boId, org.enterpriseId(), org.groupId())` |
| GET | `standard/detail/{code}` | `assertSkillOwnedByCode` 后 `getDetailByCode`；再校验 `ownerType==3` |
| POST | `standard/publish` | body `code`；`assertSkillOwnedByCode`；ownerType==3；再 `functionPortalCreateService.publishSkill(code, boId, param)` |

`info` 已有，编辑页优先用 `standard/detail`（含 `processDesc`、`toolIds`、`instruction`、`createMode`）。

旧 `insert` 保留但爱思前端不再调用。

- [ ] **Step 3: 注入**

Controller 增加 `@Resource ManageStandardSkillCreateService`、`FunctionPortalCreateService`。

---

### Task 4: 绑数字人：归属 + 企业级 + 已发布 + id 归一

**Files:**
- Create: `core/src/main/java/com/nxin/chatbot/enterprise/param/EnterpriseBindSkillParam.java`
- Modify: `EnterpriseHumanController.java`
- Modify: `core/src/test/java/com/nxin/chatbot/enterprise/support/EnterpriseBindingScopeSupportTest.java` 或新建 `EnterpriseBindSkillRuleTest`

`DigitalFunction.id` 是绑定表主键。新增请求里前端曾传 `functionId`，后端却读 `id`。企业绑人改用独立入参，避免污染绑定实体。

```java
@Data
public class EnterpriseBindSkillParam {
    /** function_detail.id */
    private Long id;
    /** 兼容爱思旧字段 */
    private Long functionId;
    private String functionCode;
}
```

- [ ] **Step 1: 解析主键**

```java
public Long resolveFunctionDetailId() {
    if (id != null && id > 0) {
        return id;
    }
    if (functionId != null && functionId > 0) {
        return functionId;
    }
    return null;
}
```

- [ ] **Step 2: `skillAdd` 改为接收 `EnterpriseBindSkillParam`**

```java
Long skillPk = body.resolveFunctionDetailId();
FunctionDetail skill = bindingScopeSupport.assertSkillOwned(skillPk, org);
if (!ConstantsSystem.isFunctionOwnerEnterprise(skill.getOwnerType())) {
    return SysResult.fail("只能绑定本企业技能");
}
if (!FunctionDetailStateEnum.PUBLISHED.matches(skill.getState())) {
    return SysResult.fail("未发布技能不能绑定");
}
DigitalFunction digitalFunction = new DigitalFunction();
digitalFunction.setHumanId(humanId);
digitalFunction.setId(skill.getId()); // addHumanFunction 用 id 查 function_detail
digitalFunction.setCreateBy(boId);
digitalFunction.setUpdateBy(boId);
return digitalFunctionService.addHumanFunction(digitalFunction);
```

先 `assertHumanOwned(humanId, org)`。

- [ ] **Step 3: 单测（纯规则，不必起 Spring）**

覆盖：`functionId` 回填；`ownerType!=3` 拒绝文案；`state!=1` 拒绝。规则可抽 `EnterpriseSkillBindSupport.assertBindable(FunctionDetail)` 便于测：

```java
public static String rejectReason(FunctionDetail skill) {
    if (skill == null) {
        return "技能不存在";
    }
    if (!ConstantsSystem.isFunctionOwnerEnterprise(skill.getOwnerType())) {
        return "只能绑定本企业技能";
    }
    if (!FunctionDetailStateEnum.PUBLISHED.matches(skill.getState())) {
        return "未发布技能不能绑定";
    }
    return null;
}
```

跨企业仍由 `assertSkillOwned` 抛 `EnterpriseForbiddenException`（已有单测）。

- [ ] **Step 4: `./gradlew :core:test --tests com.nxin.chatbot.enterprise.support.EnterpriseSkillBindSupportTest`**

Expected: PASS

---

### Task 5: 后端回归编译

- [ ] **Step 1:**

```bash
./gradlew :core:test --tests com.nxin.chatbot.digital.support.GeneralSkillsMetaMergeRulesTest --tests com.nxin.chatbot.enterprise.support.EnterpriseSkillBindSupportTest --tests com.nxin.chatbot.enterprise.support.EnterpriseBindingScopeSupportTest
./gradlew :core:compileJava
```

Expected: BUILD SUCCESS

---

### Task 6: 爱思 API 与路由

**Files:**
- Modify: `e:\workfront\nxin-manage-back-ui\src\api\aisi\skill.ts`
- Modify: `e:\workfront\nxin-manage-back-ui\src\router\index.ts`

- [ ] **Step 1: API**

```ts
export function saveEntStandardSkill(data: Record<string, unknown>) {
  return request({ url: '/api/ent/v1/skill/standard/saveAndUpdate', method: 'post', data })
}

export function getEntStandardSkillDetail(code: string) {
  return request({
    url: `/api/ent/v1/skill/standard/detail/${encodeURIComponent(code)}`,
    method: 'get'
  })
}

export function publishEntStandardSkill(data: { code: string }) {
  return request({ url: '/api/ent/v1/skill/standard/publish', method: 'post', data })
}
```

`insertEntSkill` 可留着但页面不再引用。

- [ ] **Step 2: 隐藏子路由（与 `human/detail` 同级）**

```ts
{
  path: 'skill/create',
  component: () => import('@/views/aisi/skill/edit.vue'),
  name: 'AisiSkillCreate',
  meta: { title: '创建技能', activeMenu: '/aisi/skill', noCache: true }
},
{
  path: 'skill/edit',
  component: () => import('@/views/aisi/skill/edit.vue'),
  name: 'AisiSkillEdit',
  meta: { title: '编辑技能', activeMenu: '/aisi/skill', noCache: true }
}
```

编辑用 query `?code=`，与管理端 generation 一致，避免动态菜单抢 path。

---

### Task 7: 创建/编辑全流程页

**Files:**
- Create: `e:\workfront\nxin-manage-back-ui\src\views\aisi\skill\edit.vue`

原则：产品化精简，**不要**整页复制 `function/generation/index.vue`。可复用：

- `FileEditorPanel`：`@/views/digital/function/generation/components/FileEditorPanel.vue`（zip/tar → Base64 tar）
- 工具列表：`getEntToolPageList`（`@/api/aisi/tool`），自写多选表格/穿梭，**不要**用管理端 `ToolPickerPanel`（它打门户/管理工具树）

页面结构：

1. `AisiPageHead`：创建「创建技能」/ 编辑「编辑技能」；`desc`：`创建本企业技能，绑定到数字人后即可调用`
2. 创建方式 Radio：`导入压缩包` / `选工具创建`；有 `code` 后 disabled
3. 名称、介绍必填；**无归属下拉、无 DataHub、无 UniSphere、无试跑**
4. 导入：挂 `FileEditorPanel`，保存时取其 `base64` 作为 `processDesc`
5. 工具：多选本企业工具 + `el-input` textarea `instruction`
6. 按钮：保存、发布（无 code 时发布 disabled）

保存 payload（不要传 `ownerType`）：

```ts
{
  code: form.code || undefined,
  name,
  description,
  instruction,          // 工具模式
  toolIds,              // 工具模式
  processDesc,          // 导入模式 Base64 tar
  categoryList: ['ai_brain'] // 与管理端新建默认一致；可省略由后端默认
}
```

校验：

- 导入新建：必须有 `processDesc`
- 工具新建：`toolIds.length >= 1` 且 `instruction` 非空
- 发布：先确保已保存出 `code`，再 `publishEntStandardSkill({ code })`

回显：`route.query.code` → `getEntStandardSkillDetail`；`createMode===1` 切工具，`===2` 切导入。

- [ ] **Step 1: 落地 `edit.vue` 可保存导入与工具两种路径**
- [ ] **Step 2: 发布按钮按详情 `showPublish` 或 `createState===4`（CREATION_COMPLETE）启用**；生成中禁用并提示「技能生成中」

---

### Task 8: 列表页与数字人绑定

**Files:**
- Modify: `src/views/aisi/skill/index.vue`
- Modify: `src/views/aisi/human/detail.vue`

- [ ] **Step 1: 列表**

- 「新增」`router.push('/aisi/skill/create')`
- 「编辑」`router.push({ path: '/aisi/skill/edit', query: { code: row.code } })`
- 删除抽屉新建；启停/删除保留
- 增加「状态」列展示：已发布 / 开发中 / 草稿（用 `state`：1 已发布，2 开发中，3 创建中，0 下线）

- [ ] **Step 2: 数字人技能 Tab**

`loadSkills` 候选：

```ts
getEntSkillPageList({ pageNum: 1, pageSize: 200, state: 1 })
```

若后端 `Page_Condition_Sql` 已支持 `state`，只出已发布。前端再过滤 `row.state === 1` 兜底。

绑定：

```ts
await addEntHumanSkill(humanId.value, { id: skill.id })
```

下拉 options 用 `id` 而非仅 code；无 `id` 的项不展示。

---

### Task 10: 爱思工具页对齐 Proxy 契约（S-13～S-16）

**Files:**
- Modify: `e:\workfront\nxin-manage-back-ui\src\views\aisi\tool\index.vue`
- Modify: `core\src\main\java\com\nxin\chatbot\digital\service\impl\SkillDetailServiceImpl.java`（`insertSkill`：`skillProperty == null` 时 `new SkillProperty()`）

对照管理端 `src/components/Skill/DetailDialog/index.vue` 请求参数表，**精简移植**，不要整页复制运营弹窗。

- [ ] **Step 1: contentType**

```ts
<el-option label="application/json" :value="1" />
<el-option label="x-www-form-urlencoded" :value="2" />
```

表单默认 `contentType: 1`。与 `SkillsContentTypeEnum`、`ToolProxyExecutor.shouldPostAsForm`（`==2` 为 form）一致。

- [ ] **Step 2: 去掉 API 工具的「代理认证」**

`type=2` 不展示、不提交 `strategyContent`。文案说明：身份由请求参数 `fromToken` 注入，经 Tool Proxy 代发。

- [ ] **Step 3: 请求参数 + 输出参数**

保存 payload 增加：

```ts
inParametersList: [
  {
    name: 'boId',
    type: 'String',
    location: 'body',
    required: true,
    fromToken: true,
    tokenField: 'userId'
  }
  // 另须至少一行业务参数，及 outParametersList 非空（后端 verifySkillParam）
],
outParametersList: [ /* 至少一条有效输出 */ ]
```

表格列（最低集）：name、location、required、fromToken、tokenField、default。  
`fromToken && required` 时禁用 default（与管理端一致）。

- [ ] **Step 4: 后端空指针**

`insertSkill` / `updateSkill` 在 `getSkillProperty()==null` 时 `setSkillProperty(new SkillProperty())`，避免企业精简 payload NPE。

- [ ] **Step 5: 选工具创建过滤**

`edit.vue` 工具候选：无 `code`、或 `inParameters`/`inParametersList` 为空的项禁用并提示「请先在工具页配置请求参数」。

---

### Task 11: OpenClaw merge 绑人 + 企业技能强制 Proxy + Webhook 回填 enterpriseId

**Files:**
- Modify: `OpenClawSkillDeployService` / `Impl` / `TriggerSupport` / `OpenClawChannel` / `OpenClawCallbackServiceImpl`
- Modify: `ConversationChatChannelController` + `WebhookEnterpriseIdFillSupport`
- Modify: `FunctionSkillServiceImpl.listPublishedGeneralSkillsMetaInfo` + `EnterpriseSkillMetaProxySupport`

- [x] **Step 1:** `syncForUserAsync` 增加 `humanId`；`buildDesiredSkills` 在空集判断前 `mergeAssociateHumanBoundSkillIds`
- [x] **Step 2:** CHAT_MESSAGE / POT_FIRST_READY 传入数字人 id
- [x] **Step 3:** type=3 且 Webhook 缺 enterpriseId 时用 `digital_human.enterprise_id` 回填后再签发 toolToken
- [x] **Step 4:** ownerType=3 的 general_skills meta 用 `proxy_url` 覆盖 `url`

---

### Task 9: 对照验收与文档

- [ ] **Step 1: 对照设计 §8 十条验收，缺口补测或注释**
- [ ] **Step 2: 将进度表「企业级技能创建闭环」改为进行中/已完成**
- [ ] **Step 3: 用户要求时再 commit；后端/前端分仓库提交**

建议提交说明：

```
feat(enterprise): 企业级技能 ownerType=3 创建与绑人闭环

爱思仅创建企业技能（导入包/选工具），发布后绑定本企业数字人，不走权限中心。
```

---

## 实施顺序

```text
Task 1 常量/消解
  → Task 2 企业 save 入口
  → Task 3 企业 API
  → Task 4 绑人
  → Task 5 编译测试
  → Task 11 OpenClaw merge / proxy_url / enterpriseId
  → Task 10 爱思工具页
  → Task 6–8 技能创建页 / 列表 / 绑人
  → Task 9 验收文档
```

前后端可在 Task 3 接口形态冻结后并行，但绑人契约（`{ id }`）必须先定。工具 `inParametersList` 契约须在选工具创建联调前就绪。

## 风险

| 风险 | 处理 |
| ---- | ---- |
| `publishSkill` 写沙箱把 3 当非系统，路径 `/app/skills/{enterpriseId}_{name}.tar` | 接受；`ownerId` 为企业 ID，租户隔离。不要把 3 并入 `isFunctionOwnerSystem` |
| 工具创建 `createState=CREATING` 需等生成完成才能发布 | 页面提示；与管理端一致 |
| 动态菜单 `activeMenu: '/aisi/skill'` | 与数字人详情相同模式 |
| 旧 `insert` 仍要 channelId | 前端停用即可，不必删接口 |
| 爱思工具页 contentType 反了 | T10 改为 1=JSON / 2=form；否则选「JSON」会按 form 代发 |
| `strategyContent` 被当成代理认证 | T10 去掉；身份只走 fromToken |
| 无 in_parameters 保存失败 / 兜底乱注入 | T10 强制参数表；创建技能过滤空参工具 |

## 自检（对设计）

| 设计项 | 任务 |
| ------ | ---- |
| ownerType=3 + org 字段 | T1 T2 |
| 管理端/门户不能建 3 | T2 |
| 合并 2>3>1 | T1 |
| 不进广场/UniSphere | T2 不注册；T3 不暴露门户 API |
| 只绑本企业已发布 3 | T4 T8 |
| 仅本企业工具 | T2 assertToolOwned；T7 工具列表 |
| 固定 LEGACY | T2 |
| 导入+工具创建页 | T7 |
| 工具 Proxy 契约 / fromToken | T10 |
| list 仅企业级 | T3 |
| 绑人 id 对齐 | T4 T8 |
| OpenClaw merge 绑人 / S-17 | T11 |
| 企业技能强制 proxy_url / S-20 | T11 |
| Webhook 回填 enterpriseId / S-18 | T11 |
