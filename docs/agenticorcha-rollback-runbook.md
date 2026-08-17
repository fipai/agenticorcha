# AgenticOrcha Rollback Runbook (Docker Compose)

本文档描述 AgenticOrcha 在 Docker Compose 环境下的最小回滚路径，目标是做到“可快速恢复流量 + 可验证 + 可追溯”。

## 何时回滚

- 关键 API 不可用（`/health`、`/openapi.json`、`/api/v1/*`）
- 认证/鉴权异常（大量 `401/403` 或错误放行）
- 运行时依赖不可达导致错误率飙升（Gateway → Runtime/Control/Infra 上游）
- 变更影响范围不清晰，且无法在 15 分钟内定位/缓解

## 回滚前门禁（推荐）

在仓库根目录执行：

`make ci-security-baseline`

该命令会进行 env 合约校验、生产安全预检、以及关键测试（含最小 smoke/contract）。

## 最小回滚步骤

1) 关闭“去中间件”切流（如果已执行过 cutover）

`make rollback-middleware-on`

2) 观察与验证

- `docker compose -f deploy/docker-compose.dev.yml ps`
- `curl -s http://localhost:8000/health`
- `curl -s http://localhost:8000/openapi.json | head`
- （可选）再次执行 `make ci-pr-minimal`

## 注意事项

- `make rollback-middleware-on` 默认使用 `deploy/docker-compose.dev.yml`；可通过环境变量覆盖：`COMPOSE_FILE=/path/to/docker-compose.yml`.
- 回滚后如需再次推进切流，使用 `make cutover-middleware-off` 并在完成后执行验证门禁。

