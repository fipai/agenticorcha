# 技能订阅（function_subscribe）Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 在 agenticorcha-console-service 落地技能订阅明细表、汇总表、门户订阅/退订/状态/计数 API，与权限中心解耦；现有列表接口本期不改。

**Architecture:** `function_subscribe` 存四元组订阅行；`function_subscribe_stat` 维护 `user_dedup_count` 与 `subscribe_row_count`；`FunctionSubscribeService` 在写路径同事务更新两表；匹配策略 `ALL_CONTEXT`（默认）/ `USER_ONLY`（Apollo 可切换）；门户 `FunctionSubscribePortalController` 暴露 6 个 POST 接口。

**Tech Stack:** Java 21、Spring Boot 3.5、MyBatis XML、JUnit 5 + Mockito、FastJSON2、`SysResult`

**设计文档：** [2026-06-26-function-subscribe-design.md](../specs/2026-06-26-function-subscribe-design.md)

**SQL 脚本：** [2026-06-26-skill-subscribe.sql](../../../sql/sqlupdate/2026/2026-06-26-skill-subscribe.sql)

---

## 文件结构

| 文件 | 职责 |
|------|------|
| `common/constants/ConstantsSystem.java` | 订阅 status、批量上限、Apollo key |
| `digital/enums/FunctionSubscribeMatchModeEnum.java` | 匹配策略枚举 |
| `digital/domain/function/FunctionSubscribe.java` | 明细实体 |
| `digital/domain/function/FunctionSubscribeStat.java` | 汇总实体 |
| `digital/domain/param/FunctionSubscribeCommandParam.java` | 写操作入参 |
| `digital/domain/param/FunctionSubscribeQueryParam.java` | 读操作入参（含 batch） |
| `digital/vo/FunctionSubscribeStatusVo.java` | 状态响应 |
| `digital/vo/FunctionSubscribeCountVo.java` | 计数响应 |
| `digital/dao/FunctionSubscribeDao.java` + `sqlmap/.../FunctionSubscribeDao.xml` | 明细 CRUD / 存在性查询 |
| `digital/dao/FunctionSubscribeStatDao.java` + `sqlmap/.../FunctionSubscribeStatDao.xml` | 汇总读写 / 增量 |
| `digital/service/function/FunctionSubscribeService.java` | 服务接口 |
| `digital/service/impl/function/FunctionSubscribeServiceImpl.java` | 订阅编排 + stat 维护 |
| `digital/controller/function/FunctionSubscribePortalController.java` | 门户 API |
| `core/src/test/.../FunctionSubscribeServiceImplTest.java` | 单元测试 |
| `http/FunctionSubscribePortalController.http` | 联调样例 |

---

### Task 1: 常量与枚举

**Files:**
- Modify: `core/src/main/java/com/nxin/chatbot/common/constants/ConstantsSystem.java`
- Create: `core/src/main/java/com/nxin/chatbot/digital/enums/FunctionSubscribeMatchModeEnum.java`

- [ ] **Step 1: 在 `ConstantsSystem` 增加订阅常量**

在 `FUNCTION_OWNER_TYPE_*` 附近追加：

```java
/** function_subscribe.status：0 已取消 */
public static final byte FUNCTION_SUBSCRIBE_STATUS_CANCELLED = 0;
/** function_subscribe.status：1 有效 */
public static final byte FUNCTION_SUBSCRIBE_STATUS_ACTIVE = 1;
/** 批量计数/状态 functionIds 上限 */
public static final int FUNCTION_SUBSCRIBE_BATCH_MAX_SIZE = 100;
/** Apollo：订阅匹配策略，见 FunctionSubscribeMatchModeEnum */
public static final String FUNCTION_SUBSCRIBE_MATCH_MODE_APOLLO_KEY = "function.subscribe.match.mode";
```

- [ ] **Step 2: 新建匹配策略枚举**

```java
package com.nxin.chatbot.digital.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum FunctionSubscribeMatchModeEnum {
    ALL_CONTEXT("ALL_CONTEXT"),
    USER_ONLY("USER_ONLY");

    private final String code;

    public static FunctionSubscribeMatchModeEnum resolve(String code) {
        if (code == null) {
            return ALL_CONTEXT;
        }
        for (FunctionSubscribeMatchModeEnum e : values()) {
            if (e.code.equalsIgnoreCase(code.trim())) {
                return e;
            }
        }
        return ALL_CONTEXT;
    }
}
```

- [ ] **Step 3: 编译**

Run: `./gradlew.bat :core:compileJava`
Expected: BUILD SUCCESSFUL

---

### Task 2: 领域实体

**Files:**
- Create: `core/src/main/java/com/nxin/chatbot/digital/domain/function/FunctionSubscribe.java`
- Create: `core/src/main/java/com/nxin/chatbot/digital/domain/function/FunctionSubscribeStat.java`

- [ ] **Step 1: 创建 `FunctionSubscribe`**

字段与表一致：`id, functionId, userId, enterpriseId, groupId, status(Byte), createBy, createTime, updateBy, updateTime`；`@Data`，`Serializable`，类注释指向 `function_subscribe`。

- [ ] **Step 2: 创建 `FunctionSubscribeStat`**

字段：`id, functionId, userDedupCount, subscribeRowCount, updateTime`；类注释指向 `function_subscribe_stat`。

- [ ] **Step 3: 编译**

Run: `./gradlew.bat :core:compileJava`

---

### Task 3: FunctionSubscribeDao + XML

**Files:**
- Create: `core/src/main/java/com/nxin/chatbot/digital/dao/FunctionSubscribeDao.java`
- Create: `core/src/main/resources/sqlmap/digital/FunctionSubscribeDao.xml`

- [ ] **Step 1: Dao 接口方法**

```java
package com.nxin.chatbot.digital.dao;

import com.nxin.chatbot.digital.domain.function.SkillSubscribe;
import org.apache.ibatis.annotations.Param;
import java.util.Collection;
import java.util.List;

public interface FunctionSubscribeDao {
    FunctionSubscribe selectByUniqueKey(@Param("functionId") Long functionId,
        @Param("userId") Long userId, @Param("enterpriseId") Long enterpriseId,
        @Param("groupId") Long groupId);

    int insertSelective(FunctionSubscribe row);

    int updateByPrimaryKeySelective(FunctionSubscribe row);

    /** 该用户在该技能下有效订阅行数（含 enterprise/group 维度） */
    int countActiveByFunctionIdAndUserId(@Param("functionId") Long functionId,
        @Param("userId") Long userId);

    int existsActiveAllContext(@Param("functionId") Long functionId, @Param("userId") Long userId,
        @Param("enterpriseId") Long enterpriseId, @Param("groupId") Long groupId);

    int existsActiveUserOnly(@Param("functionId") Long functionId, @Param("userId") Long userId);

    List<FunctionSubscribe> selectActiveByUserAndFunctionIds(@Param("userId") Long userId,
        @Param("enterpriseId") Long enterpriseId, @Param("groupId") Long groupId,
        @Param("functionIds") Collection<Long> functionIds);
}
```

- [ ] **Step 2: XML `BaseResultMap` + 上述 SQL**

namespace = Dao 全限定名。`status = 1` 使用 `ConstantsSystem.FUNCTION_SUBSCRIBE_STATUS_ACTIVE` 对应字面量 `1`。

`selectByUniqueKey`：按四元组查一行（不限 status，供 upsert 判断）。

`countActiveByFunctionIdAndUserId`：

```sql
SELECT COUNT(1) FROM function_subscribe
WHERE function_id = #{functionId} AND user_id = #{userId} AND status = 1
```

`existsActiveAllContext` / `existsActiveUserOnly`：返回 `COUNT(1) > 0` 或 `SELECT 1 ... LIMIT 1` 映射为 int。

`selectActiveByUserAndFunctionIds`：`user_id = ? AND function_id IN (...) AND enterprise_id = ? AND group_id = ? AND status = 1`（供 ALL_CONTEXT 批量 status）。

- [ ] **Step 3: 编译**

Run: `./gradlew.bat :core:compileJava`

---

### Task 4: FunctionSubscribeStatDao + XML

**Files:**
- Create: `core/src/main/java/com/nxin/chatbot/digital/dao/FunctionSubscribeStatDao.java`
- Create: `core/src/main/resources/sqlmap/digital/FunctionSubscribeStatDao.xml`

- [ ] **Step 1: Dao 接口**

```java
public interface FunctionSubscribeStatDao {
    FunctionSubscribeStat selectByFunctionId(@Param("functionId") Long functionId);

    List<FunctionSubscribeStat> selectByFunctionIds(@Param("functionIds") Collection<Long> functionIds);

    int insertSelective(FunctionSubscribeStat row);

    int incrementCounts(@Param("functionId") Long functionId,
        @Param("userDedupDelta") int userDedupDelta,
        @Param("rowDelta") int rowDelta);
}
```

- [ ] **Step 2: XML `incrementCounts`**

```sql
UPDATE function_subscribe_stat
SET user_dedup_count = user_dedup_count + #{userDedupDelta},
    subscribe_row_count = subscribe_row_count + #{rowDelta},
    update_time = NOW()
WHERE function_id = #{functionId}
  AND user_dedup_count + #{userDedupDelta} >= 0
  AND subscribe_row_count + #{rowDelta} >= 0
```

返回 `updateCount`；Service 若 `insertSelective` 后 `incrementCounts` 影响行数为 0 则抛业务异常或打 error 日志（防负数）。

- [ ] **Step 3: 编译**

---

### Task 5: Param / Vo

**Files:**
- Create: `core/src/main/java/com/nxin/chatbot/digital/domain/param/FunctionSubscribeCommandParam.java`
- Create: `core/src/main/java/com/nxin/chatbot/digital/domain/param/FunctionSubscribeQueryParam.java`
- Create: `core/src/main/java/com/nxin/chatbot/digital/vo/FunctionSubscribeStatusVo.java`
- Create: `core/src/main/java/com/nxin/chatbot/digital/vo/FunctionSubscribeCountVo.java`

- [ ] **Step 1: `FunctionSubscribeCommandParam`**

字段：`Long functionId`（必填）、`Long enterpriseId`（默认 0）、`Long groupId`（默认 0）。不加 `userId`（Controller 注入）。

- [ ] **Step 2: `FunctionSubscribeQueryParam`**

字段：`Long functionId`、`List<Long> functionIds`、`Long enterpriseId`、`Long groupId`。供 status / count 单批共用。

- [ ] **Step 3: Vo**

`FunctionSubscribeStatusVo`：`boolean subscribed`、`Long userId`、`Long enterpriseId`、`Long groupId`、`String matchMode`。

`FunctionSubscribeCountVo`：`Long functionId`、`Integer userDedupCount`、`Integer subscribeRowCount`（无 stat 行时返回 0）。

- [ ] **Step 4: 编译**

---

### Task 6: FunctionSubscribeService 接口

**Files:**
- Create: `core/src/main/java/com/nxin/chatbot/digital/service/function/FunctionSubscribeService.java`

- [ ] **Step 1: 定义接口**

```java
public interface FunctionSubscribeService {
    SysResult<?> subscribe(Long operatorBoId, FunctionSubscribeCommandParam param);

    SysResult<?> unsubscribe(Long operatorBoId, FunctionSubscribeCommandParam param);

    FunctionSubscribeStatusVo getSubscribeStatus(Long userId, FunctionSubscribeQueryParam param);

    List<FunctionSubscribeStatusVo> batchSubscribeStatus(Long userId, FunctionSubscribeQueryParam param);

    FunctionSubscribeCountVo getSubscribeCount(Long functionId);

    List<FunctionSubscribeCountVo> batchSubscribeCount(List<Long> functionIds);
}
```

---

### Task 7: FunctionSubscribeServiceImpl（核心）

**Files:**
- Create: `core/src/main/java/com/nxin/chatbot/digital/service/impl/function/FunctionSubscribeServiceImpl.java`

- [ ] **Step 1: 骨架与依赖注入**

```java
@Service
@Slf4j
public class FunctionSubscribeServiceImpl implements FunctionSubscribeService {

    @Resource
    private FunctionSubscribeDao functionSubscribeDao;
    @Resource
    private FunctionSubscribeStatDao functionSubscribeStatDao;
    @Resource
    private FunctionDetailDao functionDetailDao;
    @Resource
    private ConfigService configService; // Apollo，与项目现有读配置方式一致；若无注入则先用常量默认 ALL_CONTEXT
```

- [ ] **Step 2: 私有方法 — 上下文归一化**

```java
private long nullToZero(Long v) {
    return v == null ? 0L : v;
}

private FunctionSubscribeMatchModeEnum currentMatchMode() {
    String raw = configService.getProperty(ConstantsSystem.FUNCTION_SUBSCRIBE_MATCH_MODE_APOLLO_KEY, "ALL_CONTEXT");
    return FunctionSubscribeMatchModeEnum.resolve(raw);
}
```

若项目无直接 `ConfigService`，参照同模块 Apollo 读取写法（如 `ArchitecturePrivilegesServiceImpl` 附近）；实现时 **必须** 与现有 Apollo 用法一致。

- [ ] **Step 3: 校验技能可订阅**

```java
private Optional<String> validateFunctionForSubscribe(Long functionId) {
    if (functionId == null || functionId <= 0) {
        return Optional.of("技能不存在");
    }
    FunctionDetail detail = functionDetailDao.selectByPrimaryKey(functionId);
    if (detail == null || FunctionDetailStateEnum.DELETED.matches(detail.getState())) {
        return Optional.of("技能不存在");
    }
    if (!FunctionDetailStateEnum.PUBLISHED.matches(detail.getState())) {
        return Optional.of("技能未发布，暂不可订阅");
    }
    return Optional.empty();
}
```

- [ ] **Step 4: `subscribe` 实现（@Transactional）**

主流程注释 1）校验 2）归一化 ent/group 3）查已有行 4）写行 5）维护 stat：

```java
@Override
@Transactional(rollbackFor = Exception.class)
public SysResult<?> subscribe(Long operatorBoId, FunctionSubscribeCommandParam param) {
    Optional<String> err = validateFunctionForSubscribe(param.getFunctionId());
    if (err.isPresent()) {
        return SysResult.fail(err.get());
    }
    long enterpriseId = nullToZero(param.getEnterpriseId());
    long groupId = nullToZero(param.getGroupId());
    FunctionSubscribe existing = functionSubscribeDao.selectByUniqueKey(
        param.getFunctionId(), operatorBoId, enterpriseId, groupId);
    if (existing != null && Objects.equals(existing.getStatus(), ConstantsSystem.FUNCTION_SUBSCRIBE_STATUS_ACTIVE)) {
        return SysResult.success(null); // 幂等
    }
    int userActiveBefore = functionSubscribeDao.countActiveByFunctionIdAndUserId(param.getFunctionId(), operatorBoId);
    boolean activateNewRow;
    Date now = new Date();
    if (existing == null) {
        FunctionSubscribe row = new FunctionSubscribe();
        row.setFunctionId(param.getFunctionId());
        row.setUserId(operatorBoId);
        row.setEnterpriseId(enterpriseId);
        row.setGroupId(groupId);
        row.setStatus(ConstantsSystem.FUNCTION_SUBSCRIBE_STATUS_ACTIVE);
        row.setCreateBy(operatorBoId);
        row.setUpdateBy(operatorBoId);
        row.setCreateTime(now);
        row.setUpdateTime(now);
        functionSubscribeDao.insertSelective(row);
        activateNewRow = true;
    } else {
        existing.setStatus(ConstantsSystem.FUNCTION_SUBSCRIBE_STATUS_ACTIVE);
        existing.setUpdateBy(operatorBoId);
        existing.setUpdateTime(now);
        functionSubscribeDao.updateByPrimaryKeySelective(existing);
        activateNewRow = true;
    }
    if (activateNewRow) {
        int dedupDelta = userActiveBefore == 0 ? 1 : 0;
        ensureStatRowAndIncrement(param.getFunctionId(), dedupDelta, 1);
    }
    log.info("[function-subscribe] subscribe ok functionId={} userId={} ent={} group={}",
        param.getFunctionId(), operatorBoId, enterpriseId, groupId);
    return SysResult.success(null);
}
```

- [ ] **Step 5: `unsubscribe` 实现（@Transactional）**

```java
// 1）查 unique 行；不存在或已取消 → 幂等 success
// 2）status 置 0
// 3）userActiveAfter = countActiveByFunctionIdAndUserId（更新后）
//    dedupDelta = userActiveAfter == 0 ? -1 : 0；rowDelta = -1
// 4）incrementCounts(functionId, dedupDelta, rowDelta)
```

- [ ] **Step 6: `ensureStatRowAndIncrement` 私有方法**

```java
private void ensureStatRowAndIncrement(Long functionId, int dedupDelta, int rowDelta) {
    FunctionSubscribeStat stat = functionSubscribeStatDao.selectByFunctionId(functionId);
    if (stat == null) {
        FunctionSubscribeStat ins = new FunctionSubscribeStat();
        ins.setFunctionId(functionId);
        ins.setUserDedupCount(Math.max(0, dedupDelta));
        ins.setSubscribeRowCount(Math.max(0, rowDelta));
        ins.setUpdateTime(new Date());
        functionSubscribeStatDao.insertSelective(ins);
        return;
    }
    int updated = functionSubscribeStatDao.incrementCounts(functionId, dedupDelta, rowDelta);
    if (updated != 1) {
        throw new IllegalStateException("function_subscribe_stat increment failed, functionId=" + functionId);
    }
}
```

- [ ] **Step 7: 读路径 — status / count**

`getSubscribeStatus`：按 `currentMatchMode()` 调 `existsActiveAllContext` 或 `existsActiveUserOnly`（USER_ONLY 时 enterprise/group 不参与）。

`batchSubscribeStatus`：`functionIds` 空或超 100 返回 fail；ALL_CONTEXT 用 `selectActiveByUserAndFunctionIds` 得到已订 id 集合再组装 Vo 列表（未订的 `subscribed=false`）。

`getSubscribeCount` / `batchSubscribeCount`：读 stat；缺失返回全 0。

- [ ] **Step 8: 编译**

Run: `./gradlew.bat :core:compileJava`

---

### Task 8: FunctionSubscribePortalController

**Files:**
- Create: `core/src/main/java/com/nxin/chatbot/digital/controller/function/FunctionSubscribePortalController.java`

- [ ] **Step 1: Controller**

```java
@RestController
@RequestMapping("/api/portal/v1/skill/subscribe")
public class FunctionSubscribePortalController extends BaseController {

    @Resource
    private FunctionSubscribeService functionSubscribeService;

    @PostMapping("")
    public SysResult<?> subscribe(@RequestBody FunctionSubscribeCommandParam param) {
        Long boId = getLoginUserBoId();
        if (boId == null) {
            return SysResult.fail("用户未登录");
        }
        return functionSubscribeService.subscribe(boId, param);
    }

    @PostMapping("/unsubscribe")
    public SysResult<?> unsubscribe(@RequestBody FunctionSubscribeCommandParam param) { /* 同上 */ }

    @PostMapping("/status")
    public SysResult<?> status(@RequestBody FunctionSubscribeQueryParam param) { /* getLoginUserBoId + getSubscribeStatus */ }

    @PostMapping("/status/batch")
    public SysResult<?> statusBatch(@RequestBody FunctionSubscribeQueryParam param) { /* 需登录 */ }

    @PostMapping("/count")
    public SysResult<?> count(@RequestBody FunctionSubscribeQueryParam param) {
        if (param.getFunctionId() == null) {
            return SysResult.fail("functionId不能为空");
        }
        return SysResult.success(functionSubscribeService.getSubscribeCount(param.getFunctionId()));
    }

    @PostMapping("/count/batch")
    public SysResult<?> countBatch(@RequestBody FunctionSubscribeQueryParam param) {
        return SysResult.success(functionSubscribeService.batchSubscribeCount(param.getFunctionIds()));
    }
}
```

订阅路径为 `POST /api/portal/v1/skill/subscribe`（类上 `/subscribe` + 方法 `""`）或方法级 `@PostMapping("/subscribe")` 二选一，**与 http 样例保持一致即可**。

- [ ] **Step 2: 编译**

---

### Task 9: 单元测试

**Files:**
- Create: `core/src/test/java/com/nxin/chatbot/digital/service/impl/function/FunctionSubscribeServiceImplTest.java`

- [ ] **Step 1: subscribe 新用户 — row+dedup 各 +1**

Mock：`validateFunction` 通过；`selectByUniqueKey` null；`countActiveByFunctionIdAndUserId` 返回 0；verify `insertSelective`、`ensureStat increment(1,1)` 或 insert stat(1,1)。

- [ ] **Step 2: 同用户第二上下文 — 仅 row +1**

`countActiveByFunctionIdAndUserId` 返回 1（已有其他有效行）；verify `incrementCounts(functionId, 0, 1)`。

- [ ] **Step 3: unsubscribe 最后一个上下文 — dedup -1, row -1**

已有 active 行；更新后 `countActiveByFunctionIdAndUserId` 返回 0；verify `incrementCounts(-1,-1)`。

- [ ] **Step 4: USER_ONLY 模式**

Mock config 返回 `USER_ONLY`；verify 调用 `existsActiveUserOnly` 而非四元组（可用 spy 或 verify dao）。

- [ ] **Step 5: 运行测试**

Run: `./gradlew.bat :core:test --tests "com.nxin.chatbot.digital.service.impl.function.FunctionSubscribeServiceImplTest"`
Expected: BUILD SUCCESSFUL

---

### Task 10: HTTP 联调样例

**Files:**
- Create: `http/FunctionSubscribePortalController.http`

- [ ] **Step 1: 追加请求样例**

```http
### 订阅
POST {{baseUrl}}/api/portal/v1/skill/subscribe
Content-Type: application/json

{
  "functionId": 123,
  "enterpriseId": 0,
  "groupId": 300
}

### 退订
POST {{baseUrl}}/api/portal/v1/skill/subscribe/unsubscribe
Content-Type: application/json

{
  "functionId": 123,
  "groupId": 300
}

### 状态
POST {{baseUrl}}/api/portal/v1/skill/subscribe/status
Content-Type: application/json

{
  "functionId": 123,
  "groupId": 300
}

### 批量计数
POST {{baseUrl}}/api/portal/v1/skill/subscribe/count/batch
Content-Type: application/json

{
  "functionIds": [123, 456]
}
```

---

### Task 11: 全量编译与测试

- [ ] **Step 1: 编译**

Run: `./gradlew.bat :core:compileJava`

- [ ] **Step 2: 测试**

Run: `./gradlew.bat :core:test --tests "com.nxin.chatbot.digital.service.impl.function.FunctionSubscribeServiceImplTest"`

- [ ] **Step 3: （可选）本地 DDL**

在目标库执行 `docs/sql/sqlupdate/2026/2026-06-26-skill-subscribe.sql` 后手工调 http 样例。

---

## Spec 覆盖自检

| 设计项 | 计划任务 |
|--------|----------|
| function_subscribe 表 + 索引 | Task 3 + SQL 脚本 |
| function_subscribe_stat 两计数 | Task 4、7 |
| 不冗余 function_code | 实体/SQL 无该字段 |
| ALL_CONTEXT / USER_ONLY | Task 1、7 |
| 6 个门户 API | Task 8 |
| 不改列表接口 | 无对应任务（符合非目标） |
| 幂等订阅/退订 | Task 7 |
| 批量上限 100 | Task 5 校验 + Service |
| virtual_num 不动 | 无 property 变更 |

## 执行方式

Plan 已保存至 `docs/sdd/archive/agent-workflow/superpowers/plans/2026-06-26-function-subscribe.md`。

**两种执行方式：**

1. **Subagent-Driven（推荐）** — 按 Task 派发子 agent，每 Task 完成后 review  
2. **Inline Execution** — 本会话按 Task 顺序直接写代码，检查点分批 review  

你选哪种？若直接说「开始实现」，默认 **Inline Execution** 从 Task 1 做起。
