# Step 6 - 存量项目持续改造工作流（非重建）

> Process archive: this workflow file includes historical task references and should not override current architecture decisions.

目标：在已有 `fipai-platform` 代码基础上持续迭代，而不是从头搭工程。

## 1. 初始化（接管当前代码）

```bash
cd /Users/wangsheng/fipai-platform
bash scripts/agent_init_existing_workflow.sh
```

该命令会：
- 扫描当前未提交和未跟踪文件
- 自动生成 `ops/agent-workflow/tasks/TASK-001.yaml`
- 将当前改动视为“进行中任务”基线

## 2. 配置 Agent 命令

```bash
cp scripts/agent_commands.example.env scripts/agent_commands.env
source scripts/agent_commands.env
```

## 3. 持续执行（一次/循环）

```bash
# 先演练，不真正执行 agent
bash scripts/agent_orchestrator_existing.sh --once --dry-run

# 持续跑，直到 todo 任务清空
bash scripts/agent_orchestrator_existing.sh --loop
```

## 4. 增量开发规则

- 永远在现有目录下改（`services/*`），不新建平行“重做版”目录。
- 每个任务只改一个清晰目标，避免大爆炸式提交。
- 每完成一个任务，更新 `status` 与 `acceptance_checks`。
- 任务依赖满足后再推进下一任务。

## 5. 当前任务拆分（已落地）

- `TASK-001`：总控拆分任务（Hermes）
  - 负责定义本轮增量拆分与依赖关系。
- `TASK-002`：Gateway 改动稳定化（Codex）
  - 文件范围：`services/gateway/gateway/*`
  - 检查：`pytest tests/test_direct_llm.py tests/test_router.py`
- `TASK-003`：Middleware 启动与认证改动稳定化（Codex）
  - 文件范围：`services/middleware/*`
  - 检查：`pytest tests/test_config_validation.py` + 认证/健康相关 smoke 子集
- `TASK-004`：Platform-control 与 contracts/docs 对齐（Claude）
  - 文件范围：`services/platform-control/*` + `contracts/*` + `docs/*`
  - 检查：`python3 -m compileall services/platform-control/app`
- `TASK-005`：回归收口与交付说明（Hermes）
  - 检查：`make test-gateway` + `make test-middleware`
  - 输出：状态回写、交付摘要、风险/回滚说明

任务定义位于：`ops/agent-workflow/tasks/TASK-00{1..5}.yaml`

核心原则：先稳定，再扩展；先增量闭环，再大功能迭代。
