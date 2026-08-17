# Step4 Review & GitHub Sync

> Archived review snapshot: contains middleware-era checks; keep for history, not for current acceptance criteria.

更新时间: 2026-06-01

## 1. 已完成修复（按风险）

### 高风险
- Runtime 配置按租户隔离存储（`runtime:{tenant}:{module}`），避免跨租户覆盖。
- Runtime 配置缺表问题处理：`config_system_config` 已创建（`migrate --run-syncdb`）。

### 中风险
- Runtime `PUT` 增强模块级 payload 校验，非法数据返回 `400`。
- Console 执行引擎页面增加“成功加载后才允许保存”的门禁，保存按钮在未加载时禁用。
- 执行引擎页面除零保护，避免出现 `NaN%`。

### 低风险
- Middleware runtime 测试覆盖补强：默认回退、非法模块、多模块校验、租户参数解析。
- Gateway runtime 代理测试补充 query 透传校验。

## 2. 建议 GitHub 提交切分

1. `fix(runtime): tenant scoped config key + runtime schema validation`
2. `fix(console): guard runtime save before load + safe zero division`
3. `test(runtime): expand middleware/gateway runtime bff coverage`
4. `docs(runtime): add runtime api and tenant resolution notes`

## 3. 提交前检查清单

- Console 构建通过：`cd services/console && npm run build`
- Python 语法检查：
  - `python3 -m py_compile services/middleware/fipai_middleware/apps/prompt_editor/views.py`
  - `python3 -m py_compile services/middleware/tests/test_smoke.py`
  - `python3 -m py_compile services/gateway/tests/test_platform_bff.py`
- 运行时接口手工验收（推荐）：
  - 两个租户分别写入同模块并读回，互不覆盖
  - 发送非法 payload 返回 `400`

## 4. 备注

当前环境未安装 `pytest`，无法本机跑完整测试套件；已用语法检查、构建、以及 runtime 接口实测替代。
