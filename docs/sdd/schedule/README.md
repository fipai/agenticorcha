# schedule — 定时任务

| 项 | 值 |
|----|-----|
| 源码包 | `com.nxin.chatbot.schedule`（64 文件） |
| 实现状态 | ✅ Redis ZSet + Stream 已落地 |
| 最后核对 | 2026-07-06 |

## 1. 目标与边界

- 定时任务定义、多执行人、数据集 Token（`ScheduleDatasetTokenService`）。
- 触发后走会话/LLM 链路；路由 reason = SCHEDULE。

## 2. 核心类

| 类 | 职责 |
|----|------|
| `ScheduleTaskController` | 管理端任务 CRUD |
| `ScheduleTaskPortalController` | 门户任务 |
| `ScheduleTaskRecordController` | 执行记录 |
| `ScheduleTaskExecutor` | 执行器 |
| `ScheduleDelayQueueService` / `ScheduleReadyQueueService` | 延迟/就绪队列 |

## 3. API（与 Controller 一致）

| 路径 | Controller |
|------|------------|
| `/api/manage/v1/schedule/task` | ScheduleTaskController |
| `/api/portal/v1/schedule/task` | ScheduleTaskPortalController |
| `/api/manage/v1/schedule/task-record` | ScheduleTaskRecordController |

> 接口明细见 [api/2026-04-27-定时任务接口文档.md](./api/2026-04-27-定时任务接口文档.md)。

## 4. 专项设计

| 文档 | 状态 |
|------|------|
| [2026-04-15-schedule-task-design](./design/2026-04-15-schedule-task-design.md) | ✅ |
| [2026-06-18-定时任务多执行人与dataset-token升级方案](./design/2026-06-18-定时任务多执行人与dataset-token升级方案.md) | ✅ |
| [2026-07-06-schedule-task-skill-design](./design/2026-07-06-schedule-task-skill-design.md) | 设计稿 — 标准技能 v2（Zxh2Channel 语义创建） |

## 5. SQL

- `docs/sql/sqlupdate/2026/2026-04-23-schedule-core-tables.sql`
- `docs/sql/sqlupdate/2026/2026-06-18-schedule-multi-executor-dataset-token.sql`
