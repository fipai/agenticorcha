# AgenticOrcha 代码审查报告（Agent-agenticorchaReviewer）

> 审查时间：2026-07-06  
> 审查范围：`~/fip/agenticorcha/`  
> 参考约束：`~/fip/ARCHITECTURE.md`、`~/fip/INTERFACES.md`

## 1. 结论摘要

- 本次审查发现 **4 个 Critical**、**5 个 Important** 问题。
- 主要风险集中在：认证链路、租户隔离、默认密钥/后门口令、接口约定不一致。
- 当前代码在“接口约定一致性”和“生产安全基线”上未达到可放心上线的状态。

---

## 2. Findings（按严重级别）

### Critical

1. 平台登录接口被 JWT 中间件拦截，形成“无法登录”路径  
   - 证据：[`gateway/gateway/auth_middleware.py:23`](/Users/wangsheng/fip/agenticorcha/gateway/gateway/auth_middleware.py:23)、[`gateway/gateway/auth_middleware.py:42`](/Users/wangsheng/fip/agenticorcha/gateway/gateway/auth_middleware.py:42)、[`gateway/gateway/api/views.py:1029`](/Users/wangsheng/fip/agenticorcha/gateway/gateway/api/views.py:1029)  
   - 说明：`/api/v1/platform/auth/login/` 属于 `/api/v1/` 前缀，会先被认证拦截，未携带 token 时直接 `401`。  
   - 运行证据：`gateway` 测试中 `test_whitelist_auth_path_remains_accessible_without_auth` 失败。

2. 租户隔离可被 header 伪造（默认配置下）  
   - 证据：[`gateway/gateway/settings.py:31`](/Users/wangsheng/fip/agenticorcha/gateway/gateway/settings.py:31)、[`gateway/gateway/auth.py:12`](/Users/wangsheng/fip/agenticorcha/gateway/gateway/auth.py:12)、[`gateway/gateway/api/views.py:159`](/Users/wangsheng/fip/agenticorcha/gateway/gateway/api/views.py:159)  
   - 说明：`infra_auth_enabled` 默认关闭，代理逻辑优先信任来路 `X-Tenant-Id`，缺少“JWT tenant_id 与 header 一致性校验”。

3. 存在默认密钥/后门 token/默认管理员密码  
   - 证据：[`infrastructure/app/jwt_auth.py:43`](/Users/wangsheng/fip/agenticorcha/infrastructure/app/jwt_auth.py:43)、[`infrastructure/app/main.py:511`](/Users/wangsheng/fip/agenticorcha/infrastructure/app/main.py:511)、[`infrastructure/app/main.py:397`](/Users/wangsheng/fip/agenticorcha/infrastructure/app/main.py:397)  
   - 说明：JWT secret 有固定默认值，存在 `dev-user-token` 旁路，且初始化写入固定管理员口令 `admin123456`。

4. “internal”接口未做服务级鉴权  
   - 证据：[`infrastructure/app/main.py:759`](/Users/wangsheng/fip/agenticorcha/infrastructure/app/main.py:759)、[`infrastructure/app/main.py:931`](/Users/wangsheng/fip/agenticorcha/infrastructure/app/main.py:931)、[`infrastructure/app/main.py:951`](/Users/wangsheng/fip/agenticorcha/infrastructure/app/main.py:951)  
   - 说明：`/internal/auth/verify`、`/internal/audit/log`、`/internal/audit/logs` 无内部令牌/来源校验；一旦网络暴露，风险较高。

### Important

1. 登出接口对 JWT 基本无失效能力  
   - 证据：[`infrastructure/app/main.py:867`](/Users/wangsheng/fip/agenticorcha/infrastructure/app/main.py:867)、[`infrastructure/app/main.py:897`](/Users/wangsheng/fip/agenticorcha/infrastructure/app/main.py:897)、[`infrastructure/app/main.py:494`](/Users/wangsheng/fip/agenticorcha/infrastructure/app/main.py:494)  
   - 说明：登录签发 JWT，但登出仅撤销数据库 token；JWT 无黑名单/jti 失效策略。

2. 公共认证接口路径与 `INTERFACES.md` 约定不一致  
   - 约定：[`INTERFACES.md:12`](/Users/wangsheng/fip/INTERFACES.md:12)、[`INTERFACES.md:74`](/Users/wangsheng/fip/INTERFACES.md:74)、[`INTERFACES.md:86`](/Users/wangsheng/fip/INTERFACES.md:86)  
   - 实现：[`gateway/gateway/api/auth_views.py:11`](/Users/wangsheng/fip/agenticorcha/gateway/gateway/api/auth_views.py:11)、[`infrastructure/app/main.py:843`](/Users/wangsheng/fip/agenticorcha/infrastructure/app/main.py:843)  
   - 说明：现有主要是 `/auth/*` 与 `/api/infra/auth/*`，缺失统一 `/api/auth/*` 契约形态（如 `/api/auth/me/`、`/api/auth/token/refresh/`）。

3. 产品代理地址硬编码，且 DecisionOps 端口与架构文档冲突  
   - 证据：[`gateway/gateway/api/product_proxy.py:17`](/Users/wangsheng/fip/agenticorcha/gateway/gateway/api/product_proxy.py:17)、[`gateway/gateway/api/product_proxy.py:18`](/Users/wangsheng/fip/agenticorcha/gateway/gateway/api/product_proxy.py:18)、[`ARCHITECTURE.md:14`](/Users/wangsheng/fip/ARCHITECTURE.md:14)  
   - 说明：`DATACOGNIS_URL` 与 `DECISIONOPS_URL` 都是 `:8081`；与架构中 DecisionOps `8080` 不一致。

4. AppBuilder tenant 作用域默认回落到 `"1"`  
   - 证据：[`appbuilder/app/main.py:153`](/Users/wangsheng/fip/agenticorcha/appbuilder/app/main.py:153)  
   - 说明：缺少显式租户上下文时静默回退默认租户，容易掩盖调用方错误并引入越权/串租户风险。

5. 网关测试基线当前不通过  
   - 证据命令：`cd /Users/wangsheng/fip/agenticorcha/gateway && ./.venv/bin/pytest -q tests/test_auth_integration.py tests/test_platform_bff.py`  
   - 结果：`29 failed, 1 passed`，失败集中在认证中间件导致的大量 `401`。

---

## 3. 与接口约定对照（重点）

1. `Authorization + X-Tenant-Id` 约束（`INTERFACES.md` 第三节）  
- 现状：网关部分路径会校验 `X-Tenant-Id`，但默认配置下没有强制“token tenant 与 header tenant 一致”。  
- 结论：**部分符合，存在高风险缺口**。

2. 统一认证路由（`/api/auth/*`）  
- 现状：主要为 `/auth/*` 与 `/api/infra/auth/*`。  
- 结论：**不符合公共接口约定**。

3. JWT Payload 约定（`user_id/tenant_id/product_scopes/roles/exp/iat`）  
- 现状：签发结构基本覆盖，但密钥管理与登出失效机制不达标。  
- 结论：**字段层面基本符合，安全控制不符合生产要求**。

---

## 4. 建议修复顺序（先后）

1. 放开必要匿名路径 + 修复认证中间件白名单策略（先让登录链路可用）。  
2. 强制启用并绑定 infra auth，校验 token tenant 与 `X-Tenant-Id` 一致。  
3. 清理默认密钥/后门 token/默认口令；internal 接口增加服务鉴权。  
4. 对齐 `INTERFACES.md` 的 `/api/auth/*` 路由契约（可先做兼容层再收敛）。  
5. 修复代理地址配置（改为 settings/env），补回归测试并恢复网关测试基线。

---

## 5. 下一阶段（待你确认）

按你的要求，**你确认后**我会开始：
- 补测试用例（先覆盖上述 Critical/Important 问题的回归路径）。
- 执行测试并输出测试报告文档（通过/失败、覆盖点、剩余风险）。
