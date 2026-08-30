# 门户技能删除与 personal 同名复活

**日期**：2026-06-23  
**范围**：agenticorcha-console-service — `FunctionCreatePortalController`、`FunctionPortalCreateService` / `Impl`  
**不在范围**：nxin-manage-back-ui（本期无前端改动）；`/suggest-english-name` 仍仅内部使用，不对门户前端暴露  
**状态**：设计已定稿，待评审后进入实现计划

---

## 1. 背景与目标

门户技能创建链路（`/api/portal/v1/skill/create`）已有 `saveAndUpdate`、`publish` 等能力，缺少**用户自助删除**接口。需求要点：

1. 用户**只能删除自己创建的技能**；
2. 暂时仅支持 **`version_type = 2`（标准版）**；
3. **趋紧**校验：数字人绑定、系统级 UniSphere 绑定等；
4. 删除后**用户 function 列表与 Redis 缓存**须正确失效；
5. 个人级逻辑删除后，**同名再次保存**应能继续使用原记录（走 update），避免 `uni_owner_name` / `uni_owner_english_name` 冲突。

### 1.1 「自己创建」口径（与 `getMyFunctionOptions` 一致）

| `owner_type` | 含义 | 删除权限判定 |
|--------------|------|--------------|
| `2` 用户级 | `owner_id = 当前 boId` | `owner_id` 等于当前登录用户 |
| `1` 系统级 | `owner_id = 0` | `create_bo_id = 当前 boId` |

### 1.2 删除方式（混合）

| `owner_type` | 删除方式 | 二次同名创建 |
|--------------|----------|--------------|
| `1` 系统级 | **物理删除** | 新 INSERT，LLM 生成新 `english_name` |
| `2` 用户级 | **逻辑删除**（`state → -1`） | `saveAndUpdate` 检测同名已删记录，**自动转 update 复活** |

---

## 2. API 契约

| 项 | 说明 |
|----|------|
| 路径 | `POST /api/portal/v1/skill/create/delete` |
| 鉴权 | CAS Cookie，`BaseController#getLoginUserBoId()` |
| 请求体 | `{ "code": "技能系统 code" }`（与 `/publish` 一致） |
| 成功 | `SysResult.success()` |
| 失败 | `SysResult.fail("中文原因")` |

Controller 仅做登录与 `code` 非空校验，业务在 `FunctionPortalCreateService#deleteSkill(String code, Long boId)`。

---

## 3. 删除校验（按顺序，任一失败即返回）

| # | 条件 | 失败提示 |
|---|------|----------|
| 1 | 未登录 | 用户未登录 |
| 2 | `code` 为空 | code不能为空 |
| 3 | 技能不存在 | **幂等成功**（系统级物理删后记录已不存在；统一视为删除完成） |
| 4 | 已是 `state=-1`（个人级重复删） | **幂等成功**，不改库、不发事件 |
| 5 | `version_type != 2` | 暂不支持删除该版本技能 |
| 6 | `owner_type=2` 且 `owner_id != 当前boId` | 您没有权限删除该技能 |
| 7 | `owner_type=1` 且 `create_bo_id != 当前boId` | 您没有权限删除该技能 |
| 8 | `owner_type=1` 且存在有效 UniSphere 绑定（`binding_type=2`、`status=1`） | 该技能已注册权限中心，无法删除 |
| 9 | 存在 `digital_function` 绑定 | 该技能绑定了数字人:{humanIds}，请先解除绑定后再删除 |
| 10 | `owner_type` 非 1/2 | 数据归属类型无效 |

说明：

- **个人级不校验 UniSphere 绑定**（业务约定：个人技能不会注册权限中心）。
- 数字人绑定校验参照管理端 `FunctionDetailServiceImpl#verify(String code)`，查 `digitalFunctionDao.selectByFunctionCode(code)`。

---

## 4. 删除执行流程

### 4.1 系统级 — 物理删除（`owner_type=1`）

```
1. 加载 function_detail（删除前快照 detail）
2. §3 校验（记录不存在则幂等成功）
3. functionChangedEventPublisher.publishDeleted(detail)
4. functionDetailDao.deleteByCode(code)
5. 清理关联（至少与管理端 deleteFunction 一致，并补全门户侧可能产生的数据）：
   - function_property（deleteByFunctionId）
   - function_relation（relationType=1 首页分类）
   - associate_human（businessId=functionId, type=1）
   - function_skill（deleteByFunctionId）
   - function_external_binding（按 functionId 清理有效绑定）
6. redisCache.deleteObject(MAX_ORDER_BY_TYPE + "function_detail")
7. cacheManageService.evictFunctionDetailWriteCaches(code, functionId)
8. 返回 success
```

### 4.2 个人级 — 逻辑删除（`owner_type=2`）

```
1. 加载 function_detail
2. §3 校验（已 state=-1 则幂等成功）
3. functionDetailDao.updateStateByCode(code, -1)
4. 更新 update_bo_id、update_time 为当前用户与时间
5. functionChangedEventPublisher.publishDeleted(detail)  // 删除前快照
6. cacheManageService.evictFunctionDetailWriteCaches(code, functionId)
7. 返回 success
```

**不**物理删除主档及关联表（property、skill、binding 等保留，便于审计）。

### 4.3 幂等与事件

| 场景 | 改库 | `publishDeleted` |
|------|------|------------------|
| 系统级：记录已不存在 | 否 | 否 |
| 个人级：`state=-1` | 否 | 否 |
| 首次删除成功 | 是 | 是（一次） |

---

## 5. 缓存与列表影响

删除成功后**必须**调用 `CacheManageService#evictFunctionDetailWriteCaches(code, functionId)`，批量失效：

- `function_code:{code}`、`function_id:{id}`
- `function:skill_meta:v3:{id}`、外部绑定反查缓存
- 门户前缀：`portal:ai_brain:skill_brief:*`、`portal:my_created:options_tree:*`、`function:by_category:*`、推荐全量 key 等

读路径影响：

| 接口 | 删除后 |
|------|--------|
| `POST /page/my`、`getMyFunctionOptions` | 个人逻辑删：`exclude state=-1` 或查不到；系统物理删：无记录 |
| `POST /home/options-tree`「我的」段 | 缓存失效后重查，已删不出现 |
| `GET /detail/{code}` | 个人级：`getDetailByCode` 已对 `state=-1` 返回 null；系统级：记录不存在 |

---

## 6. 个人级同名二次创建（`saveAndUpdate` 复活）

### 6.1 问题

个人级逻辑删除后，`function_detail` 行仍在，`uni_owner_name` / `uni_owner_english_name` 继续占用。用户再次填写**同名**保存时不应 INSERT，而应**复活原记录**。

### 6.2 规则

在 `saveAndUpdate` **判定 `isNew` 之后、进入 `resolvePortalSaveContext` 之前**（或在其新建分支内最早处）增加：

1. 条件：请求 **`code` 为空**（明确新建意图）、`owner_type=2`（来自 request，经 `resolveOwnerType`）、`name` 非空；
2. 查询：`functionDetailDao.selectByNameAndOwner(name, ownerType, ownerId, null)`；
3. 若命中且 **`state = -1`**：
   - 设置 `request.setCode(existing.getCode())`；
   - 将本次流程视为 **update**（`isNew = false`）；
4. 后续走现有编辑分支：`english_name` **沿用库中值**，不 LLM 重生成；`persistPortalFunctionDetail` 重置 `state/createState` 进入生成流程。

若命中记录 **`state != -1`**：维持现有「名称不能重复」逻辑。

### 6.3 `englishName` 与 `/suggest-english-name`

| 场景 | `english_name` 行为 |
|------|---------------------|
| 真正新建（无同名已删记录） | 后端 LLM 生成（现状不变） |
| 编辑（有 `code`） | 沿用库中值（现状不变） |
| 同名复活（自动转 update） | 沿用库中值 |

`/suggest-english-name` **不对门户前端暴露**，仅供内部使用；本设计**不**要求「新建沿用前端传入的 englishName」。

---

## 7. 实现落点

| 文件 | 变更 |
|------|------|
| `FunctionCreatePortalController` | 新增 `POST /delete` |
| `FunctionPortalCreateService` | 新增 `deleteSkill(String code, Long boId)` |
| `FunctionPortalCreateServiceImpl` | `deleteSkill` 实现；`saveAndUpdate` 增加个人同名复活 |
| `FunctionDetailServiceImpl#deleteFunction` | **不改**（管理端物理删规则独立） |

### 7.1 依赖与复用

- UniSphere 绑定：`FunctionExternalBindingService#listActive(functionId, FUNCTION_EXTERNAL_BINDING_TYPE_UNISPHERE)`
- 数字人绑定：`DigitalFunctionDao#selectByFunctionCode`
- 事件：`FunctionChangedEventPublisher#publishDeleted`
- 缓存：`CacheManageService#evictFunctionDetailWriteCaches`
- 常量：`ConstantsSystem.FUNCTION_OWNER_TYPE_*`、`FunctionVersionTypeEnum.STANDARD`、`FunctionDetailStateEnum.DELETED`

### 7.2 事务

`deleteSkill` 与 `saveAndUpdate` 写操作加 `@Transactional(rollbackFor = Exception.class)`（与现有 `saveAndUpdate` 一致）。

### 7.3 日志

统一前缀 `[portal-delete]` / `[portal-save]`；记录 `boId`、`code`、`ownerType`、物理/逻辑分支；拒绝原因用 `warn`。

---

## 8. 错误文案汇总

| 场景 | 文案 |
|------|------|
| 未登录 | 用户未登录 |
| code 为空 | code不能为空 |
| 无权限（个人） | 您没有权限删除该技能 |
| 无权限（系统） | 您没有权限删除该技能 |
| 非标准版 | 暂不支持删除该版本技能 |
| 已注册权限中心 | 该技能已注册权限中心，无法删除 |
| 绑定数字人 | 该技能绑定了数字人:{ids}，请先解除绑定后再删除 |
| 归属类型无效 | 数据归属类型无效 |

---

## 9. 测试要点

1. **系统级**：创建者物理删成功；非创建者拒绝；有 UniSphere 绑定拒绝；有数字人绑定拒绝；`version_type=1` 拒绝；删后同名可新建。
2. **个人级**：逻辑删 `state=-1`；非 owner 拒绝；有数字人绑定拒绝；重复删幂等；列表/缓存不再展示。
3. **复活**：个人删后同名 `saveAndUpdate`（无 code）自动带原 code、保留 `english_name`、state 重新进入生成流程。
4. **缓存**：删后 `POST /page/my`、`/home/options-tree` 不出现已删技能（允许短 TTL 窗口内测主动失效）。
5. **同步**：首次删除触发 `publishDeleted`；幂等第二次不触发。

---

## 10. 不在本期

- 门户前端删除按钮与联调（nxin-manage-back-ui）
- 修改 `uni_owner_*` 唯一索引或删时改名释放槽位（个人级用复活代替）
- 暴露 `/suggest-english-name` 给前端
- 管理端 `deleteFunction` 行为变更
