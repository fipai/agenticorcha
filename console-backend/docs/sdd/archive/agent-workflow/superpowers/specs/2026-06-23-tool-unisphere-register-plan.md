# Implementation Plan: Tool UniSphere Registration + Portal Options-Tree

**日期**：2026-06-23  
**关联 spec**：[2026-06-23-tool-unisphere-register-design.md](./2026-06-23-tool-unisphere-register-design.md)  
**范围**：agenticorcha-console-service 后端

---

## Context

管理端「skill_detail」（工具）页需要具备与「function_detail」（技能）同等的「注册到权限中心」能力。涉及：
1. 新增 `tool_external_binding` 表（镜像 `function_external_binding`）
2. 管理端 API：注册接口 + 列表 enrichment + 过期绑定 reconcile
3. 门户 API：工具权限树（`/home/tool/options-tree` + `/home/tool/options`），由已注册绑定过滤
4. function 页模糊查询 → 精确查询修复

核心原则：**对齐 function/skill 注册模式**，不采用 human 简化模式。

---

## Dependency Graph

```
Phase 1: SQL + Domain/DAO/Service (Steps 1-4) ──┐
Phase 2: ConfigAccessor (Step 5) ────────────────┤
                                                  ├──> Phase 3: ArchitecturePrivilegesService (Steps 6-7)
                                                  │         │
                                                  │         ├──> Phase 4: SkillDetail Service+Controller (Steps 8-12)
                                                  │         │
                                                  │         └──> Phase 6: Portal Tool Tree (Step 15)
                                                  │
Phase 5: Function exact query fix (Steps 13-14) ─┘ (independent)
```

---

## Phase 1: Database & Domain Layer

### Step 1 — SQL Migration Script
**Create:** `docs/sql/sqlupdate/2026/2026-06-23-skill-external-binding.sql`

DDL from spec Section 3.1：`tool_id BIGINT`，唯一键 `idx_tool_ext_identity(tool_id, binding_type, external_id)`，索引 `idx_tool_binding_type(tool_id, binding_type)`。

### Step 2 — ToolExternalBinding Domain
**Create:** `core/src/main/java/com/nxin/chatbot/digital/domain/ToolExternalBinding.java`

模板：`FunctionExternalBinding.java`，`skillId` 替代 `functionId`。字段：id, skillId, bindingType, externalId, sort, remark, status, createBy, createTime, updateBy, updateTime。无 `resourceBindType`。

### Step 3 — ToolExternalBindingDao + XML
**Create (interface):** `core/src/main/java/com/nxin/chatbot/digital/dao/ToolExternalBindingDao.java`  
**Create (XML):** `core/src/main/resources/sqlmap/digital/ToolExternalBindingDao.xml`

| Method | Purpose |
|--------|---------|
| `insertSelective(ToolExternalBinding)` | 注册时写入绑定 |
| `deleteByPrimaryKey(Long id)` | reconcile 时物理删除 |
| `selectActiveListByToolIdAndBindingType(toolId, bindingType)` | 幂等校验 |
| `selectActiveListByToolIdsAndBindingType(toolIds, bindingType)` | 列表批量加载 |
| `selectActiveExternalIdsByBindingType(externalIds, bindingType)` | 门户树过滤（返回 `List<String>`） |

### Step 4 — ToolExternalBindingService + Impl
**Create (interface):** `core/src/main/java/com/nxin/chatbot/digital/service/ToolExternalBindingService.java`  
**Create (impl):** `core/src/main/java/com/nxin/chatbot/digital/service/impl/ToolExternalBindingServiceImpl.java`

- `deleteById(Long id, Long userId)` — 物理删除
- `filterRegisteredExternalIds(Collection<String> externalIds)` — 返回已注册的 `Set<String>`
- `evictActiveBindingCacheForExternalId(byte, String)` — stub，`// TODO`

---

## Phase 2: Config Accessor

### Step 5 — ArchitecturePrivilegesConfigAccessor
**Modify:** `core/src/main/java/com/nxin/chatbot/common/config/ArchitecturePrivilegesConfigAccessor.java`

新增三个方法（与 skillConfig 对称）：
- `getToolConfigOrNull()` — `root.getJSONObject("toolConfig")`
- `readToolConfigTrimmedString(JSONObject toolConfig, String propertyKey)`
- `static toolConfigMissingUserHint()`

---

## Phase 3: ArchitecturePrivilegesService

### Step 6 — ArchitecturePrivilegesService Interface
**Modify:** `core/src/main/java/com/nxin/chatbot/digital/service/architecture/ArchitecturePrivilegesService.java`

新增 5 个方法：
- `boolean canRegisterToolForManage(String cookieHeader)`
- `SysResult<?> registerToolForManage(Long boId, String cookieHeader, UniSphereFunctionRegisterParam param)`
- `SysResult<?> invokeUniSphereRegisterAndPersistToolBinding(SkillDetail detail, Long skillId, Long operatorBoId, String cookieHeader)`
- `List<JSONObject> treeUserTool(Long userId, Long groupId)`
- `List<JSONObject> treeUserToolOfFlatten(Long userId, Long groupId)`

### Step 7 — ArchitecturePrivilegesServiceImpl
**Modify:** `core/src/main/java/com/nxin/chatbot/digital/service/architecture/impl/ArchitecturePrivilegesServiceImpl.java`

**新常量：** `TOOL_CFG_REGISTER_TOOL_FUNCTION_ID = "registerToolFunctionId"`、`TOOL_CFG_TOOL_CATEGORY_RELS = "toolCategoryRels"`

**新注入：** `ToolExternalBindingDao`、`ToolExternalBindingService`

**新方法（均参照已有 skillConfig 模式）：**

| Method | Analog | 差异 |
|--------|--------|------|
| `canRegisterToolForManage` | `canRegisterFunctionForManage` | 读 `toolConfig`，用 `registerToolFunctionId` |
| `hasRegisterToolPermission` (private) | `hasRegisterFunctionPermission` | 复用 `useLocalAIBrainSkills()` |
| `fetchPdpiTokenByToolConfigFunctionId` (private) | `fetchPdpiTokenBySkillConfigFunctionId` | 读 `toolConfig` |
| `registerToolForManage` | `registerFunctionForManage` | 读 `toolConfig`，错误信息用 "toolConfig" |
| `invokeUniSphereRegisterAndPersistToolBinding` | `invokeUniSphereRegisterAndPersistBinding` | `SkillDetail` 替代 `FunctionDetail`，写 `tool_external_binding` |
| `resolveToolDomainAndCategoryRels` (private) | `resolveSkillDomainAndCategoryRels` | 读 `toolConfig`，用 `toolCategoryRels` |
| `buildUniSphereRegisterParamForTool` (private static) | `buildUniSphereRegisterParamForSkill` | `code = "tool_" + name`，`name = summary \|\| description` |
| `treeUserTool` | `treeUserDataset` | 用 `toolConfig.toolCategoryRels`，由 `tool_external_binding` 过滤 |
| `treeUserToolOfFlatten` | `treeUserDatasetOfFlatten` | 调 `treeUserTool` 后 `flattenHomeDatasetOptionsTree` |
| `collectPrivilegeExternalIds` (private) | — | 递归收集 privilege 节点的 `id` |
| `filterTreeByRegisteredExternalIds` (private) | — | 递归过滤：保留已注册 privilege，删除空 category |

**`buildUniSphereRegisterParamForTool` 关键逻辑：**
- `name` = `StringUtils.isBlank(summary) ? description : summary`
- `code` = `"tool_" + detail.getName()`
- `businessDomainRels` = toolConfig.businessDomainRels
- `functionCategoryRels` = toolConfig.toolCategoryRels
- `operationItems` = `defaultUniSphereCrudOperationItems()`

---

## Phase 4: SkillDetail Service & Controller

### Step 8 — SkillDetailParam
**Modify:** `core/src/main/java/com/nxin/chatbot/digital/domain/SkillDetailParam.java`

新增 `private String uniSphereExternalId;`（同时作为请求筛选参数和响应展示字段）。

### Step 9 — SkillDetailDao.xml
**Modify:** `core/src/main/resources/sqlmap/digital/SkillDetailDao.xml`

1. `selectPageList`：`from skill_detail` → `from skill_detail sd`
2. `selectTotalAmount`：`from skill_detail` → `from skill_detail sd`
3. `Page_Condition_Sql` 新增：

```xml
<if test="uniSphereExternalId != null and uniSphereExternalId != ''">
  AND EXISTS (
    SELECT 1 FROM tool_external_binding seb
    WHERE teb.tool_id = sd.id
      AND teb.binding_type = 2
      AND teb.`status` = 1
      AND teb.external_id = #{uniSphereExternalId,jdbcType=VARCHAR}
  )
</if>
```

### Step 10 — SkillDetailService Interface
**Modify:** `core/src/main/java/com/nxin/chatbot/digital/service/SkillDetailService.java`

- `getSkillDetailPageList` 签名改为 `(SkillDetailParam, String cookieHeader, Long operatorBoId)`
- 新增 `SysResult<?> registerToolToUniSphere(Long skillId, Long operatorBoId, String cookie)`

### Step 11 — SkillDetailServiceImpl
**Modify:** `core/src/main/java/com/nxin/chatbot/digital/service/impl/SkillDetailServiceImpl.java`

**新注入：** `ToolExternalBindingDao`、`ToolExternalBindingService`、`ArchitecturePrivilegesService`、`UniSphereClient`

**`getSkillDetailPageList` 修改：**
- 结果中新增 `canRegisterToUniSphere`（响应级别，与 function 一致）
- 页面查询后批量加载 `tool_external_binding`
- 每行填充 `uniSphereExternalId`
- 调用 `reconcileStaleToolUniSphereBindingsOnPageList` — **不发布事件**

**新增 `registerToolToUniSphere`：**
- 校验：skillId 非空、记录存在、name 非空、summary/description 不同时为空、status 不为 false
- 幂等校验：不存在已有 `binding_type=2` 绑定
- 委托 `architecturePrivilegesService.invokeUniSphereRegisterAndPersistToolBinding`
- **无 owner 校验，无事件发布**

**新增 `reconcileStaleToolUniSphereBindingsOnPageList` (private)：**
- 参照 function 模式，但不发布事件，使用 `toolExternalBindingService.deleteById`

### Step 12 — SkillDetailManageController
**Modify:** `core/src/main/java/com/nxin/chatbot/digital/controller/SkillDetailManageController.java`

- `getDetailPageList` 传入 `cookieHeader` 和 `boId`
- 新增 `POST /{skillId}/registerUniSphere` 接口

---

## Phase 5: Function Page Exact Query Fix (Independent)

### Step 13 — FunctionDetailParam
**Modify:** `core/src/main/java/com/nxin/chatbot/digital/domain/param/FunctionDetailParam.java`
- `uniSphereExternalIdLike` → `uniSphereExternalId`

### Step 14 — FunctionDetailDao.xml
**Modify:** `core/src/main/resources/sqlmap/digital/FunctionDetailDao.xml`
- `LIKE concat('%', #{uniSphereExternalIdLike}, '%')` → `= #{uniSphereExternalId}`

---

## Phase 6: Portal Tool Permission Tree

### Step 15 — FunctionAIBrainPortalController
**Modify:** `core/src/main/java/com/nxin/chatbot/digital/controller/function/FunctionAIBrainPortalController.java`

- `POST /home/tool/options-tree` → `architecturePrivilegesService.treeUserTool(userId, groupId)`
- `POST /home/tool/options` → `architecturePrivilegesService.treeUserToolOfFlatten(userId, groupId)`

---

## Key Design Decisions

1. **工具流程不发布任何事件。** function 注册会发布 `functionChangedEvent` 和 `publishPermissionBindingRemoved`，工具注册均不发布。

2. **无 owner 校验。** spec 明确工具注册不需要 `assertManageOperateAllowed`。

3. **门户树不加缓存。** 跟随 `treeUserDataset` 模式。DB `IN` 查询足够快；缓存失效路径不切实际（key 是 userId+groupId 维度，管理端操作不知道受影响用户）。

4. **复用 `parseUniSphereRegisterManageResponseToExternalId`。** 该方法是 private，但新方法在同一类中，可直接调用。

5. **复制而非抽象。** 工具流程复制 function 模式但替换为工具专用配置 key。两个调用点不值得引入配置函数传参。

6. **`uniSphereExternalId` 放在 SkillDetailParam 而非 SkillDetailDTO。** SkillDetailParam 已有请求/响应双用途，避免触碰 ExtensionResultMap。

---

## Pitfalls

1. **SkillDetailDao.xml 别名：** `selectPageList` 和 `selectTotalAmount` 需要 `from skill_detail sd` 别名，否则 EXISTS 子查询中 `sd.id` 无法解析。`Page_Condition_Sql` 中未限定列名仍能正确解析。

2. **FunctionDetailParam 重命名影响前端：** `uniSphereExternalIdLike` → `uniSphereExternalId` 需与前端同步修改。

3. **并发注册：** 幂等校验与 insert 之间存在竞态窗口。唯一索引 `idx_tool_ext_identity` 作为最后防线 — spec 认为可接受。

---

## Verification

### Build
```bash
cd D:\code\agenticorcha-console-service && ./gradlew :core:compileJava
```

### Manual Testing Points
1. 具备 `toolConfig.registerToolFunctionId` CREATE 权限的用户：`canRegisterToUniSphere=true`，可注册
2. 无权限用户：`canRegisterToUniSphere=false`，按钮隐藏
3. 注册成功：`tool_external_binding` 写入，列表展示 `uniSphereExternalId`
4. 重复注册：拒绝
5. 已下线工具：按钮 disabled，接口拒绝
6. summary + description 均为空：按钮 disabled，接口拒绝
7. Metabase 类型工具：可注册
8. 权限中心侧删除 → reconcile 清除本地绑定
9. `uniSphereExternalId` 精确筛选正常工作
10. Portal `/home/tool/options-tree` 返回过滤后的树
11. Portal `/home/tool/options` 返回 flatten 树

### Frontend Coordination
- Function 页：`uniSphereExternalIdLike` → `uniSphereExternalId`
- Skill 页：新增 `uniSphereExternalId` 字段，新增 `reqRegisterToolToUniSphere` API
