# AgenticOrcha 修复后测试报告

> 执行时间：2026-07-06  
> 对应问题来源：`docs/review-2026-07-06-agenticorcha.md`

## 1. 修复范围

1. 网关认证中间件白名单与开关策略调整（避免登录路径被拦截）。
2. 补齐 `/api/auth/*` 兼容路由（`/api/auth/login/`、`/api/auth/me/`）。
3. `infrastructure` 的 `/internal/*` 接口增加内部令牌鉴权。
4. `gateway/platform-control` 调用内部接口时补充 `X-Internal-Token`。

## 2. 执行命令与结果

### 2.1 Gateway 回归

```bash
cd /Users/wangsheng/fip/agenticorcha/gateway
./.venv/bin/pytest -q tests/test_interface_contract_review.py tests/test_auth_integration.py tests/test_platform_bff.py
```

- 结果：`35 passed in 0.61s`

### 2.2 Infrastructure 回归

```bash
cd /Users/wangsheng/fip/agenticorcha/infrastructure
../gateway/.venv/bin/python -m pytest -q tests/test_infra_api.py
```

- 结果：`3 passed, 2 warnings`
- 说明：warning 为 FastAPI `on_event` 弃用提示，不影响通过。

## 3. 结论

- 本轮修复对应的关键回归点已通过。
- 新增的契约与安全回归测试已纳入可重复执行命令，可作为后续门禁基础。

---

## 4. 第二轮加固（同日追加）

### 4.1 加固内容

1. 移除 `dev-user-token` 认证旁路（internal verify 不再接受后门 token）。
2. AppBuilder 租户上下文改为必填（缺失 `X-Tenant-Id` / `tenant_id` 返回 400）。
3. Product proxy 改为读取 `settings` 配置，不再硬编码服务地址与端口。

### 4.2 新增/更新测试

1. `infrastructure/tests/test_infra_api.py` 新增 `test_auth_verify_rejects_dev_backdoor_token`
2. `appbuilder/tests/test_runtime_module_config.py` 新增 `test_runtime_module_requires_tenant_context`
3. `gateway/tests/test_product_proxy_config.py` 新增代理 URL 配置化测试

### 4.3 第二轮执行命令与结果

```bash
cd /Users/wangsheng/fip/agenticorcha/infrastructure
../gateway/.venv/bin/python -m pytest -q tests/test_infra_api.py
```
- 结果：`4 passed`

```bash
cd /Users/wangsheng/fip/agenticorcha/appbuilder
../gateway/.venv/bin/python -m pytest -q tests/test_runtime_module_config.py
```
- 结果：`3 passed`

---

## 6. 第四轮配置对齐（部署与环境模板）

### 6.1 对齐内容

1. 统一 `.env` 模板变量名：`JWT_SECRET`（替换 `JWT_SIGNING_KEY`）、`INTERNAL_API_TOKEN`、`INFRA_INTERNAL_TOKEN`。
2. `deploy/docker-compose.dev.yml` 补齐 gateway/platform-control/infrastructure 所需安全变量传递。
3. `deploy/k8s/*.yaml` 增加生产环境关键 env（含 secretKeyRef 占位）。
4. runbook 与 gateway README 的配置清单同步到最新变量集。

### 6.2 一致性检查命令

```bash
cd /Users/wangsheng/fip/agenticorcha
rg -n "JWT_SIGNING_KEY|JWT_SECRET|INTERNAL_API_TOKEN|INFRA_INTERNAL_TOKEN|JWT_AUTH_MIDDLEWARE_ENABLED|INFRA_AUTH_ENABLED|ORCHA_PROXY_BASE_URL|DATACOGNIS_PROXY_BASE_URL|DECISIONOPS_PROXY_BASE_URL" deploy gateway/.env.example docs/aocha-deployment-runbook.md
```

- 结果：仅保留新变量名，未发现 `JWT_SIGNING_KEY` 残留。

---

## 7. 第五轮自动化（配置契约校验脚本）

### 7.1 新增内容

1. 新增脚本：`scripts/validate_env_contract.py`
2. 新增测试：`gateway/tests/test_env_contract_script.py`
3. Makefile 新增目标：`make env-contract-check`

### 7.2 执行结果

```bash
cd /Users/wangsheng/fip/agenticorcha
python3 scripts/validate_env_contract.py
```
- 结果：`Env contract check passed.`

```bash
cd /Users/wangsheng/fip/agenticorcha/gateway
./.venv/bin/pytest -q tests/test_env_contract_script.py tests/test_settings_security.py tests/test_product_proxy_config.py
```
- 结果：`4 passed`

---

## 8. 第六轮清理（FastAPI `on_event` 弃用告警）

### 8.1 改造内容

1. `appbuilder`：`@app.on_event("startup")` 改为 `lifespan` 初始化。
2. `infrastructure`：`@app.on_event("startup")` 改为 `lifespan` 初始化。

### 8.2 回归结果

```bash
cd /Users/wangsheng/fip/agenticorcha/appbuilder
../gateway/.venv/bin/python -m pytest -q tests/test_runtime_module_config.py
```
- 结果：`3 passed`

```bash
cd /Users/wangsheng/fip/agenticorcha/infrastructure
../gateway/.venv/bin/python -m pytest -q tests/test_infra_api.py tests/test_jwt_security.py
```
- 结果：`7 passed`

```bash
cd /Users/wangsheng/fip/agenticorcha/gateway
./.venv/bin/pytest -q tests/test_env_contract_script.py tests/test_settings_security.py tests/test_product_proxy_config.py tests/test_interface_contract_review.py tests/test_auth_integration.py tests/test_platform_bff.py
```
- 结果：`39 passed`

---

## 9. 第七轮收敛（统一安全基线入口）

### 9.1 新增内容

1. Makefile 新增 `ci-security-baseline` 目标，聚合以下检查：
   - `scripts/validate_env_contract.py`
   - gateway 关键安全与契约测试集合
   - infrastructure 安全测试集合
   - appbuilder 租户上下文测试

### 9.2 执行结果

```bash
cd /Users/wangsheng/fip/agenticorcha
make ci-security-baseline
```

- 结果：
  - env contract check passed
  - gateway: `39 passed`
  - infrastructure: `7 passed`
  - appbuilder: `3 passed`

```bash
cd /Users/wangsheng/fip/agenticorcha/gateway
./.venv/bin/pytest -q tests/test_product_proxy_config.py tests/test_interface_contract_review.py tests/test_auth_integration.py tests/test_platform_bff.py
```
- 结果：`36 passed`

---

## 5. 第三轮硬化（生产环境硬失败规则）

### 5.1 硬化内容

1. Gateway：`debug=false` 时禁止默认 `INFRA_INTERNAL_TOKEN`。
2. Platform-Control：生产环境禁止默认 `CONTROL_API_TOKEN` 与 `INTERNAL_API_TOKEN`。
3. Infrastructure：
   - 生产环境禁止默认 `INTERNAL_API_TOKEN`。
   - `JWTHandler` 在生产环境拒绝默认/弱 `JWT_SECRET`（长度 < 32）。

### 5.2 新增测试

1. `gateway/tests/test_settings_security.py`
2. `infrastructure/tests/test_jwt_security.py`

### 5.3 第三轮执行命令与结果

```bash
cd /Users/wangsheng/fip/agenticorcha/gateway
./.venv/bin/pytest -q tests/test_settings_security.py tests/test_product_proxy_config.py tests/test_interface_contract_review.py tests/test_auth_integration.py tests/test_platform_bff.py
```
- 结果：`38 passed`

```bash
cd /Users/wangsheng/fip/agenticorcha/infrastructure
../gateway/.venv/bin/python -m pytest -q tests/test_infra_api.py tests/test_jwt_security.py
```
- 结果：`7 passed`

```bash
cd /Users/wangsheng/fip/agenticorcha/appbuilder
../gateway/.venv/bin/python -m pytest -q tests/test_runtime_module_config.py
```
- 结果：`3 passed`

---

## 10. 第八轮收尾（预检脚本 + /api/auth 契约补齐 + CI 工作流）

### 10.1 新增与调整

1. 新增预检脚本：`scripts/preflight_security_check.py`
2. 新增测试：`gateway/tests/test_preflight_security_script.py`
3. `Makefile`：
   - 新增 `preflight-security-check`
   - `ci-security-baseline` 增加 preflight 实跑（strict-prod + 强口令样例）
4. 新增 GitHub Actions：`.github/workflows/security-baseline.yml`
5. 网关认证契约补齐：`gateway/gateway/api/auth_views.py`
   - 新增 `/api/auth/send-code/`
   - 新增 `/api/auth/register/phone/`
   - 新增 `/api/auth/login/phone/`
   - 新增 `/api/auth/login/`
   - 新增 `/api/auth/token/refresh/`
   - 新增 `/api/auth/me/`
   - `/api/auth/logout/` 改为转发 account API
6. 契约测试兼容更新：`gateway/tests/test_interface_contract_review.py`

### 10.2 第八轮执行结果

```bash
cd /Users/wangsheng/fip/agenticorcha/gateway
./.venv/bin/pytest -q tests/test_preflight_security_script.py tests/test_interface_contract_review.py tests/test_auth_integration.py tests/test_platform_bff.py tests/test_product_proxy_config.py tests/test_settings_security.py tests/test_env_contract_script.py
```
- 结果：`41 passed`

```bash
cd /Users/wangsheng/fip/agenticorcha
make ci-security-baseline
```
- 结果：
  - env contract check passed
  - security preflight passed
  - gateway: `41 passed`
  - infrastructure: `7 passed`
  - appbuilder: `3 passed`
