# Plan: 技能保存+异步生成 process_desc

## Context

为 `FunctionCreatePortalController` 新增门户技能创建/编辑能力：保存 `function_detail`（含首页分类 `function_relation`、工具 `function_skill`、数据集 `function_external_binding`），`englishName` 用户手动填写，`ownerType` 前端传入；新建/更新以系统 **`code`** 标识（非 `functionId`）。保存后 `state=3`（生成中），异步生成 `process_desc`；读路径上可 **查询三方任务状态** 并懒检查超时兜底。对外提供 `POST /save`、`GET /detail/{code}`、`POST /publish`（body 传 `code`）、`GET /status/{code}/stream`。

## Changes Overview

| # | Action | File | Description |
|---|--------|------|-------------|
| 1 | Modify | `ConstantsSystem.java` | `FUNCTION_GENERATE_TIMEOUT_MINUTES`（state 码见枚举） |
| 2 | New | `FunctionDetailStateEnum.java` | State enum with resolve() |
| 3 | New | `SkillSaveRequest.java` | Portal save request DTO |
| 4 | New | `ProcessDescGenerateClient.java` | Third-party API stub (预留) |
| 5 | New | `AsyncProcessDescService.java` | Async service |
| 6 | New | `SseEmitterRegistry.java` | SSE emitter 注册中心 |
| 7 | Modify | `FunctionDetailDao.java` | Add `updateStateById` |
| 8 | Modify | `FunctionDetailDao.xml` | Add corresponding SQL |
| 9 | New | `FunctionPortalCreateService.java` + Impl | Portal save service（`FunctionPortalCreateServiceImpl`） |
| 10 | New | `FunctionEnglishNameUtils.java` | englishName 格式校验（新建必填，暂不自动生成） |
| 11 | Modify | `SkillSaveRequest.java` | 详情响应与保存入参共用；`state`、`processDesc` 为 `READ_ONLY` 响应字段 |
| 12 | Modify | `FunctionCreatePortalController.java` | `POST /save`、`GET /detail/{code}`、`POST /publish`、`GET /status/{code}/stream` |
| 13 | New | `ProcessDescCallbackController.java` | 三方 HTTP 推送结果 `POST /process-desc/callback` |
| 14 | Modify | `application.yml` | `submit-url`、`callback-url`、`query-url` 三方集成配置 |

---

## 核心架构：SSE + 异步解耦 + 三方查询与懒检查

### 设计原则

1. **SSE 和异步任务是解耦的** — 异步任务只做一件事（调第三方 + 写 DB），SSE 只负责把 DB 状态推给前端，两者通过 DB 交互，不直接持有引用
2. **DB 是唯一真相源** — SSE 重连时只查 DB，不依赖内存状态
3. **懒检查 + 三方查询** — 读路径（详情 / SSE）上 `state=3` 时**先调三方 query-url 同步状态**；`NOT_FOUND` 且超过 15 分钟再修正为 `state=5`（本地异步任务丢失兜底）

### 组件关系

```
 ┌─────────────┐     注册/推送      ┌──────────────────┐
 │   SSE 连接   │ ←───────────────→ │ SseEmitterRegistry │
 │ (浏览器前端)  │                   │ Map<functionId,    │
 └──────┬──────┘                   │   SseEmitter>     │
        │                          └────────┬─────────┘
        │ GET /status/{code}/stream           │回调推送
        │                          ┌────────┴─────────┐
        ▼                          │ AsyncProcessDesc │
 ┌─────────────┐                   │    Service       │
 │  Controller  │ ←── 触发异步 ─── │                  │
 └──────┬──────┘                   │ @Async 调第三方    │
        │                          │ 成功→state=4     │
        │ POST /save               │ 失败→state=5     │
        ▼                          │ 推送 SSE          │
 ┌─────────────┐                   └────────┬─────────┘
 │ PortalSave  │                            │
 │  Service    │── 写 DB ──→ ┌────────┐     │
 └─────────────┘             │  DB    │ ←──┘
                             │ (真相源) │
                             └────────┘
```

**关键：** SSE 重连时永远走 DB 查询当前 state，不依赖异步任务的引用。异步任务完成/失败后写入 DB + 推送 SSE（先写 DB，再推送）。

### 服务重启兜底：三方查询 + 懒检查

**不加定时任务。** 当用户进入技能详情或建立 SSE 连接时，若 `state=3`：

1. **先** `GET chatbot.skill.process-desc.query-url`（`ProcessDescGenerateClient#queryGenerationStatus`）同步三方最新状态：
   - `SUCCESS` → 写 `process_desc`，`state→4`
   - `FAILED` → `state→5`
   - `RUNNING` → 保持 `3`
   - `NOT_FOUND`（未配置 URL 或三方无任务）→ 进入步骤 2
2. **再** 若仍为 `3` 且 `update_time` 超过 15 分钟 → 视为本地异步任务丢失，`state→5`

```java
public int fixIfStaleGenerating(FunctionDetail detail) {
    // 1. 三方查询并同步
    GenerationStatus remote = processDescGenerateClient.queryGenerationStatus(
        detail.getId(), detail.getCode());
    if (remote.isSuccess()) { /* save process_desc, state 3→4 */ }
    if (remote.isFailed()) { /* state 3→5 */ }
    if (remote.isRunning()) { return GENERATING; }

    // 2. NOT_FOUND + 超时兜底
    if (elapsed > FUNCTION_GENERATE_TIMEOUT_MINUTES * 60_000L) {
        /* state 3→5 */
    }
    return GENERATING;
}
```

**为什么够用：** `state=3` 在列表页不可操作；用户进入详情 / 连 SSE 时会触发同步。未配置 `query-url` 时行为与「仅超时兜底」一致。

---

## Detailed Steps

### Step 1: State 与超时常量

**File:** `core/src/main/java/com/nxin/chatbot/common/constants/ConstantsSystem.java`

状态码统一使用 **`FunctionDetailStateEnum`**（不在 `ConstantsSystem` 再拆 state 常量类）。`ConstantsSystem` 仅保留：

```java
/** state=3 超时阈值（分钟）；状态码见 FunctionDetailStateEnum */
public static final int FUNCTION_GENERATE_TIMEOUT_MINUTES = 15;
```

---

### Step 2: Create FunctionDetailStateEnum

**File (NEW):** `core/src/main/java/com/nxin/chatbot/digital/enums/FunctionDetailStateEnum.java`

```java
/**
 * function_detail.state：-1 已删除、0 已下线、1 已发布、2 开发中、3 技能生成中、4 技能初步创建完成、5 技能创建完成、6 创建失败。
 */
@Getter
@RequiredArgsConstructor
public enum FunctionDetailStateEnum {
    DELETED(-1, "已删除"),
    INACTIVE(0, "已下线"),
    PUBLISHED(1, "已发布"),
    DEVELOPING(2, "开发中"),
    GENERATING(3, "技能生成中"),
    PRELIMINARY_CREATED(4, "技能初步创建完成"),
    CREATION_COMPLETE(5, "技能创建完成"),
    CREATION_FAILED(6, "创建失败");
    // resolve(code) / matches(state) / is(state, expected)
}
```

---

### Step 3: Create SkillSaveRequest DTO

**File (NEW):** `core/src/main/java/com/nxin/chatbot/digital/domain/function/SkillSaveRequest.java`

```java
@Data
public class SkillSaveRequest implements Serializable {
    /** 系统内部标识 code：空=新建，非空=按 code 更新（不用 functionId） */
    private String code;
    private String name;
    /** 英文名称，新建必填；编辑未传则沿用库中值 */
    private String englishName;
    /** 数据归属：1 系统 / 2 个人；ownerId 由后端按类型写入 */
    private Integer ownerType;
    private String description;
    private String icon;
    private String prompt;
    private String roleDefinition;
    private String instruction;
    /** 首页分类 id → function_relation（relation_type=1），非 function_category */
    private List<Long> homepageFunctionRelationIdList;
    private List<Long> toolIds;          // → function_skill
    private List<String> datasetIds;     // → function_external_binding (binding_type=1)
    private Integer resourceBindType;
    private String businessTypeCode;
    private String introduce;
    private List<String> frequentQuestions;
    private String greeting;
    private Integer skillExecuteType;
}
```

**保存业务规则摘要：**

| 项 | 规则 |
|----|------|
| 新建/更新判定 | `code` 空=新建；`code` 非空且库中存在=更新 |
| `englishName` | 用户手动填写；`FunctionEnglishNameUtils.validate`；归属内唯一 |
| `ownerType` | 前端传入；系统级 `ownerId=0`，个人级 `ownerId=loginBoId` |
| 系统 `code` | 新建时后端 UUID 生成；更新不可改 |

---

### Step 4: Create ProcessDescGenerateClient

**File (NEW):** `core/src/main/java/com/nxin/chatbot/common/client/ProcessDescGenerateClient.java`

| 方法 | 说明 |
|------|------|
| `submitGenerationTask(...)` | **POST** `submit-url` 提交异步任务，body 含 `callbackUrl` |
| `generateProcessDescStub(...)` | 未配置 submit-url 时本地 stub（开发联调） |
| `queryGenerationStatus(functionId, code)` | **GET** `query-url` 拉取任务状态（读路径兜底） |

**配置（`application.yml` / Apollo）：**

```yaml
chatbot:
  skill:
    process-desc:
      submit-url: ${CHATBOT_SKILL_PROCESS_DESC_SUBMIT_URL:}
      callback-url: ${CHATBOT_SKILL_PROCESS_DESC_CALLBACK_URL:}
      query-url: ${CHATBOT_SKILL_PROCESS_DESC_QUERY_URL:}
```

- **推送（主路径）**：保存后 POST `submit-url` → 三方完成后 POST 本服务 `callback-url`（见下文 Step 9.1）
- **拉取（兜底）**：详情/SSE 读路径 GET `query-url`；未配置返回 `NOT_FOUND`

**三方回调 / 查询 状态约定：**

```json
{ "functionId": 1, "code": "uuid", "status": "RUNNING|SUCCESS|FAILED", "processDesc": "..." }
```

也兼容 `{ "code": 0, "data": { ... } }` 包装。

---

### Step 5: Create SseEmitterRegistry

**File (NEW):** `core/src/main/java/com/nxin/chatbot/digital/sse/SseEmitterRegistry.java`

SSE 连接注册中心，维护当前活跃的 SSE 连接 Map：

```java
@Component
public class SseEmitterRegistry {

    private final ConcurrentHashMap<Long, SseEmitter> emitters = new ConcurrentHashMap<>();

    /** 注册（或覆盖）emitter，完成/超时/异常时自动移除 */
    public SseEmitter register(Long functionId) {
        SseEmitter emitter = new SseEmitter(10 * 60_000L); // 最大 10 分钟
        emitters.put(functionId, emitter);
        emitter.onCompletion(() -> emitters.remove(functionId));
        emitter.onTimeout(() -> emitters.remove(functionId));
        emitter.onError(e -> emitters.remove(functionId));
        return emitter;
    }

    /** 推送事件并关闭连接 */
    public void sendAndComplete(Long functionId, SseEmitter.SseEventBuilder event) {
        SseEmitter emitter = emitters.remove(functionId);
        if (emitter != null) {
            try {
                emitter.send(event);
                emitter.complete();
            } catch (IOException ignored) {}
        }
    }
}
```

**设计要点：**
- `register()` 直接覆盖旧 emitter（重连场景）
- `sendAndComplete` 使用 `remove` 而非 `get`，取出即移除，避免残留
- 如果当前无活跃连接，`sendAndComplete` 是空操作 — 数据已写 DB，用户下次进详情查 DB 即可

---

### Step 6: Create AsyncProcessDescService

**File (NEW):** `core/src/main/java/com/nxin/chatbot/digital/service/impl/function/AsyncProcessDescService.java`

```java
@Slf4j
@Service
public class AsyncProcessDescService {

    @Resource private ProcessDescGenerateClient processDescGenerateClient;
    @Resource private FunctionDetailDao functionDetailDao;
    @Resource private FunctionPropertyDao functionPropertyDao;
    @Resource private SseEmitterRegistry sseEmitterRegistry;
    @Resource private CacheManageService cacheManageService;
    @Resource private RedisCache redisCache;

    @Async("asyncServiceExecutor")
    public void generateProcessDescAsync(Long functionId, String name, String description,
                                          String prompt, String instruction,
                                          String roleDefinition, String code) {
        log.info("[process-desc] start functionId={}", functionId);
        try {
            String processDesc = processDescGenerateClient.generateProcessDesc(
                functionId, name, description, prompt, instruction, roleDefinition);

            if (processDesc != null) {
                saveProcessDesc(functionId, processDesc);
                functionDetailDao.updateStateById(functionId,
                    FunctionDetailStateEnum.GENERATION_COMPLETE.getCode());
                pushAndComplete(functionId, FunctionDetailStateEnum.GENERATION_COMPLETE.getCode(), processDesc);
            } else {
                functionDetailDao.updateStateById(functionId,
                    FunctionDetailStateEnum.GENERATION_FAILED.getCode());
                pushAndComplete(functionId, FunctionDetailStateEnum.GENERATION_FAILED.getCode(), null);
            }
            clearCaches(code, functionId);
        } catch (Exception e) {
            log.error("[process-desc] exception functionId={}", functionId, e);
            try {
                functionDetailDao.updateStateById(functionId,
                    FunctionDetailStateEnum.GENERATION_FAILED.getCode());
                pushAndComplete(functionId, FunctionDetailStateEnum.GENERATION_FAILED.getCode(), null);
                clearCaches(code, functionId);
            } catch (Exception ex) {
                log.error("[process-desc] recovery failed functionId={}", functionId, ex);
            }
        }
    }

    /**
     * 懒检查：state=3 时先查三方状态同步本地；NOT_FOUND 且超时再 3→5。
     */
    public int fixIfStaleGenerating(FunctionDetail detail) {
        // 1. queryGenerationStatus → SUCCESS/FAILED/RUNNING/NOT_FOUND
        // 2. NOT_FOUND + elapsed > FUNCTION_GENERATE_TIMEOUT_MINUTES → state=5
    }

    private void pushAndComplete(Long functionId, int state, String processDesc) {
        JSONObject data = new JSONObject();
        data.put("state", state);
        data.put("stateDesc", FunctionDetailStateEnum.resolve(state).getDesc());
        // ...
    }
```

**没有 `@Scheduled` 定时任务** — 读路径上 `fixIfStaleGenerating()` + 可选三方 query 即可。

---

### Step 7: Add DAO Methods

**File:** `FunctionDetailDao.java`

```java
/** 按主键更新 state */
int updateStateById(@Param("id") Long id, @Param("state") int state);
```

**File:** `FunctionDetailDao.xml`

```xml
<update id="updateStateById">
    update function_detail
    set `state` = #{state,jdbcType=INTEGER}
    where id = #{id,jdbcType=BIGINT}
</update>
```

---

### Step 8: Create FunctionPortalCreateService

**File (NEW):** `FunctionPortalCreateService.java` + `FunctionPortalCreateServiceImpl.java`

```java
@Override
@Transactional(rollbackFor = Exception.class)
public Long saveOrUpdate(SkillSaveRequest request, Long boId) {
    boolean isNew = StringUtils.isBlank(request.getCode());
    // 1. 解析 ownerType / ownerId（前端传 ownerType，ownerId 后端写）
    // 2. englishName 校验与归属内唯一（新建必填）
    // 3. insert 或 update function_detail，state 强制 3
    saveHomepageFunctionRelation(functionId, request.getHomepageFunctionRelationIdList(), boId);
    saveTools(...);   // function_skill
    saveDatasets(...); // function_external_binding
    saveProperty(...); // function_property
    return functionId;
}

public SkillSaveRequest getDetailByCode(String code) {
    // 主档 + function_relation + toolIds + datasetIds + property + fixIfStaleGenerating
    // 响应含 state、processDesc（SkillSaveRequest 上 READ_ONLY 字段）
}
```

---

### Step 9: Add Controller Endpoints

**Base path:** `/api/portal/v1/skill/create`

#### POST `/save`

```java
@PostMapping("/save")
public SysResult<?> saveSkill(@RequestBody SkillSaveRequest request) {
    // 登录校验；name 必填；新建时 englishName 必填
    Long functionId = functionPortalCreateService.saveOrUpdate(request, loginUserBoId);
    FunctionDetail saved = functionDetailDao.selectByPrimaryKey(functionId);
    asyncProcessDescService.generateProcessDescAsync(...);

    JSONObject result = new JSONObject();
    result.put("code", saved.getCode());   // 对外返回系统 code，非 functionId
    result.put("state", FunctionDetailStateEnum.GENERATING.getCode());
    return SysResult.success(result);
}
```

#### GET `/detail/{code}`

按系统 `code` 查询编辑页详情，响应 `SkillSaveRequest`（含 `state`、`processDesc` 只读字段）。读时调用 `fixIfStaleGenerating` 同步 `state=3`。

#### POST `/publish`

```java
@PostMapping("/publish")
public SysResult<?> publishSkill(@RequestBody JSONObject param) {
    String code = param.getString("code");  // 按 code 查，非 functionId
    FunctionDetail detail = functionDetailDao.selectByCode(code);
    // state=3 拒绝；state=1 已发布拒绝；否则 → state=1
}
```

#### POST `/process-desc/callback` — 三方 HTTP 推送结果（服务端对服务端）

**Path：** `/api/portal/v1/skill/create/process-desc/callback`（不经 CAS 登录）

```json
{
  "functionId": 123,
  "code": "a1b2c3d4-...",
  "status": "SUCCESS",
  "processDesc": "## 标准流程\n..."
}
```

| status | 处理 |
|--------|------|
| RUNNING | 忽略，保持 state=3 |
| SUCCESS | 写 process_desc，state→4，推送 SSE result |
| FAILED | state→5，推送 SSE result |

- 非 state=3 的重复推送：**幂等**返回成功
- 安全：仅允许内网 IP（`IpUtils.internalIp`，10/172.16–31/192.168/127.0.0.1）

#### GET `/status/{code}/stream` — SSE 推送

```java
@GetMapping("/status/{code}/stream")
public SseEmitter streamSkillStatus(@PathVariable String code, ...) {
    FunctionDetail detail = functionDetailDao.selectByCode(code);
    int currentState = asyncProcessDescService.fixIfStaleGenerating(detail);
    // state 4/5/1 → resultEmitter 直接返回并关闭
    // state 3 → register(functionId) 等待异步推送；status 事件 stateDesc 取自枚举
}
```

**说明：** SSE 注册表内部仍用 `functionId` 作 key；对外 API 统一用 `code` 定位技能。

**核心逻辑：**

| DB 当前状态 | 处理 |
|-------------|------|
| state=3，`query` 返回 SUCCESS | 同步 DB→4，直接推送成功结果 |
| state=3，`query` 返回 FAILED | 同步 DB→5，直接推送失败结果 |
| state=3，`query` 返回 RUNNING 或未超时 | 注册 emitter，等待异步回调推送 |
| state=3，NOT_FOUND 且已超时 | `fixIfStaleGenerating` 修正为 5，直接推送失败结果 |
| state=4/5/1（已完成/失败/已发布） | 直接推送结果，立即关闭 |

**首次连接 vs 重连：**

| | 首次连接 | 重连 |
|---|---|---|
| `Last-Event-ID` | 无 | 有 |
| 后端行为 | 查 DB + 懒检查 → 决定推送 | 完全相同的逻辑 |
| 典型场景 | 刚保存完 state=3 | 重连时可能 state 已是 4/5/超时修正 |
| state=3 未超时 | 注册 emitter 等待 | 覆盖旧 emitter 等待 |
| state=3 超时 | 当场修正→5，推送失败 | 同左 |

**故障场景处理：**

| 场景 | SSE 行为 | 后端处理 | 最终结果 |
|------|----------|----------|----------|
| 用户关闭页面 | EventSource 断开 | DB 已写，无活跃连接也无妨 | 下次进详情查 DB |
| 网络波动 | EventSource 自动重连 | 重连→查 DB→根据 state 推送 | 无缝恢复 |
| 异步任务成功 | push result → complete | emitter 移除 | 前端收到 state=4 |
| 异步任务失败 | push result → complete | emitter 移除 | 前端收到 state=5，可重试 |
| **服务重启（任务丢失）** | EventSource 断开自动重连 | 重连时三方 NOT_FOUND + 超时 → 修正 3→5 | 前端收到 state=5，可重试 |
| **三方已完成本地仍 3** | 重连或打开详情 | `query` SUCCESS → 同步 3→4 | 前端收到 state=4 |
| 第三方超时 | EventSource 可能超时 | 异步任务 catch → state=5 | 重连后拿到 state=5 |

---

## 前后端交互流程

### 状态-按钮映射表

| state | 含义 | 保存 | 发布 | 编辑 | 删除 | 说明 |
|-------|------|:----:|:----:|:----:|:----:|------|
| 2 | 开发中 | ✅ | ✅ | ✅ | ✅ | 初始编辑状态（`DEVELOPING`） |
| 3 | 生成中 | ❌ | ❌ | ❌ | ❌ | **等待中，全部冻结** |
| 4 | 生成完成 | ✅ | ✅ | ✅ | ✅ | 可预览 process_desc |
| 5 | 生成失败 | ✅ | ✅ | ✅ | ✅ | 可重试保存 |
| 1 | 已发布 | - | - | - | - | 走已发布管理流程 |

### 完整交互时序

```
前端                                 后端                              第三方API
 │                                    │                                  │
 │── POST /save ─────────────────────→│                                  │
 │                                    │── saveOrUpdate() → DB: state=3   │
 │                                    │── @Async POST submit-url ───────→│ 受理任务
 │←─ { code, state:3 } ──────────────│                                  │
 │                                    │                                  │
 │── GET /status/{code}/stream ─────→│                                  │
 │   (首次，Last-Event-ID: 无)        │  查 DB → state=3 → 注册 emitter   │
 │←─ SSE: status, state=3 ──────────│                                  │
 │                                    │                     ...1~5分钟后...
 │   [页面: loading + 按钮禁用]         │                                  │
 │                                    │←─ POST /process-desc/callback ──│ 推送结果
 │                                    │── DB: state=4, process_desc     │
 │←─ SSE: result, state=4 ──────────│  sseEmitterRegistry.sendAndComplete
 │    processDesc: "## 标准流程..."    │                                  │
 │   [EventSource 自动关闭]            │                                  │
 │   [按钮启用, 展示 process_desc]     │                                  │
 │                                    │                                  │
 │── POST /publish ─────────────────→│  state=4 → state=1               │
 │←─ success ───────────────────────│                                  │
```

### 用户退出后重新进入

```
用户从列表打开技能详情
       │
       ▼
  GET /detail/{code} → SkillSaveRequest { state, englishName, processDesc, ... }
       │
       ├── state=3 → fixIfStaleGenerating（先三方 query，再超时兜底）
       │       ├── 仍为 3 → 「生成中」，按钮禁用，建 SSE
       │       └── 变为 4/5 → 展示结果或失败
       ├── state=4 → 展示 process_desc，[发布] 可用
       │
       └── state=5 → 失败提示，[保存] 可重试
```

### 技能列表页状态展示

| state | 列表卡片展示 |
|-------|-------------|
| 3 | "生成中..." 标签 |
| 4 | "待发布" 标签 |
| 5 | "生成失败" 标签 |

---

## State Flow Diagram

```
新建/编辑 → [保存] → state=3(生成中) ──成功──→ state=4(生成完成) ──[发布]──→ state=1(已发布)
                                      └─失败──→ state=5(生成失败) ──[重新保存]──→ state=3...

读路径 state=3：先 GET 三方 query-url 同步 → 仍 3 且 NOT_FOUND 超时 → 修正 state=5
编辑中初始态：state=2(开发中)；下线：state=0(已下线)

全程 state=3：前端按钮禁用，SSE 等待推送；stateDesc 取自 FunctionDetailStateEnum
```

---

## Verification

1. **编译检查**：`./gradlew :core:compileJava` 无错误
2. **正常流程**：save 返回 `code` → SSE 收到 state=4 + processDesc → publish(`code`) → state=1
3. **详情回显**：`GET /detail/{code}` 字段与 save 入参一致
4. **englishName**：新建未传拒绝；归属内重复拒绝
5. **失败重试**：save → SSE state=5 → 可再次保存
6. **断线重连**：SSE 重连 → `fixIfStaleGenerating`（含三方 query）→ 按当前 state 推送
7. **超时兜底**：未配置 query-url，state=3 超过 15 分钟 → 详情/SSE 修正为 5
8. **数据库**：`function_relation` / `function_skill` / `function_external_binding` / `function_property.process_desc` 正确