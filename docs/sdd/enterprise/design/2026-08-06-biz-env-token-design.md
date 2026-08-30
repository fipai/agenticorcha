# 业务环境参数 Token（BizEnv Token）设计

| 项 | 内容 |
| ---- | ---- |
| **日期** | 2026-08-06 |
| **状态** | 已落地（S4 企业端） |
| **定位** | 将 Home 左上角「集团 / 企业 / 厂级」组织上下文 **提一层** 定义为业务环境参数；签发方式对齐 tool-auth，供 **企业级爱思菜单** `/api/ent/v1/**` 统一携带 |
| **关联** | [tool-auth 设计](../../action/design/2026-07-16-tool-auth-token-and-proxy-gateway-design.md)；[私有化归档 §11.3](../../../私有化方案/2026-08-04-大客户私有化方案-归档v17.9.md)；[精炼主文档 §7](../../../私有化方案/大客户私有化方案2026-07-29.md) |

---

## 1. 为何单独定义

| 问题 | 结论 |
| ---- | ---- |
| 离散传 `X-Enterprise-Id` / `X-Group-Id` / `X-Factory-Id` / `X-Systems` | 易漏传、难统一刷新、与 tool-auth 组织字段重复 |
| tool-auth Token | 面向 **工具网关**（含 humanId、allowedToolCodes 等）；不宜直接当作企业菜单上下文 |
| **BizEnv Token** | **提一层**：只承载业务环境（组织/厂级 + 服务端 userId）；企业菜单 **只传这一枚 Token** |

> **标注**：BizEnv ≠ toolToken。二者签发模式同类（JWT + Redis Session），**typ / issuer / audience / Redis 前缀 / 用途均独立**。密钥可复用 Apollo `chatbot.tool.auth.secret`。

---

## 2. 字段定义（Home → 签发入参）

| 逻辑字段 | Home 取值路径 | 是否必有 | 说明 |
| -------- | ------------- | -------- | ---- |
| `groupId` | `enterprise.default.EnterpriseGroupID` | **必有** | 企业集团 ID |
| `enterpriseId` | `enterprise.default.ID` 或 `enterprise.default.enterpriseId` | **必有** | 企业 ID |
| `factoryId` | `enterprise.factory.ID`（或 `id`） | **有则传** | 厂级；无厂则不下发 |
| `systems` | `enterprise.factory.Systems` | **有则传** | 与厂级成对：1猪/2鸡/3羊/7兔/8鸭 |
| `userId` | — | **服务端补齐** | `getLoginUserBoId`；**禁止**客户端指定 |
| `factoryKey` | — | 服务端派生 | `WebhookVo.resolveFactoryKey(systems, factoryId)`，如 `pigFarmId` |

ID 一律 **字符串** 传输，避免前端大整数精度丢失。

---

## 3. 签发与携带

### 3.1 签发

```http
POST /api/ent/v1/biz-env/token
Content-Type: application/json
Cookie: CAS 登录态

{
  "groupId": "...",
  "enterpriseId": "...",
  "factoryId": "...",   // 可选
  "systems": 1          // 可选，与 factoryId 成对
}
```

响应（节选）：

```json
{
  "code": 0,
  "data": {
    "bizEnvToken": "<jwt>",
    "expireAt": 0,
    "expiresIn": 7200,
    "context": {
      "sid": "...",
      "userId": "...",
      "enterpriseId": "...",
      "groupId": "...",
      "factoryId": "...",
      "systems": 1,
      "factoryKey": "pigFarmId"
    }
  }
}
```

| JWT 约定 | 值 |
| -------- | -- |
| `typ` | `bizenv` |
| `iss` | `chatbot-biz-env` |
| `aud` | `enterprise-gateway` |
| Redis Session | `chatbot:biz-env:session:{sid}` |
| 请求头 | **`X-Biz-Env-Token: Bearer <bizEnvToken>`** |

实现：`com.nxin.chatbot.enterprise.bizenv.BizEnvTokenService`、`EnterpriseBizEnvController`。

### 3.2 企业菜单调用（约定）

```text
登录 / getInfo
  → getHomeStore() 取集团/企业/厂级
  → POST /api/ent/v1/biz-env/token
  → userStore.bizEnvToken 缓存

后续 /api/ent/v1/**（除签发接口自身）
  → 仅自动注入 X-Biz-Env-Token
  → 【禁止】再单独传 X-Enterprise-Id / X-Group-Id / X-Factory-Id / X-Systems
```

前端：

| 位置 | 职责 |
| ---- | ---- |
| `store/modules/user.js` → `refreshBizEnvToken` | Home 取参 + 签发 + 写入 `bizEnvToken` |
| `utils/request.js` 拦截器 | `/api/ent/**` 自动带 `X-Biz-Env-Token`；`/biz-env/token` 跳过 |
| `api/aisi/human.ts` 等 | **不再**组装离散组织头 |

后端：

| 位置 | 职责 |
| ---- | ---- |
| `EnterpriseContextResolver` | **优先**验 `X-Biz-Env-Token` → `EnterpriseOrgContext`；无效则失败 |
| `/api/ent/v1/human/**` 等 | 只依赖 Resolver；list 强制 `enterpriseId` |

企业切换（Home 左上角变更）时须 **重新签发**（调用 `refreshBizEnvToken(force)`）。

---

## 4. 与 tool-auth 对照（标注）

| 项 | tool-auth（工具网关） | **BizEnv（业务环境）** |
| -- | --------------------- | ---------------------- |
| 用途 | Agent/工具调用上下文 | **企业爱思菜单**组织上下文 |
| 路径 | `POST /api/tool-auth/v1/token` | **`POST /api/ent/v1/biz-env/token`** |
| 请求头 | `X-Tool-Token` | **`X-Biz-Env-Token`** |
| typ | `tool` | **`bizenv`** |
| Session 字段 | 含 humanId、conversationId、allowedToolCodes… | **仅** userId + 组织/厂级 |
| 必填组织 | 签发阶段可不齐；工具调用按 requiredContext 再验 | **签发即要求 groupId+enterpriseId** |

---

## 5. 安全与运维

1. `userId` 仅服务端写入；Token 校验 subject 与 Session.userId 一致。
2. 企业端业务接口以 Token 内 `enterpriseId` 过滤，禁止客户端改写归属。
3. CAS：`/api/ent/**`（含 biz-env）与 `/api/manage/**` 同鉴权范围。
4. Apollo：`chatbot.tool.auth.secret` 须配置（与 tool-auth 共用派生密钥）；TTL 同 tool-auth 默认分钟数。

---

## 6. 验收清单

- [ ] Home iframe 内登录后自动签发，`userStore.bizEnvToken` 非空  
- [ ] `/api/ent/v1/human/list` **仅**带 `X-Biz-Env-Token` 可通；无 Token 返回缺业务环境  
- [ ] 无厂级时 Token context 无 factoryId/systems；有厂级时二者齐全且 factoryKey 正确  
- [ ] 切换 Home 企业后重新签发，列表按新企业过滤  
