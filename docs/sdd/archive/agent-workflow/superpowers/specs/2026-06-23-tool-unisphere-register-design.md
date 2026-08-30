# 工具注册权限中心（UniSphere）与 function 页查询/按钮调整

**日期**：2026-06-23  
**范围**：agenticorcha-console-service（后端）、nxin-manage-back-ui（管理端 function / skill 列表）  
**状态**：设计已定稿，待评审后进入实现计划

---

## 1. 背景与目标

管理端「技能（function_detail）」页已有「注册到权限中心」能力：调用 UniSphere 功能注册接口，并将返回的外部主键写入 `function_external_binding`（`binding_type=2`）。列表通过后端返回的 `canRegisterToUniSphere` 控制注册按钮显隐。

「工具（skill_detail）」页（`src/views/digital/skill/index.vue`）需具备同等能力，但 Apollo 配置使用独立的 **`toolConfig`** 节点（权限操作点 `registerToolFunctionId` 与 skill 的 `registerFunctionFunctionId` 分离）。

同期对 function 页做两处对齐：

1. 「注册到权限中心」按钮**仅**依赖列表接口 `canRegisterToUniSphere`，去掉 `v-has-permi` 双层控制。
2. 「权限中心 ID」筛选项由**模糊查询**改为**精确查询**（与数字人列表一致）。

---

## 2. Apollo 配置

配置项：`ai.brain.architecture.privileges.config`（JSON 根节点）

```json
{
  "skillConfig": {
    "registerFunctionFunctionId": "1802241543080000130",
    "registerPersonSkillFunctionId": "2606111025065676701",
    "defaultGroupId": "957025251000000",
    "businessDomainRels": "2603110643365287701",
    "functionCategoryRels": "2604171126163936701",
    "datasetParentNodeId": "2603161841420916701",
    "humanCategoryRels": "2605091756296196701"
  },
  "toolConfig": {
    "registerToolFunctionId": "2606231031294696701",
    "defaultGroupId": "957025251000000",
    "businessDomainRels": "2603110643365287701",
    "toolCategoryRels": "2606231034056326701"
  }
}
```

| 键 | 用途 |
|----|------|
| `registerToolFunctionId` | PDPI 换票菜单 id；权限校验与注册换票均使用此功能点 |
| `defaultGroupId` | 集团 id（PDPI query `g`） |
| `businessDomainRels` | 注册体 `businessDomainRels` |
| `toolCategoryRels` | 注册体 `functionCategoryRels`（挂载工具分类树） |

`ArchitecturePrivilegesConfigAccessor` 新增 `getToolConfigOrNull()`、`toolConfigMissingUserHint()`，读取方式与 `skillConfig` 对称。

---

## 3. 数据库

### 3.1 新增表 `tool_external_binding`

**参照 `function_external_binding` 表结构与索引命名**（非 `human_external_binding` 的「Arch 只返回 ID、业务 Service 落库」简化模式）。实体主键为 `skill_detail.id`，不可写入 `function_external_binding.function_id`。

增量脚本路径建议：`docs/sql/sqlupdate/2026/2026-06-23-skill-external-binding.sql`

```sql
-- 工具(skill_detail)外部资源绑定；表结构与 function_external_binding 同构
-- 2026/06/23
CREATE TABLE `tool_external_binding` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  `tool_id` BIGINT NOT NULL COMMENT '工具id，关联 skill_detail.id',
  `binding_type` TINYINT NOT NULL COMMENT '绑定类型，1:数据集 2:新权限中心功能id',
  `external_id` VARCHAR(128) NOT NULL COMMENT '外部资源主键（字符串）',
  `sort` INT DEFAULT 0 COMMENT '同一工具同类型下排序',
  `remark` VARCHAR(255) DEFAULT '' COMMENT '备注/扩展说明',
  `status` TINYINT NOT NULL DEFAULT 1 COMMENT '状态：1 正常 0 已删除（逻辑删）',
  `create_by` BIGINT UNSIGNED NOT NULL COMMENT '创建人id',
  `create_time` TIMESTAMP NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_by` BIGINT UNSIGNED NOT NULL COMMENT '更新人id',
  `update_time` TIMESTAMP NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `idx_tool_ext_identity` (`tool_id`,`binding_type`,`external_id`),
  KEY `idx_tool_binding_type` (`tool_id`,`binding_type`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='工具外部资源绑定';
```

第一期工具注册仅使用 `binding_type = 2`（`ConstantsSystem.FUNCTION_EXTERNAL_BINDING_TYPE_UNISPHERE`），与 function 侧常量复用。

`skill_detail.name` 已有 `UNIQUE KEY uni_name (name)`，UniSphere 注册 code 使用 `tool_{name}` 无重复风险。

---

## 4. 后端设计（agenticorcha-console-service）

### 4.1 分层与参照

绑定与注册流程**对齐 function 模式**：

```
SkillDetailManageController
  → SkillDetailServiceImpl.registerToolToUniSphere          // 编排：入参/状态/幂等
  → ArchitecturePrivilegesService
        .invokeUniSphereRegisterAndPersistToolBinding       // 仿 invokeUniSphereRegisterAndPersistBinding
           ├ registerToolForManage (读 toolConfig.registerToolFunctionId)
           ├ buildUniSphereRegisterParamForTool
           ├ parseUniSphereRegisterManageResponseToExternalId
           ├ toolExternalBindingDao.insertSelective
           └ toolExternalBindingService.evictActiveBindingCacheForExternalId(...)
```

**不采用** human 模式（`invokeUniSphereRegisterForDigitalHuman` 仅返回 externalId，由 `DigitalHumanServiceImpl` 自行 insert）。

### 4.2 新增/扩展组件

| 组件 | 说明 |
|------|------|
| `ToolExternalBinding` / `ToolExternalBindingDao` / `ToolExternalBindingDao.xml` | CRUD；方法集参照 `FunctionExternalBindingDao` 中 UniSphere 场景所需子集 |
| `ToolExternalBindingService` / `Impl` | 参照 `FunctionExternalBindingService`：`deleteById`、`evictActiveBindingCacheForExternalId`、`listActive` 等 |
| `ArchitecturePrivilegesConfigAccessor` | `getToolConfigOrNull()` |
| `ArchitecturePrivilegesService` | `canRegisterToolForManage`、`registerToolForManage`、`invokeUniSphereRegisterAndPersistToolBinding`、`buildUniSphereRegisterParamForTool`、`resolveToolDomainAndCategoryRels` |
| `SkillDetailService` | `registerToolToUniSphere`；扩展 `getSkillDetailPageList` |
| `SkillDetailManageController` | `POST /{skillId}/registerUniSphere` |

**缓存策略**：`invokeUniSphereRegisterAndPersistToolBinding` 中预留缓存清理方法调用（如 tool meta 缓存、externalId 反向查询缓存、门户侧缓存），方法先定义但标注 `// TODO 后续根据业务实现`，本期暂不执行实际清理。

**事件发布**：工具注册不发布事件（与 function 侧的 `publishChanged` / `publishPermissionBindingRemoved` 不同），后续如有下游同步需求再补充。

### 4.3 UniSphere 注册体

| 字段 | 取值 |
|------|------|
| `name` | `summary` trim 后非空则用；否则 `description` trim；**两者皆空则拒绝注册**。实现使用 `StringUtils.isBlank()` 判断（覆盖 `null` 和空字符串），而非 `== null` |
| `code` | `tool_` + `skill_detail.name` |
| `businessDomainRels` | `toolConfig.businessDomainRels` |
| `functionCategoryRels` | `toolConfig.toolCategoryRels` |
| `operationItems` | `RegisterOperationItemParam.defaultUniSphereCrudOperationItems()` |

### 4.4 注册前置校验（Service 层）

| 条件 | 失败文案（示例，与 function 风格一致） |
|------|----------------------------------------|
| `skillId` 为空 | skillId 不能为空 |
| 记录不存在 | 工具不存在 |
| `name` 为空 | 工具 code 为空，无法注册 |
| `summary` 与 `description` 皆空 | 工具展示名称与描述均为空，无法注册 |
| `status == false`（已下线） | 已下线的工具不能注册 UniSphere |
| 已有 `binding_type=2` 有效绑定 | 该工具已注册 UniSphere，externalId=… |

工具类型（含 Metabase `type=1`）**均允许**注册；不因 `canEdit=false` 限制。

**归属校验**：工具注册不需要 owner 校验（与 function 的 `assertManageOperateAllowed` 不同），仅依赖注册接口内 PDPI 权限校验即可。

**并发幂等**：Service 层 `ensureUniSphereBindingAbsent` 查询与 `insert` 之间存在并发窗口，极端并发下第二个请求会命中唯一索引 `idx_tool_ext_identity` 抛 DB 异常。管理端并发概率极低，与 function 侧保持一致，唯一索引作为最后防线。

### 4.5 API

| 方法 | 路径 | 说明 |
|------|------|------|
| POST | `/api/manage/v1/skill/detail/pageList` | 响应增加 `canRegisterToUniSphere`；列表项增加 `uniSphereExternalId`；支持 `uniSphereExternalId` **精确**筛选 |
| POST | `/api/manage/v1/skill/detail/{skillId}/registerUniSphere` | 注册并写 `tool_external_binding`；成功 `data` 含 `bindingId`、`uniSphereExternalId` |

列表权限显隐：`canRegisterToolForManage(cookie)` — 读 `toolConfig.registerToolFunctionId` + `defaultGroupId`，校验 CREATE 位（与 `canRegisterFunctionForManage` 对称，dev 本地放行逻辑可复用 `useLocalAIBrainSkills()`）。

注册提交：`registerToolForManage` 内再次校验权限（防直接调接口）。

**字段放置**：
- 查询参数：`uniSphereExternalId` 加在 `SkillDetailParam` 上（精确筛选入参）
- 响应字段：`uniSphereExternalId` 加在 `SkillDetailDTO` 上（列表展示），随 `ExtensionResultMap` 映射

**列表 SQL**：`SkillDetailDao.xml` 中 `Page_Condition_Sql` 增加 `uniSphereExternalId` 精确筛选条件，使用 `EXISTS` 子查询 JOIN `tool_external_binding`，`=` 精确匹配（非 `LIKE`）：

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

### 4.6 列表：过期绑定 reconcile

仿 `FunctionDetailServiceImpl#reconcileStaleUniSphereBindingsOnPageList`：

1. 批量加载当前页 `tool_external_binding`（type=2）
2. 调 `uniSphereClient.checkFunctionRegisterExists`
3. 权限中心已不存在的 `external_id` → `toolExternalBindingService.deleteById`
4. 清理后该行 `uniSphereExternalId` 为空，可再次注册

**不发布事件**（与 function 侧的 `publishPermissionBindingRemoved` 不同），后续如有下游同步需求再补充。

### 4.7 function 页后端改动（精确查询）

| 文件 | 改动 |
|------|------|
| `FunctionDetailParam` | `uniSphereExternalIdLike` → `uniSphereExternalId` |
| `FunctionDetailDao.xml` | `LIKE concat('%',…,'%')` → `feb_uni.external_id = #{uniSphereExternalId}` |

不保留旧字段 `uniSphereExternalIdLike`（管理端内部接口）。

### 4.8 门户工具权限树（options-tree）

门户 AI 大脑首页 `@` 工具列表需要新增接口，返回数据结构与 dataset 版相同（UniSphere 权限树），但数据源为 `toolConfig.toolCategoryRels` 节点，且仅保留已注册到 UniSphere 的 privilege 节点。

#### 4.8.1 接口

| 方法 | 路径 | 说明 |
|------|------|------|
| POST | `/api/portal/v1/skill/ai-brain/home/tool/options-tree` | 返回已注册工具的用户权限树（树形） |
| POST | `/api/portal/v1/skill/ai-brain/home/tool/options` | 返回已注册工具的用户权限树（flatten 版，与 dataset options 对称） |

#### 4.8.2 调用链

```
FunctionAIBrainPortalController.getHomeToolOptionsTree(userId, groupId)
  → ArchitecturePrivilegesService.treeUserTool(userId, groupId)
    ① 读 toolConfig → businessDomainRels + toolCategoryRels
    ② 组装 ArchitecturePrivilegeParam(domain, nodeId=toolCategoryRels, level=1)
    ③ listFirstLevelChildrenByNodeIdWithApiKey(userId, param)
       → UniSphere 返回用户在 toolCategoryRels 节点下的权限树
    ④ 遍历树中所有 privilege 节点，收集 external_id 集合
    ⑤ toolExternalBindingService.filterRegisteredExternalIds(externalIds)
       → 查 tool_external_binding WHERE binding_type=2 AND external_id IN (...)
       → 返回已注册的 external_id Set
    ⑥ 从树中移除未注册的 privilege 节点，递归清理空的 category 节点
    ⑦ 返回过滤后的树
```

#### 4.8.3 新增/扩展组件

| 组件 | 说明 |
|------|------|
| `ArchitecturePrivilegesConfigAccessor` | `getToolConfigOrNull()`；`readToolConfigTrimmedString(JSONObject, String)`；`toolConfigMissingUserHint()` — 读取方式与 skillConfig 对称 |
| `ArchitecturePrivilegesService` | `treeUserTool(Long userId, Long groupId)`；`treeUserToolOfFlatten(Long userId, Long groupId)` |
| `ArchitecturePrivilegesServiceImpl` | 新增常量 `TOOL_CFG_BUSINESS_DOMAIN_RELS`、`TOOL_CFG_TOOL_CATEGORY_RELS`；实现上述方法；`treeUserToolOfFlatten` 复用 `flattenHomeDatasetOptionsTree` |
| `ToolExternalBindingDao` + XML | `selectActiveExternalIdsByExternalIdsAndBindingType` — 批量查询给定 external_id 集合中哪些在 `tool_external_binding` 中存在有效绑定 |
| `ToolExternalBindingService` | `filterRegisteredExternalIds(Collection<String> externalIds)` — 封装上述 DAO 查询，返回已注册的 external_id `Set<String>` |
| `FunctionAIBrainPortalController` | `POST /home/tool/options-tree`；`POST /home/tool/options` |

#### 4.8.4 ToolExternalBindingDao 新增方法

```java
/**
 * 批量查询给定 external_id 集合中哪些已绑定（binding_type=2、status=1），
 * 返回有效的 external_id 列表。
 */
List<String> selectActiveExternalIdsByBindingType(
    @Param("externalIds") Collection<String> externalIds,
    @Param("bindingType") Byte bindingType);
```

对应 XML：

```xml
<select id="selectActiveExternalIdsByBindingType" resultType="string">
  SELECT DISTINCT external_id
  FROM tool_external_binding
  WHERE binding_type = #{bindingType,jdbcType=TINYINT}
    AND `status` = 1
  <choose>
    <when test="externalIds != null and externalIds.size() > 0">
      AND external_id IN
      <foreach collection="externalIds" item="eid" open="(" separator="," close=")">
        #{eid,jdbcType=VARCHAR}
      </foreach>
    </when>
    <otherwise>
      AND 1 = 0
    </otherwise>
  </choose>
</select>
```

#### 4.8.5 treeUserTool 核心实现

```java
// ArchitecturePrivilegesServiceImpl

private static final String TOOL_CFG_BUSINESS_DOMAIN_RELS = "businessDomainRels";
private static final String TOOL_CFG_TOOL_CATEGORY_RELS = "toolCategoryRels";

@Override
public List<JSONObject> treeUserTool(Long userId, Long groupId) {
    if (userId == null || groupId == null) {
        throw new IllegalArgumentException("缺少 userId 或 groupId");
    }
    JSONObject toolConfig = architecturePrivilegesConfigAccessor.getToolConfigOrNull();
    if (toolConfig == null) {
        throw new IllegalArgumentException("缺少 toolConfig");
    }
    String domain = architecturePrivilegesConfigAccessor.readToolConfigTrimmedString(toolConfig,
        TOOL_CFG_BUSINESS_DOMAIN_RELS);
    String nodeId = architecturePrivilegesConfigAccessor.readToolConfigTrimmedString(toolConfig,
        TOOL_CFG_TOOL_CATEGORY_RELS);
    if (StringUtils.isAnyBlank(domain, nodeId)) {
        throw new IllegalArgumentException("toolConfig 缺少 businessDomainRels 或 toolCategoryRels");
    }
    ArchitecturePrivilegeParam param = new ArchitecturePrivilegeParam();
    param.setGroupId(groupId.toString());
    param.setDomain(domain);
    param.setNodeId(nodeId);
    param.setLevel(1);
    // 不设 nodeType，返回完整树结构（含 category + privilege）
    List<JSONObject> tree = listFirstLevelChildrenByNodeIdWithApiKey(userId, param);

    // 收集所有 privilege 节点的 external_id
    Set<String> allExternalIds = new HashSet<>();
    collectPrivilegeExternalIds(tree, allExternalIds);
    if (allExternalIds.isEmpty()) {
        return Collections.emptyList();
    }

    // 过滤：只保留已注册的 external_id
    Set<String> registeredIds = toolExternalBindingService.filterRegisteredExternalIds(allExternalIds);
    if (registeredIds.isEmpty()) {
        return Collections.emptyList();
    }

    // 递归移除未注册的 privilege + 清理空 category
    return filterTreeByRegisteredExternalIds(tree, registeredIds);
}

@Override
public List<JSONObject> treeUserToolOfFlatten(Long userId, Long groupId) {
    List<JSONObject> tree = treeUserTool(userId, groupId);
    return flattenHomeDatasetOptionsTree(tree);
}
```

#### 4.8.6 树过滤辅助方法

```java
/** 递归收集树中所有 privilege 节点的 id（即 external_id） */
private void collectPrivilegeExternalIds(List<JSONObject> nodes, Set<String> sink) {
    if (nodes == null) return;
    for (JSONObject node : nodes) {
        if (node == null) continue;
        String nodeType = node.getString(ConstantsSystem.ARCHITECTURE_TREE_JSON_NODE_TYPE);
        if (ConstantsSystem.ARCHITECTURE_TREE_NODE_TYPE_PRIVILEGE.equals(nodeType)) {
            String id = node.getString("id");
            if (StringUtils.isNotBlank(id)) sink.add(id);
        }
        JSONArray children = node.getJSONArray(ConstantsSystem.ARCHITECTURE_TREE_JSON_CHILDREN);
        if (children != null && !children.isEmpty()) {
            List<JSONObject> childList = new ArrayList<>(children.size());
            for (int i = 0; i < children.size(); i++) {
                childList.add(children.getJSONObject(i));
            }
            collectPrivilegeExternalIds(childList, sink);
        }
    }
}

/** 递归过滤树：移除未注册的 privilege，清理 children 全部为空的 category */
private List<JSONObject> filterTreeByRegisteredExternalIds(List<JSONObject> nodes, Set<String> registeredIds) {
    if (nodes == null || nodes.isEmpty()) return Collections.emptyList();
    List<JSONObject> result = new ArrayList<>();
    for (JSONObject node : nodes) {
        if (node == null) continue;
        String nodeType = node.getString(ConstantsSystem.ARCHITECTURE_TREE_JSON_NODE_TYPE);
        if (ConstantsSystem.ARCHITECTURE_TREE_NODE_TYPE_PRIVILEGE.equals(nodeType)) {
            String id = node.getString("id");
            if (StringUtils.isNotBlank(id) && registeredIds.contains(id)) {
                result.add(node);
            }
            continue;
        }
        if (ConstantsSystem.ARCHITECTURE_TREE_NODE_TYPE_CATEGORY.equals(nodeType)) {
            JSONArray children = node.getJSONArray(ConstantsSystem.ARCHITECTURE_TREE_JSON_CHILDREN);
            if (children != null && !children.isEmpty()) {
                List<JSONObject> childList = new ArrayList<>(children.size());
                for (int i = 0; i < children.size(); i++) {
                    childList.add(children.getJSONObject(i));
                }
                List<JSONObject> filteredChildren = filterTreeByRegisteredExternalIds(childList, registeredIds);
                if (!filteredChildren.isEmpty()) {
                    JSONObject copy = JSONObject.parseObject(node.toJSONString());
                    copy.put(ConstantsSystem.ARCHITECTURE_TREE_JSON_CHILDREN, new JSONArray(filteredChildren));
                    result.add(copy);
                }
            }
        }
    }
    return result;
}
```

#### 4.8.7 ArchitecturePrivilegesConfigAccessor 新增方法

参照 `getSkillConfigOrNull()` / `readSkillConfigTrimmedString` 模式，新增对称的 tool 版本：

```java
@Nullable
public JSONObject getToolConfigOrNull() {
    if (StringUtils.isBlank(privilegesConfigJson)) {
        return null;
    }
    try {
        JSONObject root = JSONObject.parseObject(privilegesConfigJson);
        if (root == null) {
            return null;
        }
        return root.getJSONObject("toolConfig");
    } catch (Exception e) {
        LoggerFactory.getLogger(ArchitecturePrivilegesConfigAccessor.class)
            .warn("解析 {} 失败: {}", APOLLO_PRIVILEGES_CONFIG_KEY, e.getMessage());
        return null;
    }
}

@Nullable
public String readToolConfigTrimmedString(@Nullable JSONObject toolConfig, String propertyKey) {
    if (toolConfig == null) {
        return null;
    }
    return StringUtils.trimToNull(toolConfig.getString(propertyKey));
}

public static String toolConfigMissingUserHint() {
    return "架构权限配置不可用：请检查 Apollo 配置项 " + APOLLO_PRIVILEGES_CONFIG_KEY
        + " 的 JSON 是否包含 toolConfig";
}
```

#### 4.8.8 Controller 新增接口

```java
/**
 * AI 大脑首页可 @ 的工具列表（权限树：叶子为权限节点且 tool_external_binding 存在绑定）
 */
@PostMapping("/home/tool/options-tree")
public SysResult<?> getHomeToolOptionsTree(@RequestBody FunctionAIBrainParam param) {
    Long loginUserBoId = getLoginUserBoId();
    if (null == loginUserBoId) {
        return SysResult.fail("用户未登录");
    }
    Long groupId = param.getGroupId();
    if (null == groupId) {
        return SysResult.fail("集团id不能为空");
    }
    List<JSONObject> tree = architecturePrivilegesService.treeUserTool(loginUserBoId, groupId);
    return SysResult.success(tree);
}

/**
 * AI 大脑首页可 @ 的工具列表（flatten 版：顶级目录 + 末级 privilege）
 */
@PostMapping("/home/tool/options")
public SysResult<?> getHomeToolOptions(@RequestBody FunctionAIBrainParam param) {
    Long loginUserBoId = getLoginUserBoId();
    if (null == loginUserBoId) {
        return SysResult.fail("用户未登录");
    }
    Long groupId = param.getGroupId();
    if (null == groupId) {
        return SysResult.fail("集团id不能为空");
    }
    List<JSONObject> groups = architecturePrivilegesService.treeUserToolOfFlatten(loginUserBoId, groupId);
    return SysResult.success(groups);
}
```

#### 4.8.9 依赖关系

门户 tool options-tree 接口依赖 `tool_external_binding` 表和 `ToolExternalBindingDao`/`Service`（见第 3、4.2 节），因此需在管理端工具注册的基础设施完成后才能实现。

#### 4.8.10 缓存策略

**本期不加缓存**，理由：

1. `treeUserDataset` 和 `treeUserArchitectureFunctions` 同样未加缓存，保持与现有同类方法一致的策略。
2. 工具权限树比 dataset 多了一步 `tool_external_binding` DB 过滤——如果缓存最终结果，工具注册/解绑时缺乏合理的失效路径（缓存 key 是 userId+groupId 维度，管理端操作不知道有哪些用户需要失效）。
3. 门户侧调用频率低（用户手动 @ 时触发），实时链路：UniSphere HTTP（~200ms）+ DB IN 查询（~5ms），总延迟可接受。

**后续优化空间**（不做在本期）：
- 对 UniSphere 查询结果按 `userId + groupId` 做短 TTL Redis 缓存（如 5 分钟），DB 过滤部分仍实时查。
- 工具注册成功时，不主动清缓存（无法知道受影响用户），依赖 TTL 自然过期。

---

## 5. 前端设计（nxin-manage-back-ui）

### 5.1 工具页 `src/views/digital/skill/index.vue`

| 项 | 说明 |
|----|------|
| 筛选项 | 「权限中心 ID」→ `queryParams.uniSphereExternalId`，placeholder「请输入完整 ID」 |
| 表格列 | `uniSphereExternalId`（权限中心功能 ID） |
| 操作列 | 「注册到权限中心」：`v-if="canRegisterToUniSphere"`，**无** `v-has-permi` |
| 行级 disabled | 已注册；`status=false`；`name` 空；`summary`/`description` 皆空 |
| loading | `registerLoadingById[id]`，仿 function 页 |

API：`reqRegisterToolToUniSphere(skillId)` → `POST /api/manage/v1/skill/detail/{skillId}/registerUniSphere`

类型：`SkillDetailPageListResult.canRegisterToUniSphere`；列表项 `uniSphereExternalId`。

### 5.2 function 页 `src/views/digital/function/index.vue`

| 项 | 改动 |
|----|------|
| 注册按钮 | 删除 `v-has-permi="['human:function:edit']"`，仅保留 `v-if="canRegisterToUniSphere"` |
| 筛选项 | `uniSphereExternalIdLike` → `uniSphereExternalId`；placeholder 改为精确查询文案 |

类型 `src/api/digital/type/function.ts`：`FunctionDetailParam.uniSphereExternalIdLike` → `uniSphereExternalId`。

编辑 / 上下线 / 删除等其它按钮的 `v-has-permi` **不变**。

---

## 6. 按钮显隐与权限（定案）

| 控制层 | function 注册按钮 | 工具注册按钮 |
|--------|-------------------|--------------|
| 列表 `canRegisterToUniSphere` | ✅ 唯一控制显隐 | ✅ 唯一控制显隐 |
| `v-has-permi` | ❌ 不使用 | ❌ 不使用 |
| 注册接口服务端校验 | ✅ | ✅ |

---

## 7. 测试要点

### 7.1 工具注册

- 具备 `toolConfig.registerToolFunctionId` CREATE 权限的用户：列表 `canRegisterToUniSphere=true`，可注册；无权限为 false，按钮不展示。
- 注册成功：DB 写入 `tool_external_binding`，列表展示 `uniSphereExternalId`；重复注册失败。
- 已下线工具：按钮 disabled，接口拒绝。
- `summary`/`description` 皆空：disabled + 接口拒绝。
- Metabase 类型工具可注册。
- 权限中心侧删除功能后：列表 reconcile 清除本地绑定，可再次注册。

### 7.2 function 页

- `uniSphereExternalId` 精确筛选：仅匹配完整 external_id。
- 无 `human:function:edit` 但有架构注册权限的用户：仍可见注册按钮（仅 `canRegisterToUniSphere` 控制）。

### 7.3 门户工具权限树

- 用户有权限且工具已注册 UniSphere：privilege 节点出现在树中。
- 用户有权限但工具未注册 UniSphere：privilege 节点不出现。
- 某 category 下所有 privilege 均未注册：该 category 也不出现。
- `toolConfig` 缺失或配置不全：接口抛异常（与 dataset 版行为一致）。
- flatten 版：嵌套 category 下的 privilege 提到一级目录。

---

## 8. 实现任务清单（供 writing-plans 拆分）

**后端**

1. SQL：`tool_external_binding` 建表脚本  
2. Domain / Dao / XML / Service（ToolExternalBinding*）  
3. `ArchitecturePrivilegesConfigAccessor` + `ArchitecturePrivilegesService` 工具注册链路  
4. `SkillDetailServiceImpl`：`registerToolToUniSphere`、列表 enrich、reconcile  
5. `SkillDetailManageController` 注册接口；`SkillDetailParam` 增加 `uniSphereExternalId`  
6. `SkillDetailDao.xml` 分页 JOIN 精确筛选  
7. `FunctionDetailParam` + `FunctionDetailDao.xml` 精确查询改造  
8. 门户工具权限树：`treeUserTool` / `treeUserToolOfFlatten` + Controller 接口（依赖第 2 项 ToolExternalBindingService）  

**前端**

9. `skill/index.vue` + `api/digital/skill.ts` + 类型  
10. `function/index.vue` + `api/digital/type/function.ts` 精确查询与注册按钮  

---

## 9. 不在本期范围

- 工具侧 `binding_type=1`（数据集）绑定 UI 与接口  
- function 页其它按钮的 `v-has-permi` 调整  

---

## 10. 关联文档

- 技能注册现有实现：`FunctionDetailServiceImpl#registerSkillToUniSphere`、`ArchitecturePrivilegesServiceImpl#invokeUniSphereRegisterAndPersistBinding`  
- 数字人精确筛选参考：`DigitalHumanDao.xml` `uniSphereExternalId` 条件  
- 库表变更流程：[docs/spec/数据库字段变更流程.md](../../../../../spec/数据库字段变更流程.md)
