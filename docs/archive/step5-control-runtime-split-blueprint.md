# Step 5 - Control / Runtime 拆分蓝图

> Archived migration blueprint: keep as transition history; current baseline is five-service runtime-only architecture.

## 目标
- 在不影响现网行为的前提下，从当前 `middleware` 演进到两个子项目：
- `platform-control`：控制面（配置、租户、发布、审计）
- `platform-runtime`：执行面（single-agent、multi-agent、任务执行）

## 当前状态
- Dev compose 默认启用 Phase B：`RUNTIME_BACKEND=new`，Gateway 复杂消息走 `platform-runtime`。
- 回滚：设置 `RUNTIME_BACKEND=legacy` 即恢复 middleware 唯一执行路径。
- `gateway` 已预留配置项：
- `runtime_backend`
- `runtime_base_url`
- `control_base_url`

## 契约优先
- 契约文件：`contracts/control-runtime-openapi.yaml`
- 所有跨项目调用必须以契约字段命名为准，禁止页面层临时拼字段。

## 分阶段迁移
1. Phase A（当前）
- 建立子项目骨架与契约。
- 不改现网流量路径。

2. Phase B
- 在 `gateway` 增加灰度开关，支持 `legacy/new` 双后端。
- 新后端先接 `health`、`execute` 小流量。

3. Phase C
- 将触发器、任务执行逐步切到 `platform-runtime`。
- 控制面继续留在 `platform-control`。

4. Phase D
- 关闭 `legacy` 执行入口，保留回滚窗口。

## 回滚策略
- `runtime_backend` 改回 `legacy` 即回滚。
- 回滚后以 `middleware` 为唯一执行路径。
