# Agent Parallel Execution

目标：让 Codex / Claude / Hermes 按任务 owner 并行执行，减少人工串行推进。

## 1. 脚本

- `scripts/agent_orchestrator_parallel.sh`

该脚本基于 `ops/agent-workflow/tasks/TASK-*.yaml` 调度任务，并支持：

- 多 worker 并行（按 agent 分类）
- 基于目录锁的任务互斥（同一 task 只会被一个 worker 执行）
- 任务失败重试（`run_attempts` + `retry_policy.max_retries`）
- 超过重试上限自动隔离（`ops/agent-workflow/tasks/.quarantine/`）
- 每次任务结束后更新 `project_state.yaml` 指标

## 2. 使用方式

```bash
cd /Users/wangsheng/fipai-platform
source scripts/agent_commands.env

# 单次调度（每个 worker 最多抢 1 个任务）
bash scripts/agent_orchestrator_parallel.sh --once

# 持续调度（直到各 agent 没有待执行任务）
bash scripts/agent_orchestrator_parallel.sh --loop
```

## 3. 关键环境变量

```bash
# 任务分发命令模板（必须）
ORCH_AGENT_CMD_CODEX="codex run --task-file {task_file}"
ORCH_AGENT_CMD_CLAUDE="claude-code run --task-file {task_file}"
ORCH_AGENT_CMD_HERMES="hermes-agent run --task-file {task_file}"

# 并发 worker 数（可选）
PARALLEL_CODEX_WORKERS=2
PARALLEL_CLAUDE_WORKERS=1
PARALLEL_HERMES_WORKERS=1

# 循环模式下轮询间隔（秒）
SLEEP_SECONDS=5
```

## 4. 任务编排规则

- 只会执行 `status: todo|pending` 的任务。
- 只有依赖任务 `status: done` 后才可执行。
- 同一 agent worker 只会挑选自己 owner 的任务。
- priority 使用 `P0 > P1 > P2 > P3`。

## 5. 失败隔离

当任务执行失败或验收失败，且 `run_attempts > max_retries`：

- task 状态置为 `blocked`
- 在 `ops/agent-workflow/tasks/.quarantine/<TASK_ID>.txt` 写入失败原因与时间戳

## 6. 质量闸口建议

建议每个 TASK 至少包含这三类 `acceptance_checks`：

- 语法/编译：如 `python3 -m compileall ...`
- 单元/集成测试：如 `pytest -q ...`
- 结构约束：如 `rg -n` 验证关键字段、契约标签、路由规则
- 端到端链路：如 `make test-e2e` 覆盖 `trigger -> task -> runtime -> audit`

## 7. 运行建议

- 首次启用并行建议 `--once --dry-run` 验证命令模板。
- 优先把跨服务重构拆成多个 P0/P1 小任务，避免一个大任务锁住流水线。
- 每次变更任务定义后，确认 `acceptance_checks` 可以在仓库根目录复现。
