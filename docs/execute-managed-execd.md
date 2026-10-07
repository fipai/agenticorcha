# Execute 输出管控:现状与 execd 迁移

本文档说明 `execute_managed.py` 包装层的当前实现、性能权衡,以及将控制逻辑下沉到沙箱 **execd** 的待办方向。

## 现状(Phase P1-B 2026-10-07 之后)

Agent 侧 `LocalCommandSandbox.execute()` 在启用 proot 且存在 `user_id` 时,会把用户命令再包一层 `sandbox_scripts/execute_managed.py`:

```
Agent (local_command_sandbox.py)
  └─ POST /command
       └─ proot 包装
            └─ python3 execute_managed.py <payload_b64>
                 └─ sh -c "<用户命令>"
```

`execute_managed.py` 负责:

1. 将 stdout/stderr 写入 `/tmp/execute-output-*.stdout.txt` / `.stderr.txt`
2. 按大小阈值判断「内联返回」或「摘要模式」(JSON shape、Markdown 大纲、二进制/base64 提示等)
3. 在 stdout 首行输出 `__EXECUTE_OUTPUT_META__` + JSON,供 Agent 解析

**Phase P1-B 清理**:
- `_build_execute_managed_inline_command`(内联 fallback 脚本,~280 行)与 `SANDBOX_EXECUTE_MANAGED_INLINE_FALLBACK` env 已删除。
  旧场景下沙箱内若 `sandbox_scripts/execute_managed.py` 缺失,Agent 会临时拼一个 `python3 - <<'PY' ... PY` heredoc 兜底;
  现在统一走 `sandbox_scripts/execute_managed.py`,保证单一脚本源,避免漂移。
- `PROOT_HIDDEN_SANDBOX_ENV_NAMES` 删除 `SANDBOX_EXECUTE_MANAGED_INLINE_FALLBACK`,加 `SANDBOX_EXECD_NATIVE_CAPTURE`。
- 新增 `execd_native_capture_enabled_from_environment()` 与 `_execd_native_capture(user_id)`:
  - env 默认 off,opt-in via `SANDBOX_EXECD_NATIVE_CAPTURE=1`。
  - 当 on 且 capture eligible 时,Agent 跳过 `execute_managed.py` 包装,改为向 execd `/command` payload 投递 `capture_output` 块(见下方协议)。
  - execd 仍需自身实现 capture 才有效;在 execd 支持到位之前,该开关保持 off,行为不变。

## 问题

每次 `execute` 多启动一个 Python 子进程,在频繁调用 shell 工具时开销明显。

当前临时开关(**Agent 进程**读取,非 execd):

| 变量 | 说明 | 默认 |
|------|------|------|
| `SANDBOX_EXECUTE_MANAGED` | `0` / `false` / `no` / `off` 时跳过包装,直接执行用户命令 | 开启 |
| `SANDBOX_EXECD_NATIVE_CAPTURE` | `1` 时向 execd 传 capture 块(需 execd 实现,见协议) | 关闭 |

关闭 `SANDBOX_EXECUTE_MANAGED` 后命令更快,但大输出不再落盘摘要,改由 Agent 侧 `truncate_execute_tool_output` 截断。

配置示例见 `docker/.env.example`、`docker/docker-compose.yml`(`agent` 服务)。

## 目标架构(TODO)

将输出捕获、阈值判断、摘要生成下沉到 **execd**(`opensandbox/execd`),由沙箱进程在 `POST /command` 内完成,而不是由 Agent 拼 `python3 execute_managed.py ...` 命令。

```
Agent (local_command_sandbox.py)
  └─ POST /command  { command, capture_output?, ... }
       └─ execd:执行 + 输出管控 + NDJSON/SSE 回传
            └─ sh -c "<用户命令>"   (无额外 Python 包装)
```

### 协议(Agent 侧已就绪,execd 待实现)

**请求体增量**(仅当 `SANDBOX_EXECD_NATIVE_CAPTURE=1`):

```json
{
  "command": "sh -c '...用户命令...'",
  "timeout": 30000,
  "capture_output": {
    "max_chars": 30000,
    "max_lines": 300,
    "stdout_path": "/tmp/execute-output-20261007-...stdout.txt",
    "stderr_path": "/tmp/execute-output-20261007-...stderr.txt",
    "meta_event_type": "execute_output_meta"
  }
}
```

字段语义:
- `max_chars` / `max_lines`:阈值,与原 `execute_managed.py` payload 同名。
- `stdout_path` / `stderr_path`:execd 把 raw stdout/stderr 落盘到这些路径,**沿用现有 `/tmp/execute-output-*.txt` 命名**,便于 Agent analyzer 阶段不需改路径。
- `meta_event_type`:execd 完成后应发的 SSE/NDJSON 事件 `type` 字段。默认 `"execute_output_meta"`,协议允许 execd 自定义类型。

**响应事件增量**(替换 `__EXECUTE_OUTPUT_META__` stdout 前缀行):

```json
{
  "type": "execute_output_meta",
  "exit_code": 0,
  "mode": "summary",
  "stdout_path": "/tmp/...stdout.txt",
  "stderr_path": "/tmp/...stderr.txt",
  "stdout_bytes": 12345,
  "stderr_bytes": 0,
  "stdout_lines": 42,
  "stderr_lines": 0,
  "detected_type": "json",
  "feature_preview": "list[2] {\"items\": ...}"
}
```

字段语义与原 meta prefix 完全对齐 —— Agent `_extract_native_capture_meta()` 把 `type` 字段剥掉后,得到的 dict 与 `_parse_execute_output_meta()` 的返回同构,可直接进入 analyzer 阶段。

**Agent 端实现**:`local_command_sandbox.py`
- `execd_native_capture_enabled_from_environment()`:env 解析
- `LocalCommandSandbox._execd_native_capture(user_id)`:双闸门(proot+user_id + native env)
- SSE 循环:`if execd_native_capture and capture_enabled and event_type == "execute_output_meta": capture_meta = _extract_native_capture_meta(event)`
- 旧路径(`capture_enabled and not execd_native_capture`)仍走 `_build_execute_managed_command` → `python3 execute_managed.py <b64>`,**行为完全不变**

### 预期收益

- 去掉每层 execute 的 Python 子进程
- 输出大小策略与 execd 超时、流式 stdout 统一配置
- Agent 只发用户命令与策略参数,不再维护 `execute_managed.py` 与内联 fallback 脚本

### 待办清单

- [x] **Agent**:删除 `_build_execute_managed_inline_command` + `SANDBOX_EXECUTE_MANAGED_INLINE_FALLBACK` env(Phase P1-B)
- [x] **Agent**:execd-native capture 协议落地(payload + meta 事件解析 + 双闸门) (Phase P1-B)
- [ ] **execd**:在 `/command` 实现 `capture_output` 块语义 —— 落盘、阈值、摘要、`execute_output_meta` 事件
- [ ] **execd**:启动参数或环境变量控制默认是否开启 capture(替代当前 `SANDBOX_EXECUTE_MANAGED` 在 Agent 侧读配置的方式)
- [ ] **Agent**:`SANDBOX_EXECUTE_MANAGED` 与 `execute_managed.py` 弃用并在一段时间后移除
- [ ] **测试**:大 JSON / Markdown / base64 输出用例改对 execd 集成测试;保留 Agent 侧 meta 解析单测

### 迁移注意

1. **向后兼容**:灰度期可同时支持「旧:Agent 拼包装命令」与「新:execd 原生 capture」,由 execd 版本或请求字段区分。Phase P1-B 的双闸门(`_execd_native_capture`)提供这条切换路径。
2. **proot 边界**:capture 应在 proot 内的用户命令执行之后统计输出,与现有 spill 文件路径(用户 `/tmp`)一致。`stdout_path` / `stderr_path` 是 proot 内可见路径。
3. **流式**:`stream=true` 时需约定大输出是边流边截断,还是执行结束后一次性 meta(与当前 `capture_enabled` 禁用流式行为对齐)。Phase P1-B 选择「一次性 meta」,与 `should_stream = requested_stream and not capture_enabled` 的现有策略一致。
4. **协议版本**:未来若 execd 改 event 类型名,Agent `_extract_native_capture_meta` 需更新;短期通过 `meta_event_type` 字段协商。

## 参考

- `sandbox_scripts/execute_managed.py`(gitignored,需原环境提供)
- `local_command_sandbox.py`:`execute_managed_enabled_from_environment`、`execd_native_capture_enabled_from_environment`、`_execute_capture_enabled`、`_execd_native_capture`、`_build_execute_managed_command`、`_extract_native_capture_meta`
- [project-roadmap.md](./project-roadmap.md) — Phase 1 余量「execd 侧 execute 输出管控」
