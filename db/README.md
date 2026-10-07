# AgenticOrcha — 数据库迁移与 Pydantic

> 2026-09 接入 Alembic。dev 默认 SQLite、prod 切 PG，schema 单一来源是
> `db/migrations/versions/`，ORM model 改完直接 `revision --autogenerate`。

---

## 快速命令

```bash
# 启动（gateway / seed / 数据迁移统一走 init_db → alembic upgrade head）
.venv311/bin/python -m db.seed

# 看当前 migration 状态
.venv311/bin/alembic -c db/alembic.ini current

# 升到最新
.venv311/bin/alembic -c db/alembic.ini upgrade head

# 回滚一步
.venv311/bin/alembic -c db/alembic.ini downgrade -1

# 改了 db/models.py 后生成新 revision
.venv311/bin/alembic -c db/alembic.ini revision --autogenerate -m "add foo bar column"

# 生成空 revision（手写 upgrade/downgrade）
.venv311/bin/alembic -c db/alembic.ini revision -m "manual data backfill"

# 看历史
.venv311/bin/alembic -c db/alembic.ini history --verbose
```

---

## URL 来源优先级：

1. 环境变量 `DATABASE_URL` — 例如：
   - dev SQLite: `sqlite:///./data/dev.db`
   - prod PG: `postgresql+psycopg://user:pwd@host:5432/dbname`
2. 未设置 → dev SQLite 默认值：`sqlite:///./data/dev.db`

`db/database.py:get_database_url()` 是单一来源；alembic `env.py` 也从这里读，
不走 alembic.ini 里的硬编码。

---

## 修改 ORM 后的常规流程

```bash
# 1. 改 db/models.py（加 column / 新 model / 加 index）

# 2. 跑 autogenerate
.venv311/bin/alembic -c db/alembic.ini revision --autogenerate -m "add agents.tenant_id"
# → db/migrations/versions/<rev>_add_agents_tenant_id.py 自动生成

# 3. 检查生成文件（autogenerate 不一定 100% 准确）
#    - 复杂默认值要手动加 server_default
#    - 大表 ALTER COLUMN 要分批

# 4. 应用
.venv312/bin/alembic -c db/alembic.ini upgrade head

# 5. 跑 seed / 启动 gateway 验证
```

---

## 首次部署到新 PG

```bash
# 1. 建空库
createdb agenticorcha_prod

# 2. 跑迁移
DATABASE_URL='postgresql+psycopg://orcha:pwd@db.prod/agenticorcha_prod' \
  .venv311/bin/alembic -c db/alembic.ini upgrade head

# 3. 灌种子（或后续接真实数据）
DATABASE_URL='postgresql+psycopg://orcha:pwd@db.prod/agenticorcha_prod' \
  .venv311/bin/python -m db.seed

# 4. systemd EnvironmentFile 设 DATABASE_URL，重启 gateway
```

---

## 已知约束

- Alembic `env.py` 自动判断 URL 是否 SQLite → 用 `batch_alter_table`（SQLite
  不支持原生 `ALTER`）。PG 走标准路径。
- `default=...`（应用层 default）不会生成 `server_default`（schema 层）——
  autogenerate 不识别应用层 default。需要 schema 默认值时手动加
  `sa.Column(..., server_default="...")` 到 migration。
- 大表 ALTER（>1M 行）要分批：`op.execute("...")` + per-batch `commit`，
  避免长事务。

---

## 当前 model 一览（11 张业务表）

| 表 | 用途 |
|---|---|
| `users` | 用户（JWT subject 关联） |
| `agents` | 智能体 |
| `skills` | 技能 |
| `skill_bindings` | Agent ↔ Skill 多对多（唯一索引） |
| `resources` | 数据集/知识库/指标三 type |
| `sessions` | 会话（前端 session_id） |
| `messages` | 会话消息（unified 持久化层） |
| `tasks` | 任务（自动/手动） |
| `notifications` | 通知 |
| `triggers` | 触发器（schedule/event） |
| `artifacts` | 产出物 |
| `llm_configs` | LLM 配置 |

`alembic_version` 单独记录当前 revision。