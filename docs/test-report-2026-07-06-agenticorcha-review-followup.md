# AgenticOrcha 测试报告（Review 后续）

> 执行时间：2026-07-06  
> 对应审查文档：`agenticorcha/docs/review-2026-07-06-agenticorcha.md`

## 1. 本次新增测试

- 文件：[`gateway/tests/test_interface_contract_review.py`](/Users/wangsheng/fip/agenticorcha/gateway/tests/test_interface_contract_review.py)
- 覆盖目标：
  1. 公共认证路由契约（`/api/auth/login/`、`/api/auth/me/`）  
  2. 平台登录接口不应被先验 JWT 拦截  
  3. `infrastructure` 的 `/internal/*` 接口应具备服务级鉴权

## 2. 执行命令

```bash
cd /Users/wangsheng/fip/agenticorcha/gateway
./.venv/bin/pytest -q tests/test_interface_contract_review.py
```

## 3. 测试结果

- 总计：5
- 通过：0
- 失败：5
- 失败用例：
  1. `test_contract_requires_api_auth_login_route`
  2. `test_contract_requires_api_auth_me_route`
  3. `test_platform_login_should_not_require_existing_bearer`
  4. `test_internal_auth_verify_requires_service_auth`
  5. `test_internal_audit_log_requires_service_auth`

## 4. 失败结论映射

1. `/api/auth/login/` 与 `/api/auth/me/` 当前返回 404，和 `INTERFACES.md` 不一致。  
2. `/api/v1/platform/auth/login/` 当前返回 401，说明登录入口被 JWT 中间件拦截。  
3. `infrastructure` 内部接口当前可在无服务级鉴权下直接访问，返回 200。

## 5. 结论

- 这组测试与代码审查结论一致，验证了关键契约和安全问题**可稳定复现**。  
- 下一步应先修复 review 中的 Critical 项，再将本测试作为回归门禁保留。
