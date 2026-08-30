# 工具认证 Token 与 API 代理网关 — Phase 1 执行方案

> 日期：2026-07-16  
> 版本：v1.3（+ 相对时间默认值，调用时解析）  
> 基于：`2026-07-16-tool-auth-token-and-proxy-gateway-design.md` v1.1.6  
> 评审：`2026-07-16-tool-auth-token-and-proxy-gateway-design-评审意见.md`  
> 补充：`2026-07-16-tool-auth-in-parameters-from-token-and-skill-code-design.md` v1.1

---

## 0. 评审决策修正

以下为评审后与原设计文档的差异，**Phase 1 按此执行**：

| # | 修正项 | 原设计 | 修正后 |
|---|--------|--------|--------|
| 1 | `toolToken` 下发 | 绑在数字人 info 接口返回 | **与数字人完全解耦**，数字人 info 不返回 toolToken |
| 2 | `toolToken` 签发方式 | 数字人 info 签发（主）+ 独立换票（补充） | **webhook 入口自动生成（主）+ 独立换票接口（补充）** |
| 3 | `toolToken` 传递方式 | 未明确 / 曾提 `env.authorization` | **写入 `msgInput.requestParams.header.X-Tool-Token`**，Agent 零改动透传；**不采用** `Zxh2Channel.env.authorization` |
| 4 | `toolToken` vs `datasetToken` | "网关按需换 datasetToken" | **平级并存**，Proxy **不负责换票** |
| 5 | `forChat=true` / `DigitalHumanChatContextVo` | 新增 | **删除**，不再需要 |
| 6 | Proxy 流水线顺序 | 白名单 → 再剥离 | **先剥离身份字段 → 再白名单校验 → 再注入 Session** |
| 7 | 技能创建 vs 工具执行 | 未划界 | 创建/管理操作**不走** Tool Proxy（见 §0.1） |
| 8 | toolCode / 身份注入 | Phase1 硬编码 Registry；**不改表** | **`skill_detail.code` 全局唯一 = toolCode**；`in_parameters.fromToken`/`tokenField` 驱动注入 |
| 9 | Agent 必填入参 | 未区分 | **`fromToken=true` 不进 Agent 必填**，由 Proxy 注入 |
| 10 | 厂级 tokenField | — | 配置写 `factoryId`；运行时键名 = Session.`factoryKey`（pigFarmId 等） |
| 11 | 参数相对默认值 | 仅静态 `default` 字符串 | `defaultType=relative` + `defaultExpr`/`defaultFormat`；**Agent 未传时 Proxy 现算**（方案 B） |

---

## 0.1 非目标与边界（Phase 1）

| 范围 | Phase 1 做法 |
|------|----------------|
| 技能创建 / 编辑（Portal / BMS） | **不走** Tool Proxy；继续 CAS 登录态 |
| `SkillSaveRequest.datasetToken` | **保持不变**：前端传入，仅用于创建时拉数据集元信息写入 skill-meta |
| 数据集 / API 集访问 | 继续走调用方自带的 `datasetToken`（PDPI STS）；与 `toolToken` 无关 |
| Proxy 换 `datasetToken` | **不做**；不调用 `ScheduleDatasetTokenService` / `PdpiStsClient` |
| 数字人 info 返回 toolToken | **不做** |
| `POST /api/tool-auth/v1/token/enrich` | **暂不实现**（Phase 2） |
| `msgInput` / `OpenClawBusinessContextBuilder.putAll` 白名单化改造 | Phase 1 **只做字段审计**，不改合并逻辑 |
| action 直连下线 | **不排期** |
| 限流 / 审计落库 | Phase 2（Phase 1 仅结构化日志） |
| BMS 协助编辑 `userId` 写创建者 vs 操作者 | **不纳入本方案**；代码审查时单独关注（提交 `2c6deb39`） |

### `toolToken` 与 `datasetToken`（平级）

```
toolToken    → agenticorcha-console-service 签发 → 访问工具代理网关（身份鉴权）
datasetToken → PDPI STS 签发       → 访问外部数据集/API 集（数据授权）
```

- 需要哪个带哪个；可并存于同一下游请求。
- Proxy 只验 `toolToken`、注入身份字段；**不换票**。
- 若下游同时需要 `datasetToken`：由调用方在请求中携带，或业务侧从既有上下文取出后自行放入下游参数——**不是** Proxy 从 `toolToken` 换出来的。

---

## 0.2 现有链路 vs 目标链路

```
【当前链路】
Agent 收到 skill-meta.json
  → Agent 自己拼 HTTP（URL=外部开放平台等，body 含 boId 等）
  → 直接调外部 API（身份参数可被伪造）

【Proxy 目标链路】
Agent 收到 skill-meta.json（试点工具 URL/入口改为 Proxy）
  → Agent 调 POST /api/tool-proxy/v1/invoke/{toolCode}
       X-Tool-Token: Bearer <toolToken>
  → Proxy：验签 → 剥身份 → 白名单 → 注入 Session → 适配器
  → INTERNAL_BEAN（Search）或 HTTP_FORWARD（toolCode=goods_search）
```

Agent 必填入参仅含业务参数；`fromToken=true`（如 boId / 厂 ID）由 Proxy 注入。

**主路径 Token 透传（Agent 零改动）**：

```
webhook → getLoginUser → ToolAuthTokenService.createToken
  → WebhookMsgInputSupport.injectToolToken
     → msgInput.requestParams.header.X-Tool-Token = "Bearer <toolToken>"
  → Agent 透传 requestParams.header → 调 Proxy 自动带鉴权
```

| 传递方式 | Agent 改动 | Phase 1 |
|----------|------------|---------|
| `requestParams.header.X-Tool-Token` | 零改动 | **采用** |
| `env.authorization` / `toolToken` 字段 | 需 Agent 感知并拼头 | **不采用** |

---

## 1. 新建文件清单

```
core/src/main/java/com/nxin/chatbot/
├── toolauth/
│   ├── config/
│   │   └── ToolAuthProperties.java          # Apollo 配置: chatbot.tool-auth.*
│   ├── domain/
│   │   ├── ToolAuthSession.java             # Redis 会话模型
│   │   └── ToolAuthTokenResponse.java       # 独立换票接口响应
│   ├── service/
│   │   ├── ToolAuthTokenService.java         # 接口
│   │   └── impl/
│   │       └── ToolAuthTokenServiceImpl.java # 签发/验证/续期/吊销
│   ├── support/
│   │   └── FactoryKeyResolver.java           # 从 WebhookVo 抽取的厂键推导（可选；或 WebhookVo 静态方法）
│   └── controller/
│       └── ToolAuthController.java           # POST /api/tool-auth/v1/token
├── toolproxy/
│   ├── config/
│   │   └── ToolProxyProperties.java          # Apollo 配置: chatbot.tool-proxy.*
│   ├── domain/
│   │   ├── (无 ToolProxyRequest 信封)
│   │   ├── ToolRegistration.java             # 单工具注册项
│   │   ├── ToolRegistry.java                 # 工具注册表
│   │   ├── AdapterType.java                  # INTERNAL_BEAN / HTTP_FORWARD
│   │   ├── IdentityInjectRule.java           # 身份注入规则
│   │   └── ToolProxyErrorCode.java           # 错误码
│   ├── adapter/
│   │   ├── ToolAdapter.java                  # 适配器接口
│   │   ├── InternalBeanAdapter.java          # Search 内部 Bean
│   │   └── SkillHttpForwardAdapter.java      # skill_detail HTTP 转发
│   ├── support/
│   │   └── ToolIdentitySupport.java          # 统一：剥离 + 注入（两适配器共用）
│   └── controller/
│       └── ToolProxyController.java          # 透传真实 HTTP：invoke/{toolCode}/**
```

**说明（相对 v1.0）**：

- **不建** `ToolAuthFilter`：鉴权在 `ToolProxyController` 内完成，避免 Filter + Controller 双重验签。
- 新增 `ToolIdentitySupport`：`INTERNAL_BEAN` / `HTTP_FORWARD` **共用**剥离与注入逻辑。

---

## 1.1 库表变更（`skill_detail.code`）

**完整 SQL**（落地文件：`docs/sql/sqlupdate/2026/2026-07-16-skill-detail-code.sql`）：

```sql
-- [2026-07-16] skill_detail 增加全局唯一 code（Tool Proxy toolCode）
ALTER TABLE `skill_detail`
  ADD COLUMN `code` VARCHAR(64) NOT NULL DEFAULT '' COMMENT '工具唯一编码（Proxy toolCode）' AFTER `name`;

UPDATE `skill_detail`
SET `code` = CONCAT('tool_', `id`)
WHERE `code` = '' OR `code` IS NULL;

UPDATE `skill_detail`
SET `code` = 'goods_search'
WHERE `id` = 5191;

ALTER TABLE `skill_detail`
  ADD UNIQUE KEY `uk_skill_detail_code` (`code`);
```

**后端贯通**：`SkillDetail` / Param / Dao XML（resultMap、insert、update、`selectByCode`）+ 新建按 function_detail 规则自动生成 code、全局唯一、编辑不可改；历史 SQL 回填 `tool_{id}`。

**管理端**：工具新增/编辑表单增加 `code`（新建可填，编辑只读）。详见补充设计文档 §5。

---

## 1.2 `in_parameters` JSON 扩展（不改列）

每行增加：

- `fromToken`、`tokenField`（身份注入；不进 Agent 必填）  
- `defaultType`、`defaultExpr`、`defaultFormat`（相对时间；**调用时**由 Proxy 补全，见补充设计 §4.1）

管理端请求参数表加对应列。下发 Agent meta 时过滤 `fromToken=true`；相对默认**不算死日期**进 meta（可带表达式说明）。

---

## 2. 修改文件清单

| 文件 | 改动 |
|------|------|
| `docs/sql/sqlupdate/2026/2026-07-16-skill-detail-code.sql` | 新增 `code` 列 + 回填 + 唯一索引 |
| `SkillDetail.java` + `SkillDetailDao.xml` 等 | 实体/Mapper/`selectByCode`/保存校验 |
| `core/src/main/resources/application.yml` | 新增 `chatbot.tool-auth.*`、`chatbot.tool-proxy.*`（密钥仅占位，生产 Apollo） |
| `ConversationChatChannelController.java` | webhook：`getLoginUser` + `setBoId` 之后、**async 分支之前**签发并注入 toolToken |
| `WebhookMsgInputSupport.java` | 新增 `injectToolToken(WebhookVo, toolToken)` |
| `WebhookVo.java`（或新建 `FactoryKeyResolver`） | 抽取 `resolveFactoryKey(systems, factoryId)` 静态方法，供 Session 构建复用 |
| `SearchServiceImpl.java` | 修复 `conjunctionSearch` 未 `return`；拆分 keyword / boId 校验 |
| `RedisConstants.java` | 新增 tool-auth Redis key 常量 |
| 技能 meta 下发路径（ZXH2 / OpenClaw 等） | 过滤 `fromToken=true`，不进 Agent 必填 |
| `nxin-manage-back-ui`：`Skill/DetailDialog` | `code` + `fromToken`/`tokenField` 列 |
| （文档交付）`docs/sdd/action/design/...-msginput-field-audit.md` | Phase 1：`msgInput` 字段审计表（见 Step 0） |

---

## 3. 详细实施步骤

### Step 0: `msgInput` 字段审计（Phase 1 交付物，不改合并逻辑）

**目的**：为 Phase 2 白名单化做准备；避免 Phase 1 误改 `OpenClawBusinessContextBuilder.putAll(msgInput)` / `Zxh2Channel` 破坏现网。

**产出**：在 `docs/sdd/action/design/` 下新增审计表（可与本 plan 同目录），至少覆盖：

| 字段 / 写入点 | 写入位置（类/方法） | 用途 | Phase 2 建议 |
|---------------|---------------------|------|--------------|
| `requestParams` | `WebhookMsgInputSupport.mergeExRequestParams` / `injectToolToken` | 透传头与参数 | 保留 |
| `datasetToken` | 前端 / 通道 | 数据集访问 | 保留（与 toolToken 平级） |
| `skillIds` | `WebhookMsgInputSupport.deduplicateSkillIds` | 技能裁剪 | 保留 |
| `appendSessionContentType` | webhook 入参 | 会话上下文注入开关 | 保留 |
| `expert_channel` / `exId` 等 | 各通道 / 业务 | 扩展 | 审计后决定 |
| `OpenClawBusinessContextBuilder` L28 `putAll(msgInput)` | OpenClaw 上下文 | 全量合并 | Phase 2：白名单 + 未知字段告警不拦截 |

**验收**：表格列出「写入方 + 读取方」；Phase 1 **不改** `putAll` 行为。

---

### Step 1: Apollo 配置（仅可变项；固定常量在 Properties 类内）

```yaml
# application.yml / Apollo（secret 勿提交真实值）
chatbot:
  tool-auth:
    enabled: true
    secret: ${TOOL_AUTH_SECRET:}
  tool-proxy:
    enabled: true
    audit-enabled: true
```

固定：`ToolAuthProperties.DEFAULT_*`、`RedisConstants.TOOL_AUTH_SESSION`、`ToolProxyProperties.INVOKE_PATH_PREFIX`。

**`ToolProxyProperties.java`**：

```java
@Data
@Component
@ConfigurationProperties(prefix = "chatbot.tool-proxy")
public class ToolProxyProperties {
    private boolean enabled = true;
    private boolean auditEnabled = true;
}
```

---

### Step 2: Redis 会话模型（`ToolAuthSession`）+ 常量

```java
@Data
public class ToolAuthSession implements Serializable {
    /** 会话唯一标识 (UUID) */
    private String sid;
    /** 用户 ID (boId) — 全局必填 */
    private String userId;
    private String enterpriseId;
    private String groupId;
    /** 场类型 (1猪/2鸡/3羊/7兔/8鸭) */
    private Integer systems;
    private String factoryId;
    /** 由 systems+factoryId 按 WebhookVo 规则推导；禁止另写 switch */
    private String factoryKey;
    private Long humanId;
    private String humanCode;
    private String accountId;
    private String conversationId;
    private Set<String> allowedToolCodes;
    private long issuedAt;
    private long expireAt;
    /** chat | api；调度二期再扩 */
    private String actor;
}
```

**禁止**：

- Session **不存** `datasetToken`（平级凭证，不经 Proxy 换票）。
- 构建 Session **禁止** `putAll(msgInput)`；只白名单映射 `WebhookVo` / 换票 body 字段。

**`RedisConstants` 新增**（只写一处，勿重复）：

```java
public static final String TOOL_AUTH_SESSION = "chatbot:tool-auth:session:";
public static final String TOOL_AUTH_IDX_USER = "chatbot:tool-auth:idx:user:";
public static final String TOOL_AUTH_IDX_USER_HUMAN = "chatbot:tool-auth:idx:user:human:";
```

---

### Step 3: Token 签发/验证服务（`ToolAuthTokenService`）

**接口**：

```java
public interface ToolAuthTokenService {
    /**
     * 创建会话并签发 JWT toolToken。
     * @param userId  必填，登录态注入
     * @param context 可选上下文（enterpriseId/groupId/factory*/human*/...）
     * @return toolToken (JWT compact string)
     */
    String createToken(String userId, ToolAuthSession context);

    /**
     * 验证 toolToken 并返回 Session；无效返回 null。
     * 距过期不足 refreshAheadSeconds 时滑动续期。
     */
    ToolAuthSession verifyToken(String compactJwt);

    void renewIfNeeded(String sid);

    void revoke(String sid);
}
```

**实现要点**（`ToolAuthTokenServiceImpl`）：

1. **JWT**：HS512；claims `{sid, sub=userId, aud=tool-gateway, iss=chatbot-tool-auth, typ=tool, hid=humanId?, iat, exp=+120min}`
2. **Redis**：`SET chatbot:tool-auth:session:{sid} = JSON(ToolAuthSession)`，TTL 对齐 JWT exp
3. **索引**：`SET chatbot:tool-auth:idx:user:{userId} = sid`；有 humanId 时再建 `...:human:{humanId}`
4. **验证**：验签 → 读 Redis → 校验 exp → `renewIfNeeded`
5. **`factoryKey`**：调用 `WebhookVo.resolveFactoryKey` / `FactoryKeyResolver`，**禁止**复制 switch
6. **密钥**：`secret` 为空时启动告警且签发失败（避免空钥上线）

---

### Step 4: Webhook 入口自动签发（`ConversationChatChannelController`）

**改造点**：在 `chatChannelWebhook` 中，`setBoId` 之后、**`async` 分支之前**签发并注入（异步通道同样需要透传）。

参考现有 `ConversationChatChannelController.java` ~L63-86：

```java
UserVo userVo = getLoginUser(request);
if (uri.startsWith("/api/ex/") && userVo == null) {
    log.warn("[webhook] ex路径未获取到登录用户，拒绝请求");
    return null;
}
webhookVo.setIpAddress(IpUtils.getIpAddr(request));
webhookVo.setReqUrl(request.getRequestURL().toString());
if (userVo != null) {
    webhookVo.setBoId(userVo.getBoId());
}

// ===== 新增：签发 toolToken（须在 async 分支之前）=====
if (userVo != null && toolAuthProperties.isEnabled()) {
    ToolAuthSession session = buildSessionFromWebhook(webhookVo, userVo);
    String toolToken = toolAuthTokenService.createToken(
            String.valueOf(userVo.getBoId()), session);
    WebhookMsgInputSupport.injectToolToken(webhookVo, toolToken);
    log.info("[webhook] toolToken issued sid={} boId={}", session.getSid(), userVo.getBoId());
}
// ===== 新增结束 =====

webhookTraceSupport.applyWebhook(webhookVo);
// ... 原有 async / sync 分支不变
```

**与 `mergeExRequestParams` 的顺序**：

1. `/api/ex/` 先 `mergeExRequestParams`（写 X-App-* 等）
2. 再 `injectToolToken`（写 `X-Tool-Token`）  
   → 避免商城头合并覆盖 Bearer；`X-Tool-Token` 由服务端签发覆盖客户端伪造值。

**`buildSessionFromWebhook`**（白名单，禁止 `putAll(msgInput)`）：

```java
private ToolAuthSession buildSessionFromWebhook(WebhookVo vo, UserVo userVo) {
    ToolAuthSession session = new ToolAuthSession();
    session.setUserId(String.valueOf(userVo.getBoId()));
    session.setEnterpriseId(vo.getEnterpriseId());
    session.setGroupId(vo.getGroupId());
    session.setSystems(vo.getSystems());
    session.setFactoryId(vo.getFactoryId());
    if (vo.getSystems() != null && StringUtils.isNotEmpty(vo.getFactoryId())) {
        session.setFactoryKey(vo.getFactoryKey());
    }
    session.setConversationId(vo.getConversationId());
    session.setActor("chat");
    if (vo.getType() != null && vo.getType() == 3 && StringUtils.isNotBlank(vo.getCode())) {
        session.setHumanCode(vo.getCode());
    }
    if (vo.getType() != null && vo.getType() != 3 && StringUtils.isNotBlank(vo.getCode())) {
        session.setAccountId(vo.getCode());
    }
    return session;
}
```

---

### Step 5: `WebhookMsgInputSupport.injectToolToken`

仿照 `mergeExRequestParams`，写入 `requestParams.header.X-Tool-Token`：

```java
/**
 * 将 toolToken 写入 {@code msgInput.requestParams.header.X-Tool-Token}，
 * Agent 透传后调用 Proxy 时自动携带。客户端已有 X-Tool-Token 一律覆盖。
 */
public static void injectToolToken(WebhookVo webhookVo, String toolToken) {
    if (webhookVo == null || StringUtils.isBlank(toolToken)) {
        return;
    }
    JSONObject msgInput = parseOrCreateMsgInput(webhookVo.getMsgInput());
    JSONObject requestParams = msgInput.getJSONObject(MSG_INPUT_KEY_REQUEST_PARAMS);
    if (requestParams == null) {
        requestParams = new JSONObject();
    }
    ensureObjectNode(requestParams, "query");
    ensureObjectNode(requestParams, "body");
    ensureObjectNode(requestParams, "form");
    JSONObject headerNode = requestParams.getJSONObject("header");
    if (headerNode == null) {
        headerNode = new JSONObject();
    }
    headerNode.put("X-Tool-Token", "Bearer " + toolToken);
    requestParams.put("header", headerNode);
    msgInput.put(MSG_INPUT_KEY_REQUEST_PARAMS, requestParams);
    webhookVo.setMsgInput(msgInput.toJSONString());
}
```

---

### Step 6: 独立换票接口（`ToolAuthController`）

补充路径：前端直调 Proxy、调试、跨会话、切换组织/厂上下文。

```java
@RestController
@RequestMapping("/api/tool-auth/v1/")
public class ToolAuthController extends BaseController {

    @Resource
    private ToolAuthTokenService toolAuthTokenService;
    @Resource
    private ToolAuthProperties toolAuthProperties;

    /**
     * 独立换票 / 刷新 / 切换上下文。
     * userId 禁止客户端指定，由登录态注入。
     */
    @PostMapping("token")
    public SysResult<?> issueToken(@RequestBody JSONObject body, HttpServletRequest request) {
        if (!toolAuthProperties.isEnabled()) {
            return SysResult.fail("tool-auth 未启用");
        }
        Long boId = getLoginUserBoId(request);
        if (boId == null) {
            return SysResult.fail("用户未登录");
        }
        ToolAuthSession session = new ToolAuthSession();
        session.setUserId(String.valueOf(boId));
        session.setEnterpriseId(body.getString("enterpriseId"));
        session.setGroupId(body.getString("groupId"));
        session.setFactoryId(body.getString("factoryId"));
        session.setSystems(body.getInteger("systems"));
        if (body.get("humanId") != null) {
            session.setHumanId(body.getLong("humanId"));
        }
        session.setHumanCode(body.getString("humanCode"));
        session.setConversationId(body.getString("conversationId"));
        session.setActor("api");
        if (session.getSystems() != null && StringUtils.isNotEmpty(session.getFactoryId())) {
            session.setFactoryKey(WebhookVo.resolveFactoryKey(session.getSystems(), session.getFactoryId()));
        }

        String toolToken = toolAuthTokenService.createToken(String.valueOf(boId), session);
        long expireAt = System.currentTimeMillis()
                + toolAuthProperties.getExpireMinutes() * 60_000L;

        ToolAuthTokenResponse resp = new ToolAuthTokenResponse();
        resp.setToolToken(toolToken);
        resp.setExpireAt(expireAt);
        resp.setExpiresIn(toolAuthProperties.getExpireMinutes() * 60);
        // 返回上下文时勿回传敏感密钥；Session 本身无 token 密文
        resp.setContext(session);
        return SysResult.success(resp);
    }
}
```

**前置**：将 `WebhookVo#getFactoryKey()` 规则抽为 `WebhookVo.resolveFactoryKey(Integer systems, String factoryId)`（或 `FactoryKeyResolver`），实例方法委托静态方法。

---

### Step 7: 工具注册表（`ToolRegistry`）

**Phase 1 硬编码两个试点族**，不改表：

```java
@Component
public class ToolRegistry {

    private final Map<String, ToolRegistration> registry = new LinkedHashMap<>();

    @PostConstruct
    public void init() {
        register(ToolRegistration.builder()
            .toolCode("search.conjunction")
            .adapter(AdapterType.INTERNAL_BEAN)
            .requiredContext(Set.of("userId", "enterpriseId"))
            .argsWhitelist(Set.of("keyword", "rule", "pageIndex", "pageSize"))
            .skillBindable(true)
            .directCallable(true)
            .build());

        register(ToolRegistration.builder()
            .toolCode("search.itemRule")
            .adapter(AdapterType.INTERNAL_BEAN)
            .requiredContext(Set.of("userId", "enterpriseId"))
            .argsWhitelist(Set.of("keyword", "rule", "pageIndex", "pageSize"))
            .skillBindable(true)
            .directCallable(true)
            .build());

        register(ToolRegistration.builder()
            .toolCode("search.itemRuleSimple")
            .adapter(AdapterType.INTERNAL_BEAN)
            .requiredContext(Set.of("userId", "enterpriseId"))
            .argsWhitelist(Set.of("keyword", "rule", "pageIndex", "pageSize"))
            .skillBindable(true)
            .directCallable(true)
            .build());

        register(ToolRegistration.builder()
            .toolCode("skill.goodsSearch")
            .skillId(5191L)
            .adapter(AdapterType.HTTP_FORWARD)
            .requiredContext(Set.of("userId"))
            .argsWhitelist(Set.of("nameLike"))
            .identityInject(List.of(
                new IdentityInjectRule("userId", "boId", true)
            ))
            .skillBindable(true)
            .directCallable(true)
            .build());
    }

    public ToolRegistration get(String toolCode) { /* ... */ }
    public boolean contains(String toolCode) { /* ... */ }
}
```

---

### Step 8: 代理统一入口（`ToolProxyController`）

**强制流水线顺序**（评审检查点）：

```
1. 验 toolToken → Session
2. path 解析 toolCode → Registry / skill_detail.code
3. 校验 requiredContext（缺 → 40302）
4. 【先】剥离身份字段（STRIP_KEYS）
5. 【再】args 白名单校验（非法 key → 40001）
6. 【再】按 Session + identityInject 注入
7. 补相对/静态默认；按 location 拆参
8. dispatch → 审计日志
```

```java
@RestController
@RequestMapping("/api/tool-proxy/v1/")
public class ToolProxyController {

    @PostMapping("invoke/{toolCode}")
    // 实际：GET/POST/PUT + invoke/{toolCode}/**
    public SysResult<?> invoke(@PathVariable String toolCode, HttpServletRequest request, ...) {
        // 从真实 HTTP 采集 query/header/path/body/form，非 JSON 信封
        ...
    }
}
```

无 `ToolProxyRequest` 信封；Agent 协议与直连 skill meta 一致。

**身份剥离名单**（客户端传入一律丢弃；含 `datasetToken`——Proxy 不替下游代持换票）：

```java
public static final Set<String> STRIP_KEYS = Set.of(
    "userId", "boId", "sender", "orgId", "enterpriseId", "groupId",
    "factoryId", "factoryKey", "systems",
    "pigFarmId", "chickenFarmId", "sheepFarmId", "rabbitFarmId", "duckFarmId",
    "humanId", "accountId", "datasetToken", "token", "X-Tool-Token", "x-tool-token"
);
```

**`ToolIdentitySupport`（统一注入）**：

```java
@Component
public class ToolIdentitySupport {

    public JSONObject stripIdentity(JSONObject args) {
        JSONObject out = new JSONObject();
        for (String key : args.keySet()) {
            if (!STRIP_KEYS.contains(key)) {
                out.put(key, args.get(key));
            }
        }
        return out;
    }

    public JSONObject injectFromSession(ToolRegistration reg, JSONObject args, ToolAuthSession session) {
        JSONObject safe = new JSONObject(args);
        safe.put("userId", session.getUserId());
        if (session.getEnterpriseId() != null) {
            safe.put("enterpriseId", session.getEnterpriseId());
        }
        if (session.getGroupId() != null) {
            safe.put("groupId", session.getGroupId());
        }
        if (session.getFactoryKey() != null && session.getFactoryId() != null) {
            safe.put(session.getFactoryKey(), session.getFactoryId());
        }
        if (reg.getIdentityInject() != null) {
            for (IdentityInjectRule rule : reg.getIdentityInject()) {
                if ("userId".equals(rule.sessionField()) && "boId".equals(rule.targetPath())) {
                    safe.put("boId", session.getUserId());
                }
            }
        }
        return safe;
    }
    // validateRequiredContext / validateArgsWhitelist ...
}
```

**错误码**：

```java
public final class ToolProxyErrorCode {
    public static final int TOKEN_INVALID = 40101;
    public static final int FORBIDDEN = 40301;
    public static final int CONTEXT_MISSING = 40302;
    public static final int PARAM_INVALID = 40001;
    public static final int TOOL_NOT_FOUND = 40401;
    public static final int DOWNSTREAM_FAIL = 50201;
}
```

---

### Step 9: Search 内部 Bean 适配器（`InternalBeanAdapter`）

**前置校验**：Proxy 路径下 `boId` 来自 Session，`boId==0` 校验无意义；适配器**自行**校验 `keyword` 非空，不依赖 `SearchServiceImpl` 防误打下游。

```java
@Component
public class InternalBeanAdapter implements ToolAdapter {

    @Resource
    private SearchService searchService;

    @Override
    public SysResult<?> invoke(ToolRegistration reg, JSONObject args) {
        String keyword = args.getString("keyword");
        if (StringUtils.isBlank(keyword)) {
            return SysResult.fail(ToolProxyErrorCode.PARAM_INVALID, "keyword 不能为空");
        }
        return switch (reg.getToolCode()) {
            case "search.conjunction" -> {
                SearchParams params = new SearchParams();
                params.setBoId(Long.parseLong(args.getString("userId")));
                params.setEnterpriseId(args.getString("enterpriseId"));
                params.setKeyword(keyword);
                if (args.containsKey("rule")) {
                    params.setRule(args.getInteger("rule"));
                }
                if (args.containsKey("pageIndex")) {
                    params.setPageIndex(args.getInteger("pageIndex"));
                }
                if (args.containsKey("pageSize")) {
                    params.setPageSize(args.getInteger("pageSize"));
                }
                yield searchService.conjunctionSearch(params);
            }
            case "search.itemRule" -> yieldItemRule(args, false);
            case "search.itemRuleSimple" -> yieldItemRule(args, true);
            default -> SysResult.fail("不支持的 toolCode");
        };
    }

    private SysResult<?> yieldItemRule(JSONObject args, boolean v2) {
        Map<String, Object> paramMap = new HashMap<>();
        paramMap.put("userId", args.getString("userId"));
        paramMap.put("enterpriseId", args.getString("enterpriseId"));
        paramMap.put("keyword", args.getString("keyword"));
        if (args.containsKey("rule")) {
            paramMap.put("rule", args.getInteger("rule"));
        }
        if (args.containsKey("pageIndex")) {
            paramMap.put("pageIndex", args.getInteger("pageIndex"));
        }
        if (args.containsKey("pageSize")) {
            paramMap.put("pageSize", args.getInteger("pageSize"));
        }
        return v2 ? searchService.itemRuleSearchV2(paramMap) : searchService.itemRuleSearch(paramMap);
    }
}
```

---

### Step 10: skill_detail HTTP 转发适配器（`SkillHttpForwardAdapter`）

```java
@Component
@Slf4j
public class SkillHttpForwardAdapter implements ToolAdapter {

    @Override
    public SysResult<?> invoke(ToolRegistration reg, JSONObject args) {
        // 1. 按 skill_detail.code 加载
        // 2. ForwardParamLocationSupport.split：query|header|path|formData|body
        // 3. applyPath + appendQuery；有 formData 或 contentType=form → POST form，否则 POST JSON / GET
        ...
    }
}
```

> 不再把全部 args 塞进 body；`location` 对齐 OpenAPI 2.0（含 `formData`）。

**说明**：身份注入已在 `ToolIdentitySupport` 完成；本适配器只负责读表代发，避免再写一套剥离逻辑。

---

### Step 11: 修复 `SearchServiceImpl.conjunctionSearch`

**文件**：`core/src/main/java/com/nxin/chatbot/action/service/impl/SearchServiceImpl.java` ~L47-49

**修改前**：

```java
if (0L == searchParams.getBoId() || StringUtils.isBlank(searchParams.getKeyword())) {
    SysResult.fail("boId | keyword 不能为空");
}
```

**修改后**：

```java
if (StringUtils.isBlank(searchParams.getKeyword())) {
    return SysResult.fail("keyword 不能为空");
}
// Proxy 路径：boId 由 Session 注入，boId==0 校验无意义
// 直连路径：boId 为 0 时仍可走下游现有逻辑，不在此阻断
```

---

## 4. 管理端 / 前端对接

### 4.1 管理端（BMS）

**本次无改动**。

- 技能创建/编辑继续 CAS；不经过 Tool Proxy。
- 数字人查询接口不返回 toolToken。
- BMS 协助编辑时 `userId` 写操作者还是创建者：与本方案无关，审查时单独看。

### 4.2 前端 / Agent

| 场景 | 如何拿 toolToken | 如何调 Proxy |
|------|------------------|--------------|
| 对话中 Agent 调工具（主） | webhook 已写入 `requestParams.header.X-Tool-Token` | 透传 header；**Agent 零改动** |
| 前端直调 Proxy / 调试 / 跨会话 | `POST /api/tool-auth/v1/token`，自行管 TTL | `X-Tool-Token: Bearer <toolToken>` |
| 数据集元数据 / 技能保存 | **仍用** `SkillSaveRequest.datasetToken` | **不走** Proxy |

**不要**依赖 `env.authorization.toolToken`（评审草稿中的备选已否决）。

---

## 5. 单测清单

| 测试文件 | 覆盖内容 |
|----------|----------|
| `ToolAuthTokenServiceImplTest` | 签发→验证→过期→吊销→滑动续期；factoryKey 推导 |
| `ToolProxyControllerTest` | args 伪造 `userId`/`enterpriseId`/`boId` **不生效** |
| | 缺 `requiredContext`（如 Search 缺 enterpriseId）→ **40302** |
| | Session 过期 / 删 Redis → **40101** |
| | toolCode 未注册 → **40401** |
| | 白名单外参数 → **40001** |
| | **顺序**：先带伪造身份字段再带白名单外字段，确认剥离后再校验 |
| `InternalBeanAdapterTest` | 空 `keyword` → fail，**不调用** SearchService |
| `SearchServiceImplTest` | 空 keyword → `return fail`；正常 keyword 可走通 |
| `WebhookMsgInputSupportTest` | `injectToolToken` 写入 header；已有 header 时覆盖 X-Tool-Token、保留其它键 |
| `ConversationChatChannelController`（可选切片） | 登录用户存在时 msgInput 含 Bearer |

---

## 6. 实施顺序

```
0. msgInput 字段审计文档（只读梳理，不改代码）
0.5 skill_detail.code：SQL → Entity/Mapper/selectByCode/保存校验 → 管理端 code 字段
0.6 in_parameters fromToken/tokenField + 相对默认值：管理端列 + meta 过滤 + RelativeDefaultValueResolver
1. ToolAuthProperties + ToolProxyProperties + application.yml
2. ToolAuthSession + RedisConstants + FactoryKeyResolver / WebhookVo 静态方法
3. ToolAuthTokenService + Impl
4. ToolAuthController（独立换票）
5. WebhookMsgInputSupport.injectToolToken
6. ConversationChatChannelController（webhook 签发，async 前）
7. ToolRegistry（Search 静态）+ 从 in_parameters 解析 HTTP 工具注入/默认规则
8. ToolProxyController（剥离→白名单→注入→补相对默认；HTTP 按 code 查表）
9. InternalBeanAdapter（含 keyword 前置校验）
10. SkillHttpForwardAdapter（按 code=goods_search 代发）
11. SearchServiceImpl bug 修复
12. 单测（含 last_month_start/end、格式、月末边界）
13. 联调（Search + goods_search；fromToken；厂级键名；相对默认）
```

---

## 7. Phase 1 关键检查点（实施时对照）

1. **签发**
   - 主：webhook → Session 白名单映射 → `requestParams.header`
   - 补：`POST /api/tool-auth/v1/token`
   - 禁止数字人 info 返回 toolToken；禁止 `putAll(msgInput)` 建 Session
2. **Proxy**
   - 剥离在白名单**之前**
   - Search / goodsSearch 注入走同一 `ToolIdentitySupport`
   - 不换 `datasetToken`
3. **Search**
   - `conjunctionSearch` 必须 `return`
   - 适配器侧校验 keyword
4. **边界**
   - 技能创建不走 Proxy；`SkillSaveRequest.datasetToken` 不动
5. **code / fromToken / 相对默认**
   - `skill_detail.code` 全局唯一 = `toolCode`；5191 → `goods_search`
   - `fromToken=true` 不进 Agent 必填；`tokenField=factoryId` 运行时键名跟 `factoryKey`
   - 相对默认：Agent 未传 → Proxy 按 `defaultExpr`+`defaultFormat` 现算（Asia/Shanghai）

---

## 8. 验收标准（Phase 1）

- [ ] webhook 登录用户可自动拿到 `X-Tool-Token: Bearer …`（含 async）
- [ ] 独立换票接口返回 `toolToken` + `expireAt`
- [ ] Proxy 越权：伪造 `boId`/`userId`/`enterpriseId` 无效
- [ ] `requiredContext` 缺失 → 40302
- [ ] Token 无效/过期 → 40101
- [ ] `search.conjunction` 空 keyword 不打下游
- [ ] `toolCode=goods_search` 代发时 body.boId 来自 Session（`fromToken`+`userId`）
- [ ] `fromToken=true` 参数不出现在 Agent 必填 schema
- [ ] `tokenField=factoryId` 注入键为当前 `pigFarmId` 等
- [ ] `skill_detail.code` 全局唯一；5191 为 `goods_search`
- [ ] Agent 省略时间参数时，`last_month_start`/`last_month_end` 按调用时补全，格式含 `yyyy-MM-dd` 与 `yyyy-MM-dd HH:mm:ss`
- [ ] 技能保存仍可用前端 `datasetToken`；Proxy 日志无「换 datasetToken」逻辑
- [ ] 数字人 info 响应无 `toolToken` 字段
- [ ] `msgInput` 审计表已提交

---

## 9. 与设计文档 / 评审的差异对照

| 原设计文档 / 评审前 | Phase 1 执行方案（v1.2） |
|--------------------|-------------------------|
| Portal human/info 签发 toolToken | **删除** |
| `forChat` / `DigitalHumanChatContextVo` | **删除** |
| "网关按需换 datasetToken" | **平级并存，Proxy 不换票** |
| `env.authorization` 下发 | **不采用**；用 `requestParams.header` |
| 白名单后再剥离 | **先剥离再白名单再注入** |
| 技能创建 Token 边界不清 | **明确非目标：创建不走 Proxy** |
| msgInput 直接白名单化 | Phase 1 **仅审计** |
| `ToolAuthFilter` | **不做**（Controller 内鉴权） |
| Phase1 **不改表** / Registry 硬编码 toolCode | **改表加 `code`**；HTTP 工具按 code + `fromToken` 配置 |
| Agent 入参含身份字段 | **`fromToken` 剔除出 Agent 必填** |
| `token/enrich` / 限流 / 审计落库 | **Phase 2** |
