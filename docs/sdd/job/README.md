# job — 分布式任务（Job Center）

| 项 | 值 |
|----|-----|
| 源码包 | `com.nxin.chatbot.job`（2 文件） |
| 实现状态 | 📋 Job 类已注册；`JobConfig` 整类 **`//@Configuration` 注释**，Worker 默认未启动 |
| 最后核对 | 2026-07-06 |

## 1. 目标与边界

nxin `job-center-client` 接入，与 [schedule](../schedule/README.md) 业务定时任务（Redis ZSet/Stream）互补。

## 2. 核心类

| 类 | 职责 |
|----|------|
| `ConsumeStageDetailJob` | 从队列消费 `ChatStageDetail`（`ChatStageDetailService.leftPopFromQueueAndConsume`） |
| `DeleteOutOfDateHistoryJob` | 清理过期阶段历史（`ChatStageListService.deleteOutOfDateData`） |
| `JobConfig`（`common.config`） | ZK 注册 + `RpcJobWorker` Bean；**当前未启用** |

## 3. 配置

- Zookeeper：`public` 命名空间 `zookeeper`（Apollo）
- RPC 端口：`rpc.port`（应用配置）
- 详见 [code-baseline.md](../architecture/code-baseline.md)
