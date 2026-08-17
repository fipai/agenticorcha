# platform-runtime

执行面子项目骨架（Phase A）。

## 目标职责
- `single-agent` / `multi-agent` 执行
- 任务执行与触发分发
- 执行态配置热刷新

## 本阶段
- 仅提供最小可运行 FastAPI stub，不接入现网流量。

## 本地启动
```bash
cd services/platform-runtime
python3 -m venv .venv
source .venv/bin/activate
pip install -r requirements.txt
uvicorn app.main:app --host 0.0.0.0 --port 8011 --reload
```

## 环境变量
- `RUNTIME_HTTP_FALLBACK_ENABLED`：预留开关，当前默认关闭回退适配链路
- `RUNTIME_RUNS_BACKEND`：运行记录存储后端，`sqlite`（默认）| `postgres` | `memory`
- `RUNTIME_RUNS_SQLITE_PATH`：SQLite 文件路径，默认 `/tmp/platform-runtime-runs.db`
- `RUNTIME_RUNS_PG_DSN`：PostgreSQL DSN（当 backend=postgres）
- `RUNTIME_RUNS_PG_HOST` / `RUNTIME_RUNS_PG_PORT` / `RUNTIME_RUNS_PG_DATABASE` / `RUNTIME_RUNS_PG_USER` / `RUNTIME_RUNS_PG_PASSWORD` / `RUNTIME_RUNS_PG_SSLMODE`：PostgreSQL 分项配置（DSN 未配置时使用）

## 执行策略
- `runtime/execute` 优先走本地执行引擎（Phase B）。
- 本地执行不可用时直接返回错误，不再走旧适配回退链路。
