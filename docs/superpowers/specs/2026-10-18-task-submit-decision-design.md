# TaskRun 提交 Decision 适配设计

## 目标

让用户显式把一次成功的 AgenticOrcha TaskRun 提交为 DecisionOps 待审批 Decision。

## 入口

`POST /api/v1/tasks/{taskId}/runs/{runId}/submit-decision`

- 当前用户必须拥有 TaskRun，且 `tenantId` 必须是 UUID。
- 从当前 JWT 提取 Bearer Token，并转发 `X-Tenant-Id` 与 `Idempotency-Key`。
- 请求包含 DecisionOps `caseId`、预算和摘要；options 由本次 TaskRun 的 BusinessDeliverable 生成。
- 只允许 `SUCCEEDED` 或 `PARTIAL_SUCCESS` 的 TaskRun；无业务交付物时拒绝。
- DecisionOps 负责 Case/Decision 的持久化幂等和审批状态；AgenticOrcha 只负责适配与转发。

## 失败语义

DecisionOps 4xx 原样映射为业务错误；网络失败映射为 `FIP_UNREACHABLE`。不会把“HTTP 调用成功”伪装成 Decision 已批准。
