# 门户技能删除与 personal 同名复活 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 为门户技能创建模块增加 `POST /delete`（系统级物理删 / 个人级逻辑删），并在 `saveAndUpdate` 支持个人级同名已删技能自动复活为 update。

**Architecture:** 业务集中在 `FunctionPortalCreateServiceImpl`：删除前多层校验（归属、`version_type`、数字人、系统级 UniSphere），按 `owner_type` 分支执行物理或逻辑删除，统一 `publishDeleted` + `evictFunctionDetailWriteCaches`。个人级同名复活在 `saveAndUpdate` 入口将无 `code` 请求转为带 `code` 的 update，沿用原 `english_name`。

**Tech Stack:** Java 21、Spring Boot 3.5、MyBatis、JUnit 5 + Mockito、Gradle

**关联 spec：** [2026-06-23-portal-skill-delete-design.md](./2026-06-23-portal-skill-delete-design.md)

---

## 文件变更一览

| 文件 | 操作 | 职责 |
|------|------|------|
| `FunctionPortalCreateService.java` | Modify | 声明 `deleteSkill` |
| `FunctionPortalCreateServiceImpl.java` | Modify | 删除实现 + 复活逻辑 + 私有校验 |
| `FunctionCreatePortalController.java` | Modify | `POST /delete` 入口 |
| `FunctionPortalCreateServiceImplTest.java` | Create | Mockito 单测（校验分支） |
| `docs/sdd/integration/portal-api/frontend-skill-save-async-generation-api.md` | Modify | 补充删除接口说明 |

**不改：** `FunctionDetailServiceImpl#deleteFunction`、nxin-manage-back-ui、DB DDL。

---

## Task 1: Service 接口声明

**Files:**
- Modify: `core/src/main/java/com/nxin/chatbot/digital/service/function/FunctionPortalCreateService.java`

- [ ] **Step 1: 新增方法签名**

在接口末尾增加：

```java
/**
 * 门户删除技能：系统级物理删，个人级逻辑删（state=-1）。
 *
 * @param code 技能系统 code
 * @param boId 当前登录用户 boId
 */
SysResult<?> deleteSkill(String code, Long boId);
```

- [ ] **Step 2: 编译检查**

Run: `cd d:\code\agenticorcha-console-service && .\gradlew.bat :core:compileJava`
Expected: BUILD SUCCESSFUL（实现类暂可 stub 或同 Task 2 一并提交）

---

## Task 2: 删除校验与执行（Service 实现）

**Files:**
- Modify: `core/src/main/java/com/nxin/chatbot/digital/service/impl/function/FunctionPortalCreateServiceImpl.java`

- [ ] **Step 1: 注入依赖**

在类字段区新增（若尚未存在）：

```java
@Resource
private DigitalFunctionDao digitalFunctionDao;

@Resource
private AssociateHumanService associateHumanService;

@Resource
private RedisCache redisCache;
```

确认已有：`functionExternalBindingService`、`functionChangedEventPublisher`、`functionExternalBindingDao`。

- [ ] **Step 2: 实现 `deleteSkill` 主流程**

```java
@Override
@Transactional(rollbackFor = Exception.class)
public SysResult<?> deleteSkill(String code, Long boId) {
    if (boId == null) {
        return SysResult.fail("用户未登录");
    }
    String trimmedCode = StringUtils.trimToNull(code);
    if (trimmedCode == null) {
        return SysResult.fail("code不能为空");
    }
    logger.info("[portal-delete] start boId={}, code={}", boId, trimmedCode);

    FunctionDetail detail = functionDetailDao.selectByCode(trimmedCode);
    if (detail == null) {
        logger.info("[portal-delete] idempotent, record not found, code={}", trimmedCode);
        return SysResult.success();
    }
    if (FunctionDetailStateEnum.DELETED.matches(detail.getState())) {
        logger.info("[portal-delete] idempotent, already deleted, code={}", trimmedCode);
        return SysResult.success();
    }

    Optional<String> validateErr = validatePortalDeleteAllowed(detail, boId);
    if (validateErr.isPresent()) {
        logger.warn("[portal-delete] rejected, code={}, reason={}", trimmedCode, validateErr.get());
        return SysResult.fail(validateErr.get());
    }

    Long functionId = detail.getId();
    Integer ownerType = detail.getOwnerType();
    if (ownerType != null && ownerType == ConstantsSystem.FUNCTION_OWNER_TYPE_SYSTEM) {
        physicalDeletePortalFunction(detail, trimmedCode, functionId);
        logger.info("[portal-delete] physical done, boId={}, code={}, functionId={}", boId, trimmedCode, functionId);
    } else {
        logicalDeletePortalFunction(detail, trimmedCode, functionId, boId);
        logger.info("[portal-delete] logical done, boId={}, code={}, functionId={}", boId, trimmedCode, functionId);
    }
    return SysResult.success();
}
```

- [ ] **Step 3: 私有校验 `validatePortalDeleteAllowed`**

```java
/**
 * 门户删除准入校验；通过返回 empty，失败返回用户可见文案。
 */
private Optional<String> validatePortalDeleteAllowed(FunctionDetail detail, Long operatorBoId) {
    if (detail == null) {
        return Optional.of("技能不存在");
    }
    Integer versionType = detail.getVersionType();
    if (versionType == null || !FunctionVersionTypeEnum.STANDARD.matches(versionType)) {
        return Optional.of("暂不支持删除该版本技能");
    }
    Integer ownerType = detail.getOwnerType();
    if (ownerType == null) {
        ownerType = ConstantsSystem.FUNCTION_OWNER_TYPE_SYSTEM;
    }
    if (ownerType != ConstantsSystem.FUNCTION_OWNER_TYPE_SYSTEM
        && ownerType != ConstantsSystem.FUNCTION_OWNER_TYPE_USER) {
        return Optional.of("数据归属类型无效");
    }
    if (ownerType == ConstantsSystem.FUNCTION_OWNER_TYPE_USER) {
        String ownerId = detail.getOwnerId();
        if (StringUtils.isBlank(ownerId) || !ownerId.equals(String.valueOf(operatorBoId))) {
            return Optional.of("您没有权限删除该技能");
        }
    } else {
        Long createBoId = detail.getCreateBoId();
        if (createBoId == null || !createBoId.equals(operatorBoId)) {
            return Optional.of("您没有权限删除该技能");
        }
        List<FunctionExternalBinding> uniSphereBindings = functionExternalBindingService.listActive(
            detail.getId(), ConstantsSystem.FUNCTION_EXTERNAL_BINDING_TYPE_UNISPHERE);
        if (!CollectionUtils.isEmpty(uniSphereBindings)) {
            return Optional.of("该技能已注册权限中心，无法删除");
        }
    }
    return assertNotBoundToDigitalHuman(detail.getCode());
}

private Optional<String> assertNotBoundToDigitalHuman(String functionCode) {
    List<DigitalFunction> digitalFunctions = digitalFunctionDao.selectByFunctionCode(functionCode);
    if (CollectionUtils.isEmpty(digitalFunctions)) {
        return Optional.empty();
    }
    String humanIdStr = digitalFunctions.stream()
        .map(item -> item.getHumanId().toString())
        .distinct()
        .collect(Collectors.joining(","));
    return Optional.of(String.format("该技能绑定了数字人:%s，请先解除绑定后再删除", humanIdStr));
}
```

补充 import：`com.nxin.chatbot.digital.dao.DigitalFunctionDao`、`com.nxin.chatbot.digital.domain.function.DigitalFunction`、`com.nxin.chatbot.digital.service.AssociateHumanService`。

- [ ] **Step 4: 系统级物理删除**

```java
private void physicalDeletePortalFunction(FunctionDetail detail, String code, Long functionId) {
    functionChangedEventPublisher.publishDeleted(detail);
    functionDetailDao.deleteByCode(code);
    functionPropertyService.deleteByFunctionId(functionId);
    associateHumanService.deleteByBusinessIdAndType(functionId, 1);
    functionRelationDao.deleteByFunctionIdAndRelationType(functionId, HOMEPAGE_FUNCTION_RELATION_TYPE);
    functionSkillDao.deleteByFunctionId(functionId);
    functionExternalBindingDao.deleteAllByFunctionIdAndBindingType(
        functionId, ConstantsSystem.FUNCTION_EXTERNAL_BINDING_TYPE_DATASET);
    functionExternalBindingDao.deleteAllByFunctionIdAndBindingType(
        functionId, ConstantsSystem.FUNCTION_EXTERNAL_BINDING_TYPE_UNISPHERE);
    functionExternalBindingService.evictActiveBindingCacheForFunctionId(functionId);
    redisCache.deleteObject(RedisConstants.MAX_ORDER_BY_TYPE + "function_detail");
    cacheManageService.evictFunctionDetailWriteCaches(code, functionId);
}
```

- [ ] **Step 5: 个人级逻辑删除**

```java
private void logicalDeletePortalFunction(FunctionDetail detail, String code, Long functionId, Long boId) {
    functionChangedEventPublisher.publishDeleted(detail);
    FunctionDetail patch = new FunctionDetail();
    patch.setId(functionId);
    patch.setState(FunctionDetailStateEnum.DELETED.getCode());
    patch.setUpdateBoId(boId);
    patch.setUpdateTime(new Date());
    functionDetailDao.updateByPrimaryKeySelective(patch);
    cacheManageService.evictFunctionDetailWriteCaches(code, functionId);
}
```

- [ ] **Step 6: 编译**

Run: `.\gradlew.bat :core:compileJava`
Expected: BUILD SUCCESSFUL

---

## Task 3: Controller 入口

**Files:**
- Modify: `core/src/main/java/com/nxin/chatbot/digital/controller/function/FunctionCreatePortalController.java`

- [ ] **Step 1: 新增删除接口**

在 `publishSkill` 方法后增加：

```java
/**
 * 删除技能：系统级物理删，个人级逻辑删（state=-1）。
 */
@PostMapping("/delete")
public SysResult<?> deleteSkill(@RequestBody JSONObject param, HttpServletRequest request) {
    Long loginUserBoId = getLoginUserBoId(request);
    if (null == loginUserBoId) {
        return SysResult.fail("用户未登录");
    }
    String code = param == null ? null : StringUtils.trimToNull(param.getString("code"));
    if (code == null) {
        return SysResult.fail("code不能为空");
    }
    logger.info("deleteSkill() boId={}, code={}", loginUserBoId, code);
    return functionPortalSaveService.deleteSkill(code, loginUserBoId);
}
```

- [ ] **Step 2: 编译**

Run: `.\gradlew.bat :core:compileJava`
Expected: BUILD SUCCESSFUL

---

## Task 4: `saveAndUpdate` 个人同名复活

**Files:**
- Modify: `core/src/main/java/com/nxin/chatbot/digital/service/impl/function/FunctionPortalCreateServiceImpl.java`（`saveAndUpdate` 方法开头）

- [ ] **Step 1: 在 `isNew` 判定后插入复活逻辑**

将：

```java
boolean isNew = StringUtils.isBlank(request.getCode());
logger.info("[portal-save] start boId={}, isNew={}, code={}, name={}",
    boId, isNew, request.getCode(), request.getName());
```

替换为：

```java
boolean isNew = StringUtils.isBlank(request.getCode());
// 个人级：同名且已逻辑删 → 自动转 update 复活，保留 english_name
if (isNew && StringUtils.isNotBlank(request.getName())) {
    isNew = !tryReviveDeletedPersonalSkillByName(request, boId);
}
logger.info("[portal-save] start boId={}, isNew={}, code={}, name={}",
    boId, isNew, request.getCode(), request.getName());
```

- [ ] **Step 2: 新增私有方法**

```java
/**
 * 个人级同名复活：命中 state=-1 时将 request.code 设为原 code 并返回 true。
 */
private boolean tryReviveDeletedPersonalSkillByName(SkillSaveRequest request, Long boId) {
    int ownerType = resolveOwnerType(request.getOwnerType());
    if (ownerType != ConstantsSystem.FUNCTION_OWNER_TYPE_USER) {
        return false;
    }
    String ownerId = resolveOwnerId(ownerType, boId);
    FunctionDetail deleted = functionDetailDao.selectByNameAndOwner(
        request.getName(), ownerType, ownerId, null);
    if (deleted == null || !FunctionDetailStateEnum.DELETED.matches(deleted.getState())) {
        return false;
    }
    request.setCode(deleted.getCode());
    logger.info("[portal-save] revive deleted personal skill, boId={}, name={}, code={}",
        boId, request.getName(), deleted.getCode());
    return true;
}
```

- [ ] **Step 3: 编译**

Run: `.\gradlew.bat :core:compileJava`
Expected: BUILD SUCCESSFUL

---

## Task 5: 单元测试

**Files:**
- Create: `core/src/test/java/com/nxin/chatbot/digital/service/impl/function/FunctionPortalCreateServiceImplTest.java`

- [ ] **Step 1: 编写测试类**

```java
package com.nxin.chatbot.digital.service.impl.function;

import com.nxin.chatbot.common.constants.ConstantsSystem;
import com.nxin.chatbot.digital.dao.DigitalFunctionDao;
import com.nxin.chatbot.digital.dao.FunctionDetailDao;
import com.nxin.chatbot.digital.domain.function.DigitalFunction;
import com.nxin.chatbot.digital.domain.function.FunctionDetail;
import com.nxin.chatbot.digital.enums.FunctionDetailStateEnum;
import com.nxin.chatbot.digital.enums.FunctionVersionTypeEnum;
import com.nxin.chatbot.digital.event.FunctionChangedEventPublisher;
import com.nxin.chatbot.digital.service.AssociateHumanService;
import com.nxin.chatbot.digital.service.CacheManageService;
import com.nxin.chatbot.digital.service.function.FunctionExternalBindingService;
import com.nxin.chatbot.digital.service.function.FunctionPropertyService;
import com.nxin.common.entity.SysResult;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Collections;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FunctionPortalCreateServiceImplTest {

    private static final Long BO_ID = 10001L;
    private static final String CODE = "abc123";

    @Mock
    private FunctionDetailDao functionDetailDao;
    @Mock
    private DigitalFunctionDao digitalFunctionDao;
    @Mock
    private FunctionExternalBindingService functionExternalBindingService;
    @Mock
    private FunctionChangedEventPublisher functionChangedEventPublisher;
    @Mock
    private CacheManageService cacheManageService;
    @Mock
    private FunctionPropertyService functionPropertyService;
    @Mock
    private AssociateHumanService associateHumanService;

    @InjectMocks
    private FunctionPortalCreateServiceImpl functionPortalCreateService;

    @Test
    void deleteSkill_shouldFailWhenVersionTypeNotStandard() {
        FunctionDetail detail = baseDetail();
        detail.setVersionType(FunctionVersionTypeEnum.COMPATIBLE.getCode());
        when(functionDetailDao.selectByCode(CODE)).thenReturn(detail);

        SysResult<?> result = functionPortalCreateService.deleteSkill(CODE, BO_ID);

        Assertions.assertNotEquals(0, result.getCode());
        Assertions.assertEquals("暂不支持删除该版本技能", result.getMsg());
        verify(functionChangedEventPublisher, never()).publishDeleted(any());
    }

    @Test
    void deleteSkill_shouldFailWhenPersonalOwnerMismatch() {
        FunctionDetail detail = baseDetail();
        detail.setOwnerType(ConstantsSystem.FUNCTION_OWNER_TYPE_USER);
        detail.setOwnerId("99999");
        when(functionDetailDao.selectByCode(CODE)).thenReturn(detail);

        SysResult<?> result = functionPortalCreateService.deleteSkill(CODE, BO_ID);

        Assertions.assertEquals("您没有权限删除该技能", result.getMsg());
    }

    @Test
    void deleteSkill_shouldFailWhenBoundToDigitalHuman() {
        FunctionDetail detail = baseDetail();
        detail.setOwnerType(ConstantsSystem.FUNCTION_OWNER_TYPE_USER);
        detail.setOwnerId(String.valueOf(BO_ID));
        when(functionDetailDao.selectByCode(CODE)).thenReturn(detail);
        DigitalFunction df = new DigitalFunction();
        df.setHumanId(88L);
        when(digitalFunctionDao.selectByFunctionCode(CODE)).thenReturn(List.of(df));

        SysResult<?> result = functionPortalCreateService.deleteSkill(CODE, BO_ID);

        Assertions.assertTrue(result.getMsg().contains("绑定了数字人"));
    }

    @Test
    void deleteSkill_shouldIdempotentWhenAlreadyDeleted() {
        FunctionDetail detail = baseDetail();
        detail.setState(FunctionDetailStateEnum.DELETED.getCode());
        when(functionDetailDao.selectByCode(CODE)).thenReturn(detail);

        SysResult<?> result = functionPortalCreateService.deleteSkill(CODE, BO_ID);

        Assertions.assertEquals(0, result.getCode());
        verify(functionChangedEventPublisher, never()).publishDeleted(any());
        verify(functionDetailDao, never()).updateByPrimaryKeySelective(any());
    }

    @Test
    void deleteSkill_shouldLogicalDeletePersonalSkill() {
        FunctionDetail detail = baseDetail();
        detail.setId(1L);
        detail.setOwnerType(ConstantsSystem.FUNCTION_OWNER_TYPE_USER);
        detail.setOwnerId(String.valueOf(BO_ID));
        when(functionDetailDao.selectByCode(CODE)).thenReturn(detail);
        when(digitalFunctionDao.selectByFunctionCode(CODE)).thenReturn(Collections.emptyList());

        SysResult<?> result = functionPortalCreateService.deleteSkill(CODE, BO_ID);

        Assertions.assertEquals(0, result.getCode());
        verify(functionChangedEventPublisher).publishDeleted(detail);
        verify(functionDetailDao).updateByPrimaryKeySelective(any(FunctionDetail.class));
        verify(cacheManageService).evictFunctionDetailWriteCaches(eq(CODE), eq(1L));
        verify(functionDetailDao, never()).deleteByCode(any());
    }

    private static FunctionDetail baseDetail() {
        FunctionDetail detail = new FunctionDetail();
        detail.setCode(CODE);
        detail.setVersionType(FunctionVersionTypeEnum.STANDARD.getCode());
        detail.setState(FunctionDetailStateEnum.PUBLISHED.getCode());
        return detail;
    }
}
```

说明：`FunctionPortalCreateServiceImpl` 依赖较多，若 `@InjectMocks` 因未 mock 的 `@Resource` 字段 NPE，对测试中用到的 DAO 补 `@Mock`，或对 `deleteSkill` 相关私有方法通过 package-visible 测试入口；优先保证上述 5 个用例可跑通。

- [ ] **Step 2: 运行测试**

Run: `.\gradlew.bat :core:test --tests "com.nxin.chatbot.digital.service.impl.function.FunctionPortalCreateServiceImplTest"`
Expected: BUILD SUCCESSFUL，5 tests passed

- [ ] **Step 3: Commit（可选，按团队节奏）**

```bash
git add core/src/test/java/com/nxin/chatbot/digital/service/impl/function/FunctionPortalCreateServiceImplTest.java
git commit -m "test: portal skill delete validation cases"
```

---

## Task 6: 接口文档

**Files:**
- Modify: `docs/sdd/integration/portal-api/frontend-skill-save-async-generation-api.md`

- [ ] **Step 1: 在「保存/发布」章节后增加删除接口**

```markdown
### 删除技能

| 项 | 说明 |
|----|------|
| 路径 | `POST /api/portal/v1/skill/create/delete` |
| 请求体 | `{ "code": "技能 code" }` |
| 行为 | 系统级（owner_type=1）物理删；个人级（owner_type=2）逻辑删 state=-1 |
| 权限 | 系统级须 create_bo_id=当前用户且无权限中心绑定；个人级须 owner_id=当前用户 |
| 限制 | 仅 version_type=2；已绑定数字人不可删 |
| 幂等 | 记录不存在或已 state=-1 时返回成功 |

个人级删除后，再次保存**同名**技能（无 code）将自动复活原记录（走 update，english_name 不变）。
```

- [ ] **Step 2: Commit（可选）**

```bash
git add docs/sdd/integration/portal-api/frontend-skill-save-async-generation-api.md
git commit -m "docs: portal skill delete API"
```

---

## Task 7: 全量验证

- [ ] **Step 1: 全模块编译与测试**

Run: `.\gradlew.bat :core:compileJava :core:test`
Expected: BUILD SUCCESSFUL

- [ ] **Step 2: 本地冒烟（需 CAS 登录环境）**

| # | 操作 | 预期 |
|---|------|------|
| 1 | 个人级技能 `POST /delete` `{code}` | success；DB `state=-1` |
| 2 | 再次 `POST /delete` 同 code | success（幂等） |
| 3 | `POST /saveAndUpdate` 同名无 code | success；同一 code；`english_name` 未变 |
| 4 | 系统级自建技能 delete | 行物理消失；同名新建成功 |
| 5 | 绑定数字人后 delete | fail，含数字人 id |
| 6 | 系统级已注册 UniSphere 后 delete | fail |

---

## Spec 覆盖自检

| Spec 章节 | 对应 Task |
|-----------|-----------|
| §2 API 契约 | Task 3 |
| §3 删除校验 | Task 2 Step 3 |
| §4.1 系统物理删 | Task 2 Step 4 |
| §4.2 个人逻辑删 | Task 2 Step 5 |
| §4.3 幂等与事件 | Task 2 + Task 5 |
| §5 缓存 | Task 2 Step 4/5 |
| §6 同名复活 | Task 4 |
| §9 测试要点 | Task 5 + Task 7 |

无 TBD / 占位项。
