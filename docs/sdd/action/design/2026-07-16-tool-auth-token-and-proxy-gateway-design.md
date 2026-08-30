# 工具认证 Token（JWT）与工具调用代理网关方案

> 版本：v1.2.0  
> 日期：2026-07-17  
> 状态：设计草案（评审决策已收敛）  
> 修订：…；**v1.2.0：Proxy 透传 Agent 真实 HTTP（废弃 args / JSON 分桶信封）**

---

## 0. 已确认决策

| 项 | 决策 |
|----|------|
| Token 默认 TTL | **120 分钟**（可配置；滑动续期对齐 zfn） |
| 签发时机 | **用户端对话场景取数字人信息时签发**；另提供**独立换票接口**。管理端/非对话纯浏览 info **可不签发** |
| 身份字段 | **仅 userId 全局必填**；`enterpriseId`/`groupId`/`factory*`/`humanId` 按产品选填，工具用 `requiredContext` 声明 |
| 数字人参数 | 换票可扩展携带当前产品上下文；返回 `toolToken`（不写缓存实体） |
| Phase 1 试点 | **① Search**（内部 Bean）；**② skill_detail#5191 `goodsSearch`**（表注册 HTTP，Proxy 代发） |
| 代理对象 | **以 `skill_detail` 注册的接口为主**（读 url/method/in_parameters）；Search 等内部 action 为特例适配器 |
| skill 表升级 | **Phase1 增加 `skill_detail.code`（全局唯一 = toolCode）**；身份注入写在 `in_parameters.fromToken`/`tokenField`（见补充设计）。Phase2 可选 `skill_property.ex` |
| action 直连下线 | **暂不列时间表** |
| toolToken 持有 | **前端管理**；请求工具时代入 `X-Tool-Token` |

---

## 1. 背景与问题

### 1.1 现状痛点（对照现有代码）

| 问题 | 现有代码表现 |
|------|----------------|
| 无统一工具身份凭证 | 上下文散落在 `WebhookVo`、`msgInput`、`Zxh2Channel.env.authorization`、`OpenClawBusinessContextBuilder`、ClawAgent `env` |
| 越权风险 | `SearchController` **无登录校验**，`userId`/`enterpriseId`/`orgId` 全靠 body；`Zxh2Channel` 信任 `msgInput.datasetToken` |
| 工具入口碎片化 | `action/*`（含 Search、OA、Zlw 等）各域直连 HTTP，**缺少**面向工具调用的统一鉴权代理层；与「对接外部网关系统」的 `GatewaySkillController` 不是同一概念 |
| 认证割裂 | CAS Session、`MallAuthFilter` ticket、`jwt.external` 验签、`ScheduleDatasetTokenService` STS 四套并存 |
| 组织/厂级上下文可选 | `enterpriseId`/`groupId`/`factoryId`/`factoryKey`/`humanId` **非全局必填**；不同产品身份要求不同。会话表目前只持久化 `enterpriseId`，不影响「仅 userId 即可」的产品 |

### 1.2 目标

1. **工具 Token**：对话场景取数字人信息 / 独立换票签发；JWT + Redis 缓存业务上下文（TTL 120min）。
2. **工具调用代理**：统一入口；**代理 `skill_detail` 表注册的接口**（及少量内部 Bean 适配）；从 Token 强制覆盖身份参数；防越权。
3. **双模式**：技能挂载与独立调用共用 Proxy。

### 1.3 非目标（本期）

- 不替换 CAS / 商城 ticket 用户登录主链路。
- 不设 action 直连接口下线时间表。
- 不引入完整 MCP OAuth 2.1 / RFC 8693 外部 IdP（预留演进，见 §10）。

---

## 2. 业界对标与选型（摘要）

采用 **「短 JWT 指针 + Redis 业务会话 + 工具代理强制注入」**，对齐 MCP Gateway / OBO 安全目标，实现成本贴合现有 zfn 模式与 CAS 体系。

| 决策 | 选择 |
|------|------|
| Token 形态 | JWT 仅含 `sid` + 最小 claims；业务在 Redis |
| 业务上下文 | `ToolAuthSession`，字段与 `WebhookVo` / `OpenClawBusinessContextBuilder` 同源 |
| 防越权 | 网关剥离客户端身份字段后注入 Session **已有**值 |
| 下游凭证 | 网关按需换 `datasetToken`（复用 `ScheduleDatasetTokenService` / `PdpiStsClient`） |
| 前端持有 | 前端管理 `toolToken`，调用 Proxy 时带 Bearer |

---

## 3. 与现有代码的契合点

### 3.0 身份字段完备性（产品差异）

> **全局硬性要求：仅 `userId`（boId）。**  
> `enterpriseId`、`groupId`、`factoryId`、`factoryKey`、`humanId` 等为**可携带上下文**，是否必填由**产品场景 + 具体工具**声明，不要求一次换票凑齐全部字段。

| 字段 | 全局签发 | 工具调用时 |
|------|----------|------------|
| `userId` / `boId` | **必填**（登录态注入，禁止客户端指定） | **必填**；Proxy 始终注入 |
| `enterpriseId` | 选填；有则写入 Session | 仅当工具 `requiredContext` 含该字段时校验非空并注入 |
| `groupId` | 选填 | 同上 |
| `factoryId` + `factoryKey` | 选填（成对出现更佳） | 同上；`requiresFactory=true` 的工具才强制 |
| `humanId` / `humanCode` | 选填（对话数字人场景建议带） | ACL/技能绑定需要时校验；纯独立工具可不依赖 |
| `accountId` / `systems` | 选填 | 按工具需要 |

**防越权原则不变**：凡 Session 中**已有**的身份字段，调用时以 Session 为准覆盖客户端传入；Session 中**没有**的字段，不臆造、不强制补齐（除非该工具声明 required）。

`ToolRegistry` 增加 `requiredContext: Set<String>`，例如：

```text
search.conjunction     → requiredContext = [userId, enterpriseId]   # 对齐现有 orgId 逻辑
skill.goodsSearch / goods_search → requiredContext = [userId]   # skill_detail.code=goods_search；注入 boId
gateway.weatherByName  → requiredContext = [userId]                 # 示例
某厂级业务工具         → requiredContext = [userId, factoryKey, factoryId]
```

缺 required → 返回 `40302`（缺少该工具强制业务上下文），**不是**「Token 身份不完整」。

#### 3.0.1 厂级字段：`systems` + `factoryId` → `pigFarmId` 等（对齐 WebhookVo）

换票 / 数字人 info / Proxy 注入时，厂级上下文的解析与落库**必须复用** `WebhookVo#getFactoryKey()` 同一规则（可抽公共方法，禁止另写一套 switch）：

```160:177:core/src/main/java/com/nxin/chatbot/rasa/vo/WebhookVo.java
public String getFactoryKey() {
    if (null == this.systems || StringUtils.isEmpty(this.factoryId)) {
        return null;
    }
    //1：猪场 pigFarmId
    //2：鸡场 chickenFarmId
    //3：羊场 sheepFarmId
    //7：兔场 rabbitFarmId
    //8：鸭场 duckFarmId
    return switch (this.systems) {
        case 1 -> "pigFarmId";
        case 2 -> "chickenFarmId";
        case 3 -> "sheepFarmId";
        case 7 -> "rabbitFarmId";
        case 8 -> "duckFarmId";
        default -> null;
    };
}
```

| systems | factoryKey（注入下游参数名） |
|---------|------------------------------|
| 1 | `pigFarmId` |
| 2 | `chickenFarmId` |
| 3 | `sheepFarmId` |
| 7 | `rabbitFarmId` |
| 8 | `duckFarmId` |
| 其它 / 缺 `systems` 或 `factoryId` | `factoryKey=null`，**不注入**厂级键 |

**Session 存法**：

```text
systems       Integer?     // 原始值
factoryId     String?      // 原始厂级 id
factoryKey    String?      // = getFactoryKey()；仅 systems+factoryId 齐全且映射命中时有值
```

**注入下游**（与 `OpenClawBusinessContextBuilder` / `Zxh2Channel` / `ScheduleWebhookAssembler.applyFactoryKeyToPayload` 一致）：

```text
if (factoryKey != null && factoryId != null) {
    args.put(factoryKey, factoryId);   // 例：pigFarmId -> "2103..."
}
// 同时可保留 factoryId、systems 供审计；客户端传入的 pigFarmId 等一律剥离后按 Session 覆盖
```

数字人 info / 独立换票请求只需传 `systems` + `factoryId`（与 webhook 一致），**不必**由前端直接传 `pigFarmId` 字符串键名；服务端换算。

### 3.1 字段同源映射（权威）

| ToolAuthSession | WebhookVo | OpenClaw / Zxh2 auth | 说明 |
|-----------------|-----------|----------------------|------|
| `userId`/`boId` | `boId` | `userId`/`boId` | **唯一全局必填** |
| `enterpriseId` | `enterpriseId` | `enterpriseId` | 选填；Search 等工具可要求 |
| `groupId` | `groupId` | `groupId` | 选填；按产品 |
| `factoryKey`+`factoryId` | `getFactoryKey()` + `factoryId` | `{factoryKey}: factoryId` | 选填；**转换规则必须与 `WebhookVo#getFactoryKey()` 一致**（见 §3.0.1） |
| `humanId` | 由 `code`+`type` 解析 | — | 选填；数字人/技能 ACL 时建议有 |
| `conversationId` | `conversationId` | — | 选填；审计用 |
| `systems` | `systems` | — | 选填；用于解析 `factoryKey` |
| `accountId` | `type!=3` 时 `code` | — | 选填 |

**禁止**像 `OpenClawBusinessContextBuilder.putAll(msgInput)` 那样把任意客户端字段写入 Session；只白名单上表字段（有值才存）。

### 3.2 对话相关入口与签发职责

| 优先级 | 路径 | 职责 |
|--------|------|------|
| **P0 签发** | Portal `human/{id}/info`、`human/code/{code}/info`、`human/account/{id}/info`（用户端对话态） | **主签发**：返回数字人详情 + `toolToken`（§3.4） |
| **P0 使用** | `POST /api/con/chat/v1/.../webhook`、`/api/ex/chat/v1/.../webhook` | 对话主链；可选校验/滑动续期已有 Token，不强制再签发 |
| **P1 补充** | `POST /api/tool-auth/v1/token` | 独立换票 / 刷新 / 切换上下文 |
| **P2** | ZNT `/api/con/v1/.../webhook` | 按通道约定；`boId` 需交叉校验 |
| **暂缓** | Bypass / Rasa | 非工具主链 |

**签发输入来源**（数字人 info / 独立换票）：

1. **用户身份**：`getLoginUserBoId(request)`（CAS 或 `exLoginUser`），**禁止**客户端指定。
2. **组织/厂级**：请求扩展参数有则写入 Session，无则跳过。
3. **数字人**：路径上的 `id`/`code`/`accountId` 解析后写入 Session（便于技能 ACL）。

### 3.3 独立换票（补充入口，非唯一路径）

```http
POST /api/tool-auth/v1/token
Authorization / Cookie: 用户已登录（CAS 或商城）
Content-Type: application/json

{
  "humanId": 123,                 // 可选；或 humanCode + type
  "humanCode": "xxx",             // 可选
  "type": 3,                      // 可选
  "enterpriseId": "...",          // 按产品选填
  "groupId": "...",               // 按产品选填
  "factoryId": "...",             // 按产品选填；与 systems 成对
  "systems": 1,                   // 1猪/2鸡/3羊/7兔/8鸭 → pigFarmId 等（WebhookVo 规则）
  "conversationId": "可选",
  "allowedToolCodes": ["可选，空则按数字人技能/试点全开"]
}
```

- **`userId` 唯一全局必填**：禁止客户端指定，一律 `getLoginUserBoId(request)`。
- 其余字段选填入库；若带 `humanId`/`humanCode`，可校验用户对该数字人可见。
- **不在换票阶段**强制 `groupId`/`factoryId`/`humanId` 齐全；工具调用时按 `requiredContext` 再校验。

### 3.4 用户端对话取数字人信息时签发（主路径）

**用户端（Portal）为对话拉取数字人详情时必须签发 toolToken。**

适用接口（扩展请求参数 + 响应包装 VO，勿写入数字人 Redis 缓存实体）：

| 接口 | 类方法 | 说明 |
|------|--------|------|
| `GET/POST .../human/{id}/info`（用户端对话态） | `DigitalHumanPortalController#getPortalDigitalHuman` | 带对话上下文参数时签发 |
| `GET/POST .../human/code/{code}/info` | `getPortalDigitalHumanByCode` | 同上 |
| `GET .../human/account/{id}/info` | `getDigitalHumanByAccountId` | 公众号进对话场景时同上 |

请求扩展（Query 或 Body，**均可选**，有则写入 Session）：

```text
enterpriseId, groupId, factoryId, systems, conversationId
（厂级：传 systems + factoryId，服务端按 WebhookVo#getFactoryKey 得到 pigFarmId 等，见 §3.0.1）
```

可选显式标记（避免管理端误签发）：

```text
forChat=true   // 或 scene=chat；用户端对话拉取时传 true
```

- `forChat=true`（或用户端约定默认对话态）→ **签发** toolToken。
- 管理端 `/api/manage/...` 或未带对话意图的纯浏览 → **不签发**。

返回扩展（包装 VO，如 `DigitalHumanChatContextVo`）：

```text
toolToken            String   // 仅本次响应，不进 Redis 数字人缓存
toolTokenExpireAt    Long
toolAuthContext      可选回显 Session 中已绑定字段（便于前端核对）
```

实现注意：`getPortalHumanCache` 返回缓存 `DigitalHuman`，**勿把 toolToken 写入缓存对象**；在 Controller 层组装包装 VO。

现有锚点：`DigitalHumanPortalController`、`DigitalHumanVo`（已有展示用 `groupId`/`farmId`，不能替代 Session 权威值）。

独立换票（§3.3）与 info 签发**并存**：刷新 Token、切换组织、或其它入口未走数字人 info 时使用。

### 3.5 登录用户如何取（签发时）

| 场景 | 方法 |
|------|------|
| 门户 CAS | `BaseController.getLoginUserBoId(request)` / `getCasLoginUser()` |
| 商城 `/api/ex/*` | `getLoginUser(request)` ← `MallAuthFilter` 注入 `exLoginUser` |
| Webhook 补签 | Session.userId 必须等于登录态 `boId`，忽略 body 伪造 |

**不要**复用 `jwt.external.*`（仅外部验签）；新建 `chatbot.tool-auth.*`。

### 3.6 zfn 对齐点

`TokenService.createToken`：`UUID → Redis LoginUser → JWT(claims=LOGIN_USER_KEY)`。  
本方案同等：`sid → Redis ToolAuthSession → JWT(sid,sub,aud,typ,exp)`。

---

## 4. Token 方案（落地规格）

### 4.1 JWT Claims

| Claim | 值 |
|-------|-----|
| `sid` | Redis 会话 UUID |
| `sub` | `userId`（boId） |
| `aud` | `tool-gateway` |
| `iss` | `chatbot-tool-auth` |
| `typ` | `tool` |
| `hid` | `humanId`（可选） |
| `iat`/`exp` | 签发/过期（默认 +120min） |

### 4.2 Redis `ToolAuthSession`

```text
sid, userId(必填),
enterpriseId?, groupId?,
systems?, factoryId?, factoryKey?,   // factoryKey 仅由 systems+factoryId 按 WebhookVo 规则推导，禁止客户端直写任意键名冒充
humanId?, humanCode?, accountId?, conversationId?,
allowedToolCodes?, scopes?,
issuedAt, expireAt,
actor = chat | api | schedule（二期）
```

> Session 允许「瘦上下文」：仅 `userId` 也可签发；后续调用要求厂级的工具时，若 Session 无厂级字段则 `40302`，前端应带齐上下文**重新换票**（或提供 `POST .../token/enrich` 补全，二期可选）。

Key：

```text
chatbot:tool-auth:session:{sid}
chatbot:tool-auth:idx:user:{userId}                    # 便于按用户踢会话
chatbot:tool-auth:idx:user:{userId}:human:{humanId}    # 仅当 Session 含 humanId 时建立
```

TTL：**120 分钟**；距过期不足 **20%**（约 24min）访问时滑动续期（对齐 zfn 20min 窗口思路）。

### 4.3 Apollo / 本地配置（仅可变项）

固定项写在类常量中：`issuer` / `audience` / TTL=120min / Redis 前缀 / `proxy_url` 路径前缀等。  
Apollo（或 `application.yml`）只配：

```yaml
chatbot:
  tool-auth:
    enabled: true
    secret: ${TOOL_AUTH_SECRET:}          # 必配；勿入库
  tool-proxy:
    enabled: true
    audit-enabled: true
```

### 4.4 前端管理 toolToken

| 约定 | 说明 |
|------|------|
| 存储 | 前端自行管理（localStorage / sessionStorage / Pinia 等） |
| 刷新 | 过期前调 `POST /api/tool-auth/v1/token` 或 `POST .../refresh`（可选） |
| 切换组织/厂/数字人 | **必须重新换票**，旧 Token 前端丢弃；服务端可按 idx 吊销旧 Session |
| 安全 | 勿写入技能描述/公开日志；XSS 场景与现有登录态同等防护 |
| 调用 | `X-Tool-Token: Bearer <toolToken>` 调 `/api/tool-proxy/v1/invoke/{toolCode}`（code 在 path） |

---

## 5. 工具调用代理网关

### 5.1 统一入口（透传 Agent 已组装的 HTTP）

> Agent 按 skill meta（`url`/`method`/`in_parameters.location`）**组装真实 HTTP 请求**，仅把 URL 改到 Proxy。  
> **不是**自定义 JSON 信封（无扁平 `args`，也无 `{header,query,body}` 包装体）。

下发 meta 时保留原下游 `url`，另给绝对 `proxy_url`：

```text
proxy_url = {local.domain}/api/tool-proxy/v1/invoke/{toolCode}
```

（有 code 即写；不看 `chatbot.tool.enabled`。详见 `2026-07-17-tool-proxy-meta-proxy-url-confirmation-design.md`。）

入口**不限制** HTTP method（Agent 按 meta.method 带来什么就收什么并透传下游）。  
path 占位写在下游 `skill_detail.url` 模板里，由 Proxy 用 path 桶（含 fromToken 注入）替换，**不需要** `invoke/{code}/**` 吃 URL 后缀。

Agent 调用示例（与直连开放平台相同，只换 host/path 前缀）：

```http
POST /api/tool-proxy/v1/invoke/goods_search
X-Tool-Token: Bearer <toolToken>
Content-Type: application/json

{"nameLike":"温控器"}
```

```http
GET /api/tool-proxy/v1/invoke/search.conjunction?keyword=饲料&pageIndex=1
X-Tool-Token: Bearer <toolToken>
```

Proxy 从 **真实 HTTP** 采集 query / header / body / form，path 后缀按下游 `url` 占位符填充；验票后注入 `fromToken`，再按 `skill_detail` 代发下游。

| Agent 行为（读 skillMetaList） | Proxy |
|-------------------------------|-------|
| method = meta.method | 接收 GET/POST/PUT |
| 按 location 填 header/query/path/body/form | 从 HttpServletRequest 还原各桶 |
| X-Tool-Token = toolToken | 验签后**不**转给下游；标准 Authorization 可透传下游 |
| body = 业务 JSON/form | 注入身份字段后转发 |

#### 5.1.1 与 skillMetaList

有 `skill_detail.code` 且已配 `local.domain` 时：meta **保留**原下游 `url`，另下发绝对 **`proxy_url`**；`method` 不变。  
库表 `skill_detail.url` 仍供 Proxy 代发。Agent 自选调 `url` 或 `proxy_url`。  
无 code 或未配 `local.domain`：不下发 `proxy_url`。`chatbot.tool.enabled` 控制签发与 invoke，不影响 meta 形状。

### 5.2 流水线

```text
Agent 真实 HTTP → path 解析 toolCode → 验 toolToken
  → 从 request 采集 query/header/path/body/form
  → 剥离伪造身份 → 业务参数白名单（header 透传不拦）
  → fromToken 注入到对应 location → 补默认值
  → HTTP_FORWARD / INTERNAL_BEAN → SysResult
```

**身份剥离名单**（客户端传入一律丢弃，防伪造；是否注入取决于 Session 是否有值）：

```text
userId, boId, sender, orgId, enterpriseId, groupId,
factoryId, factoryKey, systems,
pigFarmId, chickenFarmId, sheepFarmId, rabbitFarmId, duckFarmId,
humanId, accountId, datasetToken, authorization, token
```

> 厂级下游键名由 Session.`factoryKey` 决定；剥离名单覆盖全部已知 `*FarmId`，防止客户端伪造 `pigFarmId` 等。

### 5.3 Phase 1 试点 Registry

#### 5.3.1 Search（内部 action Service）

| toolCode | 现有路径 | 适配方式 | args 白名单 | requiredContext |
|----------|----------|----------|-------------|-----------------|
| `search.conjunction` | `POST /api/search/v1/conjunction/search` | **直调** `SearchService.conjunctionSearch` | `keyword`, `rule`, `pageIndex`, `pageSize` | `userId`, `enterpriseId` |
| `search.itemRule` | `POST /api/search/v1/item/rule/search` | 直调 `itemRuleSearch` | 业务键白名单 | `userId`, `enterpriseId` |
| `search.itemRuleSimple` | `POST .../simpleStructure` | 直调 `itemRuleSearchV2` | 同上 | `userId`, `enterpriseId` |

`requiresFactory=false`；**不要求** `groupId`/`factoryId`/`humanId`。  
`directCallable=true`；`skillBindable=true`。

**Session → Search 注入**：

```text
userId / boId     ← Session.userId          # 必有
enterpriseId      ← Session.enterpriseId    # Search required；缺则 40302
orgId             ← parse(Session.enterpriseId)
```

#### 5.3.2 skill_detail 入库工具：`goodsSearch`（id=5191）

> 来源：`skill_detail` 表记录 `id=5191`，`name=goodsSearch`，商城商品搜索&推荐。  
> 代表「技能库工具经 Proxy 调用」主路径，与 Search 内部 Service 试点互补。

| 项 | 值 |
|----|-----|
| toolCode | `goods_search`（= `skill_detail.code`；旧别名 `skill.goodsSearch` 可兼容登记） |
| skillId | `5191` |
| skillType | `data_query_skill` |
| 下游 URL | `https://open.t.nxin.com/api/nxin.cxt.goods.yx.search.list/1.0`（以 `url`/`urlTest` 及环境配置为准） |
| method / contentType | POST / JSON body（`method=1`, `contentType=1`） |
| 适配方式 | `HTTP_FORWARD`：读 `SkillDetail` 元数据组请求；**或** `SKILL_HTTP` 复用现有技能调用执行器 |
| args 白名单（业务） | `nameLike`（商品关键字，required） |
| requiredContext | **`userId` only** |
| 身份注入 | Session.`userId` → body.`boId`（剥离客户端传入的 `boId`） |
| requiresFactory | false |
| skillBindable / directCallable | true / true |

**inParameters 与 Proxy 映射**：

| skill_detail 参数 | 来源 | 说明 |
|-------------------|------|------|
| `boId` | Session.`userId`（强制注入） | 登录用户 ID；**禁止** LLM/客户端指定 |
| `nameLike` | `args.nameLike` | 唯一业务入参 |

**调用示例**：

```http
POST /api/tool-proxy/v1/invoke/goods_search
X-Tool-Token: Bearer <toolToken>
Content-Type: application/json

{"nameLike":"温控器"}
```

Proxy 实际下游 body：

```json
{ "boId": "<Session.userId>", "nameLike": "温控器" }
```

**实现注意**：

1. Registry 可从 `skill_detail` 按 id/name 加载，避免硬编码 URL；试点可先静态登记 5191。
2. 出参按技能 `outParameters`/`analyzeOutputExample` 原样或规范化后返回 `SysResult`。
3. 与 Search 试点共用同一鉴权/剥离/审计流水线；差异仅在适配器（Bean vs Skill HTTP）。
4. 技能描述中的 URL 后续可改为指向 Proxy + `toolCode`；Phase1 允许下游仍打 open API，由 Proxy 代发。
### 5.4 双模式

| mode | 行为 |
|------|------|
| `skill` | Agent/技能调用；ACL ⊆ 数字人已绑定技能（Phase1 可对 Search 放宽） |
| `direct` | 前端/调试独立调用；需 Token 有效且 toolCode 已注册 |

技能 HTTP 指向 Proxy；`toolToken` **运行时由前端/Agent 注入 Header**，不写死在技能元数据。

### 5.5 action 直连

**暂不下线**。Phase1：Proxy → Service；直连 `SearchController` 仍可用（兼容旧技能）。  
后续优化（非强制时间表）：直连接口增加可选 Token 校验告警日志。

---

## 6. 安全基线

1. TTL 120min + Redis 可吊销。  
2. `aud=tool-gateway`，`typ=tool`；与用户登录态分离。  
3. 身份字段：客户端传入一律剥离；Session **已有**值强制覆盖注入；**不要求** Session 含齐 group/factory/human。  
4. 审计：`sid,userId,humanId?,toolCode,requestId,latency,success,argDigest`。  
5. 限流：`userId+toolCode` / `sid`。  
6. 前端持有 Token：切换会影响当前工具所需上下文的字段时再换票；登出可调吊销接口。

---

## 7. 现有代码优化点（实施时应同步）

| # | 位置 | 问题 | 建议 |
|---|------|------|------|
| 1 | `SearchServiceImpl.conjunctionSearch` ~L47–49 | 校验失败 `SysResult.fail` **未 return** | **Phase1 必须修复** |
| 2 | `SearchController` | 无登录/Token 校验 | Proxy 强制鉴权；直连暂保留，后续可加告警 |
| 3 | `SearchParams` / `ActionsParams` | 身份靠 body/`sender`；无统一注入 | Proxy 按工具 `requiredContext` 注入（Search：`userId`+`enterpriseId`）；**不**把缺 `groupId`/`factoryId`/`humanId` 当作全局缺陷 |
| 4 | `OpenClawBusinessContextBuilder` | `putAll(msgInput)` 污染 env | 改为白名单合并；与 Session 同源 |
| 5 | `Zxh2Channel` | 信任客户端 `datasetToken` | 对话链路逐步改为服务端换票（复用 `ScheduleDatasetTokenService`） |
| 6 | `Zxh2Channel` vs `OpenClawBusinessContextBuilder` | 两套组装略不一致 | 收敛到共用构建器（字段均可选） |
| 7 | `ConversationChatChannelController` | 只覆盖 `boId` | 签发时强制登录 userId；组织字段有则写入、无则不拦 |
| 8 | `ChatMessageConversation` | 只存 `enterpriseId` | 按产品需要评估是否补存；非本方案阻塞项 |
| 9 | `DigitalHuman` 缓存 | 勿把 `toolToken` 写入缓存实体 | Controller 包装 VO 返回 |
| 10 | `FEEDBACK_ID_AUTHORIZATION` | 10min、绑 feedbackId | 仅作参考，不复用为 tool Session |
| 11 | `GatewaySkillController` / `GatewayService` | **对接外部网关系统**的技能封装（天气、查用户、OA 任务等），不是本方案的「工具代理网关」雏形 | Phase2 可作为普通下游工具注册进 `ToolRegistry`（与 Search 同等待遇），勿误称为碎片鉴权网关 |
| 12 | `ActionsParams.getOrgId` | sender 缺段抛错 | Search 适配走显式 `enterpriseId` |
| 13 | `jwt.external` | 仅验签 | 与 tool-auth 密钥/配置隔离 |

---

## 8. 分阶段落地

### Phase 1（本迭代）

- [ ] `ToolAuthTokenService` + Redis Session + `chatbot.tool-auth.*`
- [ ] **用户端对话取数字人 info 签发** toolToken（Portal human/info 扩展参数 + 包装 VO）
- [ ] `POST /api/tool-auth/v1/token`（独立换票 / 刷新）
- [ ] 对话 webhook 可选校验/滑动续期已有 Token
- [ ] `POST /api/tool-proxy/v1/invoke/{toolCode}` + Search 三 toolCode + **`goods_search`（skill_detail.code）**
- [ ] goodsSearch：篡改 args.`boId` 无效，实际用 Session.userId
- [ ] 修复 `conjunctionSearch` 未 return bug
- [ ] 越权单测：篡改 args.userId/enterpriseId 无效
- [ ] 前端：从数字人 info 响应取 toolToken 并存管，Proxy 调用带 Bearer

### Phase 2

- [ ] Registry 扩到主要 action；技能 URL 改 Proxy
- [ ] OpenClaw / ClawAgent Client Tools 走 Proxy
- [ ] `OpenClawBusinessContextBuilder` / `Zxh2Channel` 白名单与换票收敛
- [ ] 审计与限流

### Phase 3（可选）

- [ ] 直连 action 可选强制 Token / 内网限制（仍无强制下线日）
- [ ] RS256+JWKS、真 OBO 对接外部 MCP

---

## 9. 接口契约摘要

### 9.1 换票

见 §3.3；响应：

```json
{
  "code": 0,
  "data": {
    "toolToken": "eyJ...",
    "expireAt": 1721120000000,
    "expiresIn": 7200,
    "context": {
      "userId": "...",
      "enterpriseId": "...",
      "groupId": "...",
      "factoryKey": "pigFarmId",
      "factoryId": "...",
      "humanId": 123
    }
  }
}
```

### 9.2 代理调用错误码

| code | 含义 |
|------|------|
| 40101 | Token 无效/过期 |
| 40301 | 无权限该 toolCode |
| 40302 | 当前工具 `requiredContext` 在 Session 中缺失（如 Search 缺 `enterpriseId`）；**不是**全局身份不完整 |
| 40001 | 参数校验失败 |
| 40401 | toolCode 未注册 |
| 50201 | 下游失败 |

### 9.3 试点调用示例

**Search：**

```http
GET /api/tool-proxy/v1/invoke/search.conjunction?keyword=饲料&pageIndex=1&pageSize=10
X-Tool-Token: Bearer <toolToken>
```

**goodsSearch（skill_detail#5191）：**

```http
POST /api/tool-proxy/v1/invoke/goods_search
X-Tool-Token: Bearer <toolToken>
Content-Type: application/json

{"nameLike":"温控器"}
```

服务端注入 `boId=Session.userId` 后转发 open API。
---

## 10. 与 OAuth/MCP 演进

| 概念 | 本期映射 |
|------|----------|
| Access Token | `toolToken` |
| Audience | `aud=tool-gateway` |
| Scope | `allowedToolCodes` |
| OBO | 网关内换 `datasetToken` |
| MCP Gateway | `ToolProxyController` |

---

## 11. 验收标准（Phase 1）

1. 用户端对话拉取数字人 info 响应含有效 `toolToken`（TTL≈120min），前端存管后调 Proxy 成功。  
2. Search：`args` 伪造 `userId`/`enterpriseId` 不生效。  
3. **goodsSearch**：`args` 伪造 `boId` 不生效，下游实际 `boId` 为 Session.userId；仅传 `nameLike` 可成功。  
4. Redis 删 Session 后立即 401。  
5. 切换会影响 requiredContext 的字段后需换票。  
6. `conjunctionSearch` 空参不再误打下游。  
7. 直连 `/api/search/v1/**` 及技能原 URL 仍可用（兼容，暂不下线）。
---

## 12. 关键代码锚点

| 用途 | 路径 |
|------|------|
| zfn 签发参考 | `zfn-service/.../TokenService.java` |
| 业务上下文字段 | `WebhookVo`（含 `getFactoryKey`）、`OpenClawBusinessContextBuilder`、`ScheduleWebhookAssembler` |
| 对话入口 | `ConversationChatChannelController` |
| 数字人 Portal | `DigitalHumanPortalController`, `DigitalHumanVo` |
| 通道选人 | `LLMChannelFactory` |
| Zxh2 身份 | `Zxh2Channel` `env.authorization` |
| dataset 换票 | `ScheduleDatasetTokenServiceImpl`, `PdpiStsClient` |
| 登录 | `BaseController`, `MallAuthFilter` |
| Search 试点 | `SearchController`, `SearchParams`, `SearchServiceImpl` |
| skill_detail 试点 | `skill_detail.id=5191` `goodsSearch`；`SkillDetail` / 技能 HTTP 执行器 |
| 外部网关系统对接（非本方案鉴权代理） | `GatewaySkillController`, `GatewayService`（天气/查用户/OA 任务等） |
| 配置风格 | `chatbot.schedule.dataset-token.*`, `JwtExternalProperties` |

---

## 13. 推荐时序（对话 + 前端管 Token）

```mermaid
sequenceDiagram
    participant FE as 用户端前端
    participant DH as Portal 数字人 info
    participant Auth as ToolAuthTokenService
    participant Chat as Chat Webhook
    participant Agent as LLM/技能
    participant Proxy as ToolProxy
    participant Search as SearchService

    FE->>DH: 对话场景取数字人信息<br/>+ enterpriseId/groupId/factory? + forChat
    DH->>Auth: 签发 ToolAuthSession
    Auth-->>DH: toolToken
    DH-->>FE: 数字人详情 + toolToken
    Note over FE: 前端存管 toolToken
    FE->>Chat: webhook 对话
    Chat-->>FE: SSE 回复
    Agent->>Proxy: invoke search.* / skill.goodsSearch + Bearer
    Proxy->>Proxy: 校验 Session + 注入身份
    alt Search
        Proxy->>Search: conjunctionSearch
        Search-->>Proxy: SysResult
    else goodsSearch#5191
        Proxy->>Proxy: HTTP → open API<br/>body.boId=Session.userId
    end
    Proxy-->>Agent: 结果
```

---

## 14. 代理对象：`skill_detail` 及相关表分析（是否升级）

### 14.1 定位澄清

**Tool Proxy 的主代理对象 = `skill_detail` 表注册的 HTTP/脚本工具**（运营在管理端维护的工具详情），不是 `GatewaySkillController`（那是对接外部「网关系统」的另一类 action）。

```text
Agent / 技能 / 前端
  → POST /api/tool-proxy/v1/invoke/{toolCode}  (code 在 path + Bearer)
  → path 解析 toolCode → ToolRegistry / skill_detail.code
       ├─ HTTP 工具 → 读 skill_detail → 按 location 拆参 → HTTP_FORWARD
       └─ search.* → INTERNAL_BEAN（特例，非 skill 表）
  → 身份注入 + 白名单 → 下游
```

现状缺口：agenticorcha-console-service **运行时几乎不自己打 skill URL**；主链路是把 `skill_detail` meta 下发给 **ZXH2/AIBrain**，由对端按 `env` 调 HTTP。Proxy 要补的是：**本服务内可鉴权、可注入、可审计的执行器**。

### 14.2 表关系（与代理相关）

```mermaid
erDiagram
    skill_detail ||--o{ digital_skills : "detail_id"
    skill_detail ||--o{ function_skill : "skill_id"
    skill_detail ||--o| skill_property : "skill_id"
    skill_detail ||--o{ tool_external_binding : "tool_id"
    function_detail ||--o{ function_skill : "function_id"
    digital_human ||--o{ digital_skills : "human_id"
    digital_human ||--o{ digital_function : "human_id"
    function_detail ||--o{ digital_function : "function_code"
```

| 表 | 与 Proxy 关系 |
|----|----------------|
| **`skill_detail`** | **代理元数据主表**：url/method/content_type/in_parameters* |
| `skill_property` | 展示/dify/`ex` 扩展；Phase2 可存 proxy 配置 JSON |
| `digital_skills` | `mode=skill` ACL：数字人是否直绑该 tool |
| `function_skill` + `digital_function` | `mode=skill` ACL：经功能包间接绑定 |
| `tool_external_binding` | UniSphere 权限树，**不等于** Proxy requiredContext |
| `function_detail` | 技能包，不直接被 Proxy 调用；调用的是其下挂的 skill |

### 14.3 `skill_detail` 现有字段是否够用

| Proxy 需要 | 现有字段 | 结论 |
|------------|----------|------|
| 下游 URL | `url` / `url_test` | ✅ 够；Proxy 内按环境选 |
| HTTP 方法 / Content-Type | `method` / `content_type` | ✅ |
| 入参 schema | `in_parameters` / `in_parameters_analysis` | ✅ |
| toolCode | **`code`（v1.1.7 新增，全局唯一）** | ✅ 与 Proxy `toolCode` 同一值 |
| 启用状态 | `status` | ✅ |
| type=1/2 HTTP | `type` | ✅ 首期只代理 HTTP |
| type=3/4 脚本 | + `script_info` | ⏳ 二期 |
| requiredContext | 由 `in_parameters.fromToken` 推导 | ✅ Phase1 |
| 身份注入规则 | `in_parameters.fromToken` + `tokenField` | ✅ Phase1 |
| proxyable 开关 | **无** | ⚠️ 有 `code` 且走 Proxy 的工具即可调；Search 仍 Registry |

**goodsSearch#5191**：`code=goods_search`，`type=2`，url 齐全；`boId` 配 `fromToken`+`tokenField=userId`。

补充设计：`2026-07-16-tool-auth-in-parameters-from-token-and-skill-code-design.md`  
增量 SQL：`docs/sql/sqlupdate/2026/2026-07-16-skill-detail-code.sql`

### 14.4 结论：要不要升级表？

| 阶段 | 是否改表 | 做法 |
|------|----------|------|
| **Phase 1** | **加 `code` 列** | 全局唯一；HTTP 工具按 code 查表；注入规则读 `in_parameters` |
| **Phase 1（Search）** | 不改表 | Registry 静态 `search.*` |
| **Phase 2（可选）** | `skill_property.ex` | 额外 proxy 开关/限流等 |

#### Phase2 方案 A：`skill_property.ex`（推荐）

```json
{
  "toolProxy": {
    "enabled": true,
    "toolCode": "skill.goodsSearch",
    "adapter": "HTTP_FORWARD",
    "requiredContext": ["userId"],
    "identityInject": [
      { "from": "session.userId", "to": "body.boId", "stripClient": true }
    ],
    "argsWhitelist": ["nameLike"],
    "skillBindable": true,
    "directCallable": true
  }
}
```

#### Phase2 方案 B：主表增量列（仅必要时）

脚本建议：`docs/sql/sqlupdate/2026/2026-07-16-skill-detail-proxy-config.sql`

| 列 | 类型 | 说明 |
|----|------|------|
| `proxy_enabled` | TINYINT DEFAULT 0 | 是否允许走 Tool Proxy |
| `proxy_config` | JSON/TEXT | 同方案 A 的 toolProxy |

JWT `aud`/TTL **不进** skill 表（属 `chatbot.tool-auth`）。

### 14.5 身份注入（优先读 in_parameters.fromToken）

| 配置 | 注入 | 剥离客户端 |
|------|------|------------|
| `fromToken` + `tokenField=userId`，`name=boId` | Session.`userId` → `boId` | 是 |
| `fromToken` + `tokenField=enterpriseId` | Session → 本行 `name` | 是 |
| `fromToken` + `tokenField=factoryId` | Session.`factoryId`，键名=`factoryKey` | 是（各类 `*FarmId`） |
| `fromToken=false` | 仅业务白名单 | — |

无 `fromToken` 的旧数据可暂用名称启发式（`boId`/`userId` 等），新配置以显式字段为准。

### 14.6 对现有下发链路的影响

| 链路 | Phase1 | 后续 |
|------|--------|------|
| ZXH2 下发 skills meta（对端自调 URL） | **保留兼容** | 逐步改为只调 Proxy |
| OpenClaw client tools | 可仍带原 URL | 改为 Proxy 地址 |
| 管理端 CRUD | 不变 | Phase2 配 `ex`/开关 |

### 14.7 实施顺序

1. `skill_detail.code` 列 + `SkillHttpForwardAdapter`：按 **code** 加载并 HTTP 代发（试点 `goods_search`）。
2. 注入规则读 `in_parameters.fromToken`（Search 仍可 Registry）。
3. `mode=skill` ACL：`digital_skills` ∪（`digital_function`→`function_skill`）。
4. 运营配置化需求出现后再落 `skill_property.ex` 或 DDL。
