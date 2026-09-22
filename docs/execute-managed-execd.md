# Execute 输出管控：现状与 execd 迁移

本文档说明 `execute_managed.py` 包装层的当前实现、性能权衡，以及将控制逻辑下沉到沙箱 **execd** 的待办方向。

## 现状

Agent 侧 `LocalCommandSandbox.execute()` 在启用 proot 且存在 `user_id` 时，会把用户命令再包一层 `sandbox_scripts/execute_managed.py`：

```
Agent (local_command_sandbox.py)
  └─ POST /command
       └─ proot 包装
            └─ python3 execute_managed.py <payload_b64>
                 └─ sh -c "<用户命令>"
```

`execute_managed.py` 负责：

1. 将 stdout/stderr 写入 `/tmp/execute-output-*.stdout.txt` / `.stderr.txt`
2. 按大小阈值判断「内联返回」或「摘要模式」（JSON shape、Markdown 大纲、二进制/base64 提示等）
3. 在 stdout 首行输出 `__EXECUTE_OUTPUT_META__` + JSON，供 Agent 解析

相关代码：

| 位置 | 职责 |
|------|------|
| `local_command_sandbox.py` | `_execute_capture_enabled`、`_build_execute_managed_command`、解析 meta、大输出 spill |
| `sandbox_scripts/execute_managed.py` | 沙盒内实际执行与输出分析 |

## 问题

每次 `execute` 多启动一个 Python 子进程，在频繁调用 shell 工具时开销明显。

当前临时开关（**Agent 进程**读取，非 execd）：

| 变量 | 说明 | 默认 |
|------|------|------|
| `SANDBOX_EXECUTE_MANAGED` | `0` / `false` / `off` 时跳过包装，直接执行用户命令 | 开启 |

关闭后命令更快，但大输出不再落盘摘要，改由 Agent 侧 `truncate_execute_tool_output` 截断。

配置示例见 `docker/.env.example`、`docker/docker-compose.yml`（`agent` 服务）。

## 目标架构（TODO）

将输出捕获、阈值判断、摘要生成下沉到 **execd**（`opensandbox/execd`），由沙箱进程在 `POST /command` 内完成，而不是由 Agent 拼 `python3 execute_managed.py ...` 命令。

```
Agent (local_command_sandbox.py)
  └─ POST /command  { command, capture_output?: true, ... }
       └─ execd：执行 + 输出管控 + NDJSON/SSE 回传
            └─ sh -c "<用户命令>"   （无额外 Python 包装）
```

### 预期收益

- 去掉每层 execute 的 Python 子进程
- 输出大小策略与 execd 超时、流式 stdout 统一配置
- Agent 只发用户命令与策略参数，不再维护 `execute_managed.py` 与内联 fallback 脚本

### 待办清单

- [ ] **execd**：在 `/command` 请求体增加可选字段（如 `capture_output`、`max_output_chars`、`max_output_lines`），execd 内实现与 `execute_managed.py` 等价的 inline / summary 语义
- [ ] **execd**：通过 NDJSON 事件或专用 meta 行返回结构化结果（兼容现有 `__EXECUTE_OUTPUT_META__` 前缀，或定义新 `type: execute_output_meta` 事件）
- [ ] **execd**：启动参数或环境变量控制默认是否开启 capture（替代当前 `SANDBOX_EXECUTE_MANAGED` 在 Agent 侧读配置的方式）
- [ ] **Agent**：`LocalCommandSandbox` 删除 `_build_execute_managed_command` 包装路径，改为向 execd 传 capture 参数
- [ ] **部署**：`sandbox_scripts/execute_managed.py` 标记废弃并在一段时间后移除；`SANDBOX_EXECUTE_MANAGED_INLINE_FALLBACK` 一并删除
- [ ] **测试**：大 JSON / Markdown / base64 输出用例改对 execd 集成测试；保留 Agent 侧 meta 解析单测

### 迁移注意

1. **向后兼容**：灰度期可同时支持「旧：Agent 拼包装命令」与「新：execd 原生 capture」，由 execd 版本或请求字段区分。
2. **proot 边界**：capture 应在 proot 内的用户命令执行之后统计输出，与现有 spill 文件路径（用户 `/tmp`）一致。
3. **流式**：`stream=true` 时需约定大输出是边流边截断，还是执行结束后一次性 meta（与当前 `capture_enabled` 禁用流式行为对齐）。

## 参考

- `sandbox_scripts/execute_managed.py`
- `local_command_sandbox.py`：`execute_managed_enabled_from_environment`、`_execute_capture_enabled`
- [project-roadmap.md](./project-roadmap.md) — Phase 1 余量「execd 侧 execute 输出管控」
