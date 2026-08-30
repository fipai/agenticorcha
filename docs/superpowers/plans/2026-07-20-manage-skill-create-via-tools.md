# 管理端工具方式创建技能 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 在管理端 `function/generation` 增加与门户对齐的「工具 + 提示词」创建模式，并用 Apollo 人员 boId 名单控制新建系统技能权限。

**Architecture:** 后端在 `skillConfig.manage.system.skill.creator.bo.ids` 上做名单校验，并扩展 `ManageStandardSkillCreateService#saveOrUpdate`：导入路径保持 `PACKAGE_IMPORT`+tar；工具路径走 `IDEA_GENERATE`（instruction+toolIds，写 skill-meta，由试跑生成文档）。前端在 generation 页双模式切换，工具列表用 `/api/manage/v1/skill/detail/pageList`，提示词区移植自 `nxin-home` skill-detail。

**Tech Stack:** Java 21 / Spring Boot 3 / JUnit 5；Vue 3 + TypeScript + Element Plus；Apollo `ai.brain.architecture.privileges.config` JSON。

**Spec:** `docs/superpowers/specs/2026-07-20-manage-skill-create-via-tools-design.md`

## Global Constraints

- 「企业技能」= 系统归属 `ownerType = 1`；个人 = `2`。
- 个人新建：管理端默认允许；系统新建：仅 Apollo 名单内 boId；名单**只约束新建**，不禁止编辑已有系统技能。
- 本期不做企业数据集面板；工具模式隐藏取数方式，落库默认 `datasetFetchMode = 1`（LEGACY）。
- 协助编辑（assist）不改造为工具模式。
- 门户 `register-permissions` / UniSphere 功能点逻辑本期不改。
- 工具 id = `skill_detail.id`，写入 `SkillSaveRequest.toolIds`。
- 工作区文本 CRLF；Java 关键步骤注释按项目规范。
- 密钥勿写入仓库；Apollo 只写 key 名与示例占位。

## File structure (planned)

| Path | Responsibility |
|------|----------------|
| `core/.../config/ArchitecturePrivilegesConfigAccessor.java` | 解析 `manage.system.skill.creator.bo.ids` → `Set<Long>` |
| `core/.../service/architecture/ArchitecturePrivilegesService(+Impl).java` | `canManageCreateSystemSkill(boId)`、`getManageSkillCreatePermissions(boId)` |
| `core/.../controller/function/FunctionDetailManageController.java` | `GET/POST .../standard/create-permissions` |
| `core/.../service/impl/function/ManageStandardSkillCreateServiceImpl.java` | 名单校验；工具路径 `IDEA_GENERATE` 分支 |
| `core/src/test/java/.../ManageSystemSkillCreatorBoIdsTest.java` | 解析与权限单测 |
| `nxin-manage-back-ui/src/api/digital/functionGeneration.ts` | 权限 API 封装 |
| `.../generation/components/ToolPickerPanel.vue` | 工具多选 |
| `.../generation/components/PromptEditorPanel.vue` | 提示词编辑/保存/重生 |
| `.../generation/index.vue` | 模式切换与编排 |
| `.../generation/shared.ts` | 可复用工具列表加载（可选） |

---

### Task 1: Apollo 名单解析 + 单测

**Files:**
- Modify: `core/src/main/java/com/nxin/chatbot/common/config/ArchitecturePrivilegesConfigAccessor.java`
- Create: `core/src/test/java/com/nxin/chatbot/digital/function/ManageSystemSkillCreatorBoIdsTest.java`

**Interfaces:**
- Produces: `ArchitecturePrivilegesConfigAccessor#readManageSystemSkillCreatorBoIds()` → `Set<Long>`（不可变或不可变拷贝；空配置返回 emptySet，永不 null）

- [ ] **Step 1: 写失败单测（解析规则）**

```java
package com.nxin.chatbot.digital.function;

import com.nxin.chatbot.common.config.ArchitecturePrivilegesConfigAccessor;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class ManageSystemSkillCreatorBoIdsTest {

    private ArchitecturePrivilegesConfigAccessor accessorWithRootJson(String rootJson) {
        ArchitecturePrivilegesConfigAccessor accessor = new ArchitecturePrivilegesConfigAccessor();
        ReflectionTestUtils.setField(accessor, "privilegesConfigJson", rootJson);
        return accessor;
    }

    @Test
    void parseJsonArray() {
        var accessor = accessorWithRootJson(
            "{\"skillConfig\":{\"manage.system.skill.creator.bo.ids\":[10001,10002]}}");
        assertEquals(Set.of(10001L, 10002L), accessor.readManageSystemSkillCreatorBoIds());
    }

    @Test
    void parseCommaSeparatedString() {
        var accessor = accessorWithRootJson(
            "{\"skillConfig\":{\"manage.system.skill.creator.bo.ids\":\"10001, 10002,,x\"}}");
        assertEquals(Set.of(10001L, 10002L), accessor.readManageSystemSkillCreatorBoIds());
    }

    @Test
    void missingOrEmptyReturnsEmpty() {
        assertTrue(accessorWithRootJson("").readManageSystemSkillCreatorBoIds().isEmpty());
        assertTrue(accessorWithRootJson("{\"skillConfig\":{}}")
            .readManageSystemSkillCreatorBoIds().isEmpty());
    }

    @Test
    void containsBoId() {
        var ids = accessorWithRootJson(
            "{\"skillConfig\":{\"manage.system.skill.creator.bo.ids\":[10001]}}")
            .readManageSystemSkillCreatorBoIds();
        assertTrue(ids.contains(10001L));
        assertFalse(ids.contains(999L));
    }
}
```

- [ ] **Step 2: 运行确认失败**

Run: `./gradlew :core:test --tests com.nxin.chatbot.digital.function.ManageSystemSkillCreatorBoIdsTest`

Expected: FAIL（方法不存在）

- [ ] **Step 3: 实现解析方法**

在 `ArchitecturePrivilegesConfigAccessor` 增加：

```java
public static final String SKILL_CFG_MANAGE_SYSTEM_SKILL_CREATOR_BO_IDS = "manage.system.skill.creator.bo.ids";

/**
 * 管理端可新建系统技能的 boId 集合；支持 JSON 数组或逗号分隔字符串。
 */
public Set<Long> readManageSystemSkillCreatorBoIds() {
    JSONObject skillConfig = getSkillConfigOrNull();
    if (skillConfig == null) {
        return Collections.emptySet();
    }
    Object raw = skillConfig.get(SKILL_CFG_MANAGE_SYSTEM_SKILL_CREATOR_BO_IDS);
    if (raw == null) {
        return Collections.emptySet();
    }
    Set<Long> result = new LinkedHashSet<>();
    if (raw instanceof JSONArray arr) {
        for (int i = 0; i < arr.size(); i++) {
            Long id = parseBoIdToken(arr.getString(i));
            if (id != null) {
                result.add(id);
            }
        }
    } else {
        String text = StringUtils.trimToEmpty(String.valueOf(raw));
        for (String part : text.split(",")) {
            Long id = parseBoIdToken(part);
            if (id != null) {
                result.add(id);
            }
        }
    }
    return Collections.unmodifiableSet(result);
}

@Nullable
private static Long parseBoIdToken(String token) {
    String t = StringUtils.trimToNull(token);
    if (t == null) {
        return null;
    }
    try {
        return Long.parseLong(t);
    } catch (NumberFormatException ex) {
        return null;
    }
}
```

补全 `JSONArray`、`Set`、`Collections`、`LinkedHashSet` import。

- [ ] **Step 4: 再跑测试**

Run: 同 Step 2  
Expected: PASS

- [ ] **Step 5: Commit（agenticorcha-console-service）**

```bash
git add core/src/main/java/com/nxin/chatbot/common/config/ArchitecturePrivilegesConfigAccessor.java \
  core/src/test/java/com/nxin/chatbot/digital/function/ManageSystemSkillCreatorBoIdsTest.java
git commit -m "feat: 解析管理端系统技能创建 Apollo boId 名单"
```

---

### Task 2: 权限查询 Service + 管理端 API

**Files:**
- Modify: `core/src/main/java/com/nxin/chatbot/digital/service/architecture/ArchitecturePrivilegesService.java`
- Modify: `core/src/main/java/com/nxin/chatbot/digital/service/architecture/impl/ArchitecturePrivilegesServiceImpl.java`
- Modify: `core/src/main/java/com/nxin/chatbot/digital/controller/function/FunctionDetailManageController.java`

**Interfaces:**
- Consumes: `readManageSystemSkillCreatorBoIds()`
- Produces:
  - `boolean canManageCreateSystemSkill(Long boId)`
  - `SysResult<?> getManageSkillCreatePermissions(Long boId)` → data: `{ registerPersonSkill: true, registerSystemSkill: boolean }`
  - HTTP: `GET /api/manage/v1/function/detail/standard/create-permissions`

- [ ] **Step 1: 接口声明**

```java
/**
 * 管理端：当前用户是否可新建系统归属技能（Apollo manage.system.skill.creator.bo.ids）。
 */
boolean canManageCreateSystemSkill(Long boId);

/**
 * 管理端创建页归属下拉权限；个人固定 true，系统看名单。
 */
SysResult<?> getManageSkillCreatePermissions(Long boId);
```

- [ ] **Step 2: Impl**

```java
@Override
public boolean canManageCreateSystemSkill(Long boId) {
    if (boId == null) {
        return false;
    }
    return architecturePrivilegesConfigAccessor.readManageSystemSkillCreatorBoIds().contains(boId);
}

@Override
public SysResult<?> getManageSkillCreatePermissions(Long boId) {
    JSONObject data = new JSONObject();
    data.put("registerPersonSkill", true);
    data.put("registerSystemSkill", canManageCreateSystemSkill(boId));
    return SysResult.success(data);
}
```

- [ ] **Step 3: Controller**

在 `FunctionDetailManageController`：

```java
/**
 * 管理端标准技能创建归属权限（个人默认 true；系统看 Apollo 名单）。
 */
@GetMapping("/standard/create-permissions")
public SysResult<?> getStandardCreatePermissions(HttpServletRequest httpRequest) {
    Long boId = getLoginUserBoId(httpRequest);
    if (boId == null) {
        return SysResult.fail("用户未登录");
    }
    return architecturePrivilegesService.getManageSkillCreatePermissions(boId);
}
```

- [ ] **Step 4: 手工/接口冒烟**

登录管理端后：`GET /api/manage/v1/function/detail/standard/create-permissions`  
Expected: `code=0`，`registerPersonSkill=true`；名单含当前用户时 `registerSystemSkill=true`，否则 false。

- [ ] **Step 5: Commit**

```bash
git add core/src/main/java/com/nxin/chatbot/digital/service/architecture/ArchitecturePrivilegesService.java \
  core/src/main/java/com/nxin/chatbot/digital/service/architecture/impl/ArchitecturePrivilegesServiceImpl.java \
  core/src/main/java/com/nxin/chatbot/digital/controller/function/FunctionDetailManageController.java
git commit -m "feat: 管理端技能创建归属权限查询接口"
```

---

### Task 3: Manage save — 名单校验 + 工具 IDEA_GENERATE 分支

**Files:**
- Modify: `core/src/main/java/com/nxin/chatbot/digital/service/impl/function/ManageStandardSkillCreateServiceImpl.java`
- Reference: `FunctionPortalCreateServiceImpl#saveOrUpdate`（skill-meta / createState / instruction）
- Reference: `docs/sdd/digital/function/技能创建接口（导入的方式）.md`、`docs/sdd/digital/function/技能创建接口（通过提示词）.md`

**Interfaces:**
- Consumes: `canManageCreateSystemSkill(boId)`；现有 `processDescGenerateClient`、`buildSaveResponse`、`saveResourceBindings`
- Produces: 同一 `POST /standard/saveAndUpdate` 支持两条创建路径

**路径判定（新建）：**

| 条件 | createMode | 要求 |
|------|------------|------|
| `processDesc` 非空 | `PACKAGE_IMPORT(2)` | 现有 tar 校验；工具可空 |
| `processDesc` 空且 `toolIds` 非空且 `instruction` 非空 | `IDEA_GENERATE(1)` | 工具模式 |
| 其它新建 | 失败 | 文案区分：「请上传技能包」或「工具创建须选择工具并填写技能提示词」 |

**权限（替换当前已注释的 UniSphere assert）：**

```java
private void assertManageOwnerCreateAllowed(Long boId, int ownerType) {
    if (ConstantsSystem.isFunctionOwnerSystem(ownerType)) {
        if (!architecturePrivilegesService.canManageCreateSystemSkill(boId)) {
            throw new RuntimeException("您没有权限创建系统级技能");
        }
        return;
    }
    // 个人：默认允许
}
```

仅在 `isNew` 时调用。编辑不校验名单。

- [ ] **Step 1: 调整 `saveOrUpdate` 入口校验**

将：

```java
if (isNew && !hasTar) {
    return SysResult.fail("请上传技能包");
}
```

改为（示意）：

```java
boolean toolCreate = isNew && !hasTar
    && !CollectionUtils.isEmpty(request.getToolIds())
    && StringUtils.isNotBlank(request.getInstruction());
if (isNew && !hasTar && !toolCreate) {
    if (CollectionUtils.isEmpty(request.getToolIds()) || StringUtils.isBlank(request.getInstruction())) {
        // 若前端明确走导入却未传 tar
        if (CollectionUtils.isEmpty(request.getToolIds()) && StringUtils.isBlank(request.getInstruction())) {
            return SysResult.fail("请上传技能包");
        }
        return SysResult.fail("工具创建须选择工具并填写技能提示词");
    }
}
```

工具模式下强制：

```java
if (toolCreate) {
    request.setDatasetFetchMode(DatasetFetchModeEnum.LEGACY.getCode());
    request.setDatasetIds(null);
    request.setDatasetToken(null);
}
```

- [ ] **Step 2: 新建分支写 createMode**

```java
if (isNew) {
    ownerType = resolveOwnerType(request.getOwnerType());
    ownerId = resolveOwnerId(ownerType, boId);
    assertManageOwnerCreateAllowed(boId, ownerType);
    // ...
    createMode = toolCreate
        ? FunctionCreateModeEnum.IDEA_GENERATE.getCode()
        : FunctionCreateModeEnum.PACKAGE_IMPORT.getCode();
}
```

删除/停用对 `assertOwnerCreateAllowed(cookieHeader, ...)` 的调用（管理端标准创建改用名单）。

- [ ] **Step 3: IDEA_GENERATE 落库后处理（对齐门户）**

当 `FunctionCreateModeEnum.IDEA_GENERATE.matches(createMode)`：

1. 组装与门户类似的 skill-meta（含 instruction、toolIds、无 dataset 时 fetchMode=1）
2. `processDescGenerateClient.writeSkillMetaJson(...)`
3. 主档 `create_state` 置为创建中（与门户 `CREATING` 一致），`saveProperty` 写入 instruction
4. **不要**要求 `processDesc`；有 tar 的编辑覆盖仍可走现有 import 写盘逻辑仅当 `PACKAGE_IMPORT` 或 assist

可优先委托/复用 `FunctionPortalCreateService` 内已有写 meta、resolveCreateSkillSkillId 的私有能力：若无法复用，在 Manage Impl 内按门户实现拷贝最小必要代码（禁止大范围重构门户）。

`buildSaveResponse` 已返回 `createSkillSkillId`；确保 IDEA_GENERATE 新建也返回该字段。

- [ ] **Step 4: 工具模式资源绑定**

确保 `normalizeAndValidateManageResourceBinding` 在仅 `toolIds` 时设为「仅工具」；工具模式前端不传 dataset。

- [ ] **Step 5: 本地验证**

1. 导入路径：带 tar 新建仍成功，`createMode=2`
2. 工具路径：无 tar + toolIds + instruction → `createMode=1`，返回 `createSkillSkillId`
3. 名单外用户 `ownerType=1` 新建 → fail「您没有权限创建系统级技能」
4. 名单外编辑已有系统技能 → 仍可成功（不校验名单）

- [ ] **Step 6: Commit**

```bash
git add core/src/main/java/com/nxin/chatbot/digital/service/impl/function/ManageStandardSkillCreateServiceImpl.java
git commit -m "feat: 管理端支持工具提示词创建并校验系统技能名单"
```

---

### Task 4: 前端 API 封装

**Files:**
- Modify: `d:\code\nxin-manage-back-ui\src\api\digital\functionGeneration.ts`
- Reuse: `d:\code\nxin-manage-back-ui\src\api\digital\skill.ts` 的 `reqGetPageList`

**Interfaces:**
- Produces: `reqManageStandardCreatePermissions()` → Promise，data 含 `registerPersonSkill` / `registerSystemSkill`

- [ ] **Step 1: 增加 API**

```ts
export function reqManageStandardCreatePermissions() {
  return request({
    url: '/api/manage/v1/function/detail/standard/create-permissions',
    method: 'get',
  })
}
```

工具列表继续：

```ts
import { reqGetPageList } from '@/api/digital/skill'
// pageNum/pageSize/name 关键字，status 启用态按工具管理页同参
```

- [ ] **Step 2: Commit（nxin-manage-back-ui）**

```bash
git add src/api/digital/functionGeneration.ts
git commit -m "feat: 管理端技能创建权限 API"
```

---

### Task 5: ToolPickerPanel

**Files:**
- Create: `nxin-manage-back-ui/src/views/digital/function/generation/components/ToolPickerPanel.vue`
- Reference UI: `nxin-home/src/views/brain/skill-detail/components/EnterpriseDataPanel.vue`（仅工具区：搜索、树/列表、选中上限）

**Interfaces:**
- Props: `modelValue: Array<{ value: string|number; label: string; ... }>`（或 `selectedTools`）
- Emits: `update:modelValue` / `change`
- Loads: `reqGetPageList`（启用工具；分页或一次拉够用页大小，支持名称搜索）

- [ ] **Step 1: 实现面板**

要点：
- 标题「工具」、搜索框、可选列表、已选展示、移除
- `toolLimit` 与门户一致（读 EnterpriseDataPanel 默认上限，如 20）
- 选中 value = 工具数字 id（`Number`）
- 无企业数据 Tab/树

- [ ] **Step 2: 页面内临时挂载验证可勾选**（或在 Task 7 一并挂）

- [ ] **Step 3: Commit**

```bash
git add src/views/digital/function/generation/components/ToolPickerPanel.vue
git commit -m "feat: 管理端技能创建工具选择面板"
```

---

### Task 6: PromptEditorPanel（Vue3 移植）

**Files:**
- Create: `nxin-manage-back-ui/src/views/digital/function/generation/components/PromptEditorPanel.vue`
- Reference: `nxin-home/src/views/brain/skill-detail/components/PromptEditorPanel.vue`
- Detail API for regenerate check: `reqManageStandardSkillDetail`

**Interfaces:**
- Props: `modelValue`（prompt 字符串）、`selectedTools`、`saving`、`skillCode`、`processSummary`（可选）
- Emits: `update:modelValue`、`save`、`remove-tool`
- 行为：锁行展示已选工具；保存点击时若已有生成文档则弹「重新生成」确认，再 `$emit('save')`

- [ ] **Step 1: 移植核心模板与脚本到 `<script setup lang="ts">`**

适配：
- `el-dialog` 的 `v-model`（Element Plus）替换 Vue2 `.sync`
- 详情用 `reqManageStandardSkillDetail(code)` 判断是否已有 process（字段对齐 manage detail：`processDescEmpty` / `hiddenPromptArea` / `processSummary`）
- 文案「请在左侧选择工具」（去掉企业数据）

- [ ] **Step 2: 样式尽量复用门户 SCSS，改 class 前缀避免全局污染**

- [ ] **Step 3: Commit**

```bash
git add src/views/digital/function/generation/components/PromptEditorPanel.vue
git commit -m "feat: 管理端技能提示词编辑面板"
```

---

### Task 7: generation/index.vue 双模式编排

**Files:**
- Modify: `nxin-manage-back-ui/src/views/digital/function/generation/index.vue`
- Optional: `shared.ts` 增加 `fetchManageToolPage`

**Interfaces:**
- Consumes: Tasks 4–6 组件与 API；现有 `reqManageStandardSkillSave` / `Publish` / `FileEditorPanel` / `SkillRunChatPanel`

- [ ] **Step 1: 状态**

```ts
type CreateUiMode = 'import' | 'tool'
const createUiMode = ref<CreateUiMode>('import')
const selectedTools = ref<Array<{ value: number; label: string }>>([])
const typeOptions = ref([
  { label: '个人', value: 2, disabled: false },
  { label: '系统', value: 1, disabled: true },
])
```

挂载时调 `reqManageStandardCreatePermissions`，设系统项 `disabled: !data.registerSystemSkill`。  
assist 模式：强制 `createUiMode='import'`，不显示模式切换。

- [ ] **Step 2: 模板**

- 非 assist：Radio「导入创建 | 工具创建」；切换前若另一侧脏数据，`ElMessageBox.confirm` 后丢弃草稿
- `v-show="createUiMode==='import'"`：取数方式 + `FileEditorPanel`
- `v-show="createUiMode==='tool'"`：隐藏取数方式；`ToolPickerPanel` + `PromptEditorPanel`；`datasetFetchMode` 保持 `LEGACY`
- `SkillRunChatPanel` 两模式共用

- [ ] **Step 3: 保存**

**导入模式**：保持现有 `handleSave`（必须 base64 tar）。

**工具模式**（`PromptEditorPanel @save`）：

```ts
async function handleToolModeSave() {
  if (!selectedTools.value.length) {
    modal?.msgWarning('请至少选择一个工具')
    return
  }
  if (!form.prompt?.trim()) {
    modal?.msgWarning('请填写技能提示词')
    return
  }
  // payload：无 processDesc；toolIds；instruction=form.prompt；
  // resourceBindType 可省略由后端推断；datasetFetchMode 仅新建传 1；
  // 成功后若返回 createSkillSkillId，按门户发试跑生成消息（对齐 home skill-detail handleSave）
}
```

门户生成触发文案参考：

`nxin-home/.../skill-detail/index.vue` 中 `使用技能脚本先处理/workspace/skills/${englishName}/skill-meta.json...`

管理端工具模式应使用**同款门户生成指令**（不要用当前导入页「已有 SKILL.md 再测」的文案），否则 CREATING 状态无法正确生成。

- [ ] **Step 4: 详情回显**

`getDetail` 后：
- `toolIds`/`tools` 非空 → `createUiMode='tool'`，回填 selectedTools 与 prompt
- 否则 → `import`
- `ownerType` 回填；若已是系统技能，系统选项保持可选（编辑不因名单禁用）

- [ ] **Step 5: 发布**

沿用现有 `handlePublish`；工具模式须先保存拿到 code / createSkillSkillId。

- [ ] **Step 6: 手工验收（对照 spec §9）**

1. 个人导入/工具均可建  
2. 名单外不能新建系统  
3. 工具绑定落库  
4. 提示词保存→试跑生成→可发布  
5. 导入与 assist 回归  

- [ ] **Step 7: Commit**

```bash
git add src/views/digital/function/generation/
git commit -m "feat: 管理端技能创建支持导入与工具双模式"
```

---

### Task 8: 文档与配置说明

**Files:**
- Modify: `docs/superpowers/specs/2026-07-20-manage-skill-create-via-tools-design.md`（状态改为已落地/实现中）
- Optional note in `docs/sdd/digital/function/技能创建接口（导入的方式）.md`：补充工具路径与 `create-permissions`、Apollo key

- [ ] **Step 1: 在设计/接口文档增加运维说明**

Apollo `ai.brain.architecture.privileges.config` → `skillConfig.manage.system.skill.creator.bo.ids` 示例：

```json
"manage.system.skill.creator.bo.ids": "10001,10002"
```

点分隔 key；值为逗号分隔字符串；trim 后解析，忽略空段与非数字。

- [ ] **Step 2: Commit（agenticorcha-console-service docs）**

```bash
git add docs/
git commit -m "docs: 管理端工具创建技能实现说明与 Apollo 配置"
```

---

## Spec coverage checklist

| Spec 项 | Task |
|---------|------|
| 双模式 UI | 7 |
| 工具+提示词对齐门户 | 5, 6, 7 |
| 工具管理 pageList | 5 |
| 不做企业数据 | 5, 7 |
| 个人默认 / 系统 Apollo 名单 | 1, 2, 3, 7 |
| 名单仅约束新建 | 3 |
| 取数方式：工具隐藏、导入保留 | 7 |
| create-permissions API | 2, 4 |
| save IDEA_GENERATE + 导入 | 3, 7 |
| assist 不动 | 7 |
| 验收 §9 | 7 Step 6 |

## Self-review notes

- 无 TBD：重生走「再 save + 门户同款试跑指令」，endpoint 即现有 `/standard/saveAndUpdate`。
- 现网 `assertOwnerCreateAllowed` 抛错已被注释，本计划用 Apollo 名单真正生效，避免继续空校验。
- 前端生成指令必须与门户 CREATING 流程一致，避免误用导入页测试文案。
