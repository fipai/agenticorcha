from __future__ import annotations

import json
import os
import sqlite3
from datetime import datetime, timezone
from pathlib import Path
from threading import Lock
from typing import Any, Optional, Protocol
from uuid import uuid4

dict_row = None


def _utc_now_iso() -> str:
    return datetime.now(timezone.utc).isoformat()


class RunsStore(Protocol):
    def create_run(
        self,
        *,
        tenant_id: str,
        run_type: str,
        agent_id: Optional[str] = None,
        status: str = "running",
        input_payload: Optional[dict[str, Any]] = None,
        metadata: Optional[dict[str, Any]] = None,
        trace_id: Optional[str] = None,
        parent_run_id: Optional[str] = None,
    ) -> dict[str, Any]:
        ...

    def add_step(
        self,
        *,
        run_id: str,
        step_type: str,
        status: str,
        detail: Optional[dict[str, Any]] = None,
        parent_step_id: Optional[str] = None,
    ) -> dict[str, Any]:
        ...

    def complete_run(self, *, run_id: str, status: str = "success", output_payload: Optional[dict[str, Any]] = None) -> None:
        ...

    def list_runs(
        self,
        *,
        tenant_id: str,
        run_type: Optional[str] = None,
        agent_id: Optional[str] = None,
        page: int = 1,
        page_size: int = 20,
        limit: Optional[int] = None,
    ) -> dict[str, Any]:
        ...

    def get_run_detail(self, *, tenant_id: str, run_id: str) -> dict[str, Any]:
        ...

    def reset_for_test(self) -> None:
        ...


class InMemoryRunsStore:
    """In-memory runs/run_steps store for chat/trigger/workflow history."""

    def __init__(self) -> None:
        self._runs: list[dict[str, Any]] = []
        self._steps: list[dict[str, Any]] = []

    @staticmethod
    def _enrich_run(run: dict[str, Any]) -> dict[str, Any]:
        out = dict(run)
        meta = out.get("metadata")
        if not isinstance(meta, dict):
            meta = {}
        if out.get("agent_id") in (None, ""):
            derived = meta.get("agent_id")
            if derived not in (None, ""):
                out["agent_id"] = str(derived)
        return out

    def create_run(
        self,
        *,
        tenant_id: str,
        run_type: str,
        agent_id: Optional[str] = None,
        status: str = "running",
        input_payload: Optional[dict[str, Any]] = None,
        metadata: Optional[dict[str, Any]] = None,
        trace_id: Optional[str] = None,
        parent_run_id: Optional[str] = None,
    ) -> dict[str, Any]:
        run = {
            "run_id": str(uuid4()),
            "tenant_id": tenant_id,
            "run_type": run_type,
            "agent_id": str(agent_id) if agent_id not in (None, "") else None,
            "status": status,
            "input": input_payload or {},
            "output": {},
            "metadata": metadata or {},
            "trace_id": trace_id,
            "parent_run_id": parent_run_id,
            "started_at": _utc_now_iso(),
            "completed_at": None,
        }
        self._runs.append(run)
        return dict(run)

    def add_step(
        self,
        *,
        run_id: str,
        step_type: str,
        status: str,
        detail: Optional[dict[str, Any]] = None,
        parent_step_id: Optional[str] = None,
    ) -> dict[str, Any]:
        step = {
            "step_id": str(uuid4()),
            "run_id": run_id,
            "step_type": step_type,
            "status": status,
            "detail": detail or {},
            "parent_step_id": parent_step_id,
            "created_at": _utc_now_iso(),
        }
        self._steps.append(step)
        return dict(step)

    def complete_run(self, *, run_id: str, status: str = "success", output_payload: Optional[dict[str, Any]] = None) -> None:
        for run in self._runs:
            if run["run_id"] == run_id:
                run["status"] = status
                run["output"] = output_payload or {}
                run["completed_at"] = _utc_now_iso()
                return

    def list_runs(
        self,
        *,
        tenant_id: str,
        run_type: Optional[str] = None,
        agent_id: Optional[str] = None,
        page: int = 1,
        page_size: int = 20,
        limit: Optional[int] = None,
    ) -> dict[str, Any]:
        rows = [r for r in self._runs if r.get("tenant_id") == tenant_id]
        if run_type:
            rows = [r for r in rows if r.get("run_type") == run_type]
        if agent_id:
            rows = [r for r in rows if str(r.get("agent_id") or (r.get("metadata") or {}).get("agent_id")) == str(agent_id)]
        rows = sorted(rows, key=lambda x: x.get("started_at", ""), reverse=True)
        total = len(rows)
        if limit is not None:
            size = max(1, min(int(limit), 200))
            return {"count": total, "results": [self._enrich_run(r) for r in rows[:size]], "page": 1, "page_size": size}

        page_no = max(1, int(page))
        size = max(1, min(int(page_size), 200))
        start = (page_no - 1) * size
        end = start + size
        return {"count": total, "results": [self._enrich_run(r) for r in rows[start:end]], "page": page_no, "page_size": size}

    def get_run_detail(self, *, tenant_id: str, run_id: str) -> dict[str, Any]:
        for run in self._runs:
            if run.get("tenant_id") == tenant_id and run.get("run_id") == run_id:
                steps = [dict(s) for s in self._steps if s.get("run_id") == run_id]
                return {"run": self._enrich_run(run), "run_steps": steps}
        raise LookupError("run not found")

    def reset_for_test(self) -> None:
        self._runs.clear()
        self._steps.clear()


class SqliteRunsStore:
    """SQLite-backed runs/run_steps store (durable across process restarts)."""

    def __init__(self, db_path: str) -> None:
        self._db_path = db_path
        self._lock = Lock()
        db_parent = Path(self._db_path).parent
        db_parent.mkdir(parents=True, exist_ok=True)
        self._init_db()

    def _connect(self) -> sqlite3.Connection:
        conn = sqlite3.connect(self._db_path)
        conn.row_factory = sqlite3.Row
        return conn

    def _init_db(self) -> None:
        with self._connect() as conn:
            conn.executescript(
                """
                CREATE TABLE IF NOT EXISTS runs (
                    run_id TEXT PRIMARY KEY,
                    tenant_id TEXT NOT NULL,
                    run_type TEXT NOT NULL,
                    agent_id TEXT,
                    status TEXT NOT NULL,
                    input_json TEXT NOT NULL,
                    output_json TEXT NOT NULL,
                    metadata_json TEXT NOT NULL,
                    trace_id TEXT,
                    parent_run_id TEXT,
                    started_at TEXT NOT NULL,
                    completed_at TEXT
                );
                CREATE INDEX IF NOT EXISTS idx_runs_tenant_started ON runs(tenant_id, started_at DESC);
                CREATE INDEX IF NOT EXISTS idx_runs_tenant_agent_type ON runs(tenant_id, agent_id, run_type);
                CREATE INDEX IF NOT EXISTS idx_runs_trace ON runs(trace_id);

                CREATE TABLE IF NOT EXISTS run_steps (
                    step_id TEXT PRIMARY KEY,
                    run_id TEXT NOT NULL,
                    step_type TEXT NOT NULL,
                    status TEXT NOT NULL,
                    detail_json TEXT NOT NULL,
                    parent_step_id TEXT,
                    created_at TEXT NOT NULL,
                    FOREIGN KEY(run_id) REFERENCES runs(run_id)
                );
                CREATE INDEX IF NOT EXISTS idx_steps_run_id ON run_steps(run_id);
                """
            )

    @staticmethod
    def _loads(value: Any, fallback: Any) -> Any:
        if not value:
            return fallback
        try:
            return json.loads(value)
        except Exception:
            return fallback

    @staticmethod
    def _dumps(value: Any) -> str:
        return json.dumps(value if value is not None else {}, ensure_ascii=True, separators=(",", ":"))

    @classmethod
    def _row_to_run(cls, row: sqlite3.Row) -> dict[str, Any]:
        run = {
            "run_id": row["run_id"],
            "tenant_id": row["tenant_id"],
            "run_type": row["run_type"],
            "agent_id": row["agent_id"],
            "status": row["status"],
            "input": cls._loads(row["input_json"], {}),
            "output": cls._loads(row["output_json"], {}),
            "metadata": cls._loads(row["metadata_json"], {}),
            "trace_id": row["trace_id"],
            "parent_run_id": row["parent_run_id"],
            "started_at": row["started_at"],
            "completed_at": row["completed_at"],
        }
        if run.get("agent_id") in (None, ""):
            meta = run.get("metadata") or {}
            if isinstance(meta, dict) and meta.get("agent_id") not in (None, ""):
                run["agent_id"] = str(meta.get("agent_id"))
        return run

    @classmethod
    def _row_to_step(cls, row: sqlite3.Row) -> dict[str, Any]:
        return {
            "step_id": row["step_id"],
            "run_id": row["run_id"],
            "step_type": row["step_type"],
            "status": row["status"],
            "detail": cls._loads(row["detail_json"], {}),
            "parent_step_id": row["parent_step_id"],
            "created_at": row["created_at"],
        }

    def create_run(
        self,
        *,
        tenant_id: str,
        run_type: str,
        agent_id: Optional[str] = None,
        status: str = "running",
        input_payload: Optional[dict[str, Any]] = None,
        metadata: Optional[dict[str, Any]] = None,
        trace_id: Optional[str] = None,
        parent_run_id: Optional[str] = None,
    ) -> dict[str, Any]:
        run_id = str(uuid4())
        now = _utc_now_iso()
        with self._lock, self._connect() as conn:
            conn.execute(
                """
                INSERT INTO runs(run_id, tenant_id, run_type, agent_id, status, input_json, output_json, metadata_json, trace_id, parent_run_id, started_at, completed_at)
                VALUES(?,?,?,?,?,?,?,?,?,?,?,?)
                """,
                (
                    run_id,
                    tenant_id,
                    run_type,
                    str(agent_id) if agent_id not in (None, "") else None,
                    status,
                    self._dumps(input_payload or {}),
                    self._dumps({}),
                    self._dumps(metadata or {}),
                    trace_id,
                    parent_run_id,
                    now,
                    None,
                ),
            )
            row = conn.execute("SELECT * FROM runs WHERE run_id = ?", (run_id,)).fetchone()
            return self._row_to_run(row) if row else {}

    def add_step(
        self,
        *,
        run_id: str,
        step_type: str,
        status: str,
        detail: Optional[dict[str, Any]] = None,
        parent_step_id: Optional[str] = None,
    ) -> dict[str, Any]:
        step_id = str(uuid4())
        created_at = _utc_now_iso()
        with self._lock, self._connect() as conn:
            conn.execute(
                """
                INSERT INTO run_steps(step_id, run_id, step_type, status, detail_json, parent_step_id, created_at)
                VALUES(?,?,?,?,?,?,?)
                """,
                (step_id, run_id, step_type, status, self._dumps(detail or {}), parent_step_id, created_at),
            )
            row = conn.execute("SELECT * FROM run_steps WHERE step_id = ?", (step_id,)).fetchone()
            return self._row_to_step(row) if row else {}

    def complete_run(self, *, run_id: str, status: str = "success", output_payload: Optional[dict[str, Any]] = None) -> None:
        with self._lock, self._connect() as conn:
            conn.execute(
                "UPDATE runs SET status = ?, output_json = ?, completed_at = ? WHERE run_id = ?",
                (status, self._dumps(output_payload or {}), _utc_now_iso(), run_id),
            )

    def list_runs(
        self,
        *,
        tenant_id: str,
        run_type: Optional[str] = None,
        agent_id: Optional[str] = None,
        page: int = 1,
        page_size: int = 20,
        limit: Optional[int] = None,
    ) -> dict[str, Any]:
        where = ["tenant_id = ?"]
        values: list[Any] = [tenant_id]
        if run_type:
            where.append("run_type = ?")
            values.append(run_type)
        if agent_id:
            where.append("(agent_id = ? OR json_extract(metadata_json, '$.agent_id') = ?)")
            values.extend([str(agent_id), str(agent_id)])
        where_sql = " AND ".join(where)

        with self._connect() as conn:
            total = int(conn.execute(f"SELECT COUNT(1) FROM runs WHERE {where_sql}", tuple(values)).fetchone()[0])
            if limit is not None:
                size = max(1, min(int(limit), 200))
                rows = conn.execute(
                    f"SELECT * FROM runs WHERE {where_sql} ORDER BY started_at DESC LIMIT ?",
                    tuple(values + [size]),
                ).fetchall()
                return {"count": total, "results": [self._row_to_run(r) for r in rows], "page": 1, "page_size": size}

            page_no = max(1, int(page))
            size = max(1, min(int(page_size), 200))
            offset = (page_no - 1) * size
            rows = conn.execute(
                f"SELECT * FROM runs WHERE {where_sql} ORDER BY started_at DESC LIMIT ? OFFSET ?",
                tuple(values + [size, offset]),
            ).fetchall()
            return {"count": total, "results": [self._row_to_run(r) for r in rows], "page": page_no, "page_size": size}

    def get_run_detail(self, *, tenant_id: str, run_id: str) -> dict[str, Any]:
        with self._connect() as conn:
            row = conn.execute(
                "SELECT * FROM runs WHERE tenant_id = ? AND run_id = ?",
                (tenant_id, run_id),
            ).fetchone()
            if not row:
                raise LookupError("run not found")
            steps = conn.execute(
                "SELECT * FROM run_steps WHERE run_id = ? ORDER BY created_at ASC",
                (run_id,),
            ).fetchall()
            return {"run": self._row_to_run(row), "run_steps": [self._row_to_step(s) for s in steps]}

    def reset_for_test(self) -> None:
        with self._lock, self._connect() as conn:
            conn.execute("DELETE FROM run_steps")
            conn.execute("DELETE FROM runs")


_RUNS_STORE: RunsStore | None = None


class PostgresRunsStore:
    """PostgreSQL-backed runs/run_steps store."""

    def __init__(self, dsn: str) -> None:
        self._dsn = dsn
        self._lock = Lock()
        self._init_db()

    def _connect(self):
        import psycopg

        return psycopg.connect(self._dsn)

    def _init_db(self) -> None:
        with self._connect() as conn:
            with conn.cursor() as cur:
                cur.execute(
                    """
                    CREATE TABLE IF NOT EXISTS runtime_runs (
                        run_id TEXT PRIMARY KEY,
                        tenant_id TEXT NOT NULL,
                        run_type TEXT NOT NULL,
                        agent_id TEXT,
                        status TEXT NOT NULL,
                        input_json JSONB NOT NULL DEFAULT '{}'::jsonb,
                        output_json JSONB NOT NULL DEFAULT '{}'::jsonb,
                        metadata_json JSONB NOT NULL DEFAULT '{}'::jsonb,
                        trace_id TEXT,
                        parent_run_id TEXT,
                        started_at TIMESTAMPTZ NOT NULL,
                        completed_at TIMESTAMPTZ
                    );
                    CREATE INDEX IF NOT EXISTS idx_runtime_runs_tenant_started ON runtime_runs(tenant_id, started_at DESC);
                    CREATE INDEX IF NOT EXISTS idx_runtime_runs_tenant_agent_type ON runtime_runs(tenant_id, agent_id, run_type);
                    CREATE INDEX IF NOT EXISTS idx_runtime_runs_trace ON runtime_runs(trace_id);

                    CREATE TABLE IF NOT EXISTS runtime_run_steps (
                        step_id TEXT PRIMARY KEY,
                        run_id TEXT NOT NULL REFERENCES runtime_runs(run_id),
                        step_type TEXT NOT NULL,
                        status TEXT NOT NULL,
                        detail_json JSONB NOT NULL DEFAULT '{}'::jsonb,
                        parent_step_id TEXT,
                        created_at TIMESTAMPTZ NOT NULL
                    );
                    CREATE INDEX IF NOT EXISTS idx_runtime_run_steps_run_id ON runtime_run_steps(run_id);
                    """
                )
            conn.commit()

    @staticmethod
    def _parse_json(value: Any) -> Any:
        if value is None:
            return {}
        if isinstance(value, (dict, list)):
            return value
        if isinstance(value, str):
            try:
                return json.loads(value)
            except Exception:
                return {}
        return {}

    @classmethod
    def _row_to_run(cls, row: dict[str, Any]) -> dict[str, Any]:
        run = {
            "run_id": row["run_id"],
            "tenant_id": row["tenant_id"],
            "run_type": row["run_type"],
            "agent_id": row.get("agent_id"),
            "status": row["status"],
            "input": cls._parse_json(row.get("input_json")),
            "output": cls._parse_json(row.get("output_json")),
            "metadata": cls._parse_json(row.get("metadata_json")),
            "trace_id": row.get("trace_id"),
            "parent_run_id": row.get("parent_run_id"),
            "started_at": row["started_at"].isoformat() if row.get("started_at") else None,
            "completed_at": row["completed_at"].isoformat() if row.get("completed_at") else None,
        }
        if run.get("agent_id") in (None, ""):
            meta = run.get("metadata") or {}
            if isinstance(meta, dict) and meta.get("agent_id") not in (None, ""):
                run["agent_id"] = str(meta.get("agent_id"))
        return run

    @classmethod
    def _row_to_step(cls, row: dict[str, Any]) -> dict[str, Any]:
        return {
            "step_id": row["step_id"],
            "run_id": row["run_id"],
            "step_type": row["step_type"],
            "status": row["status"],
            "detail": cls._parse_json(row.get("detail_json")),
            "parent_step_id": row.get("parent_step_id"),
            "created_at": row["created_at"].isoformat() if row.get("created_at") else None,
        }

    def create_run(
        self,
        *,
        tenant_id: str,
        run_type: str,
        agent_id: Optional[str] = None,
        status: str = "running",
        input_payload: Optional[dict[str, Any]] = None,
        metadata: Optional[dict[str, Any]] = None,
        trace_id: Optional[str] = None,
        parent_run_id: Optional[str] = None,
    ) -> dict[str, Any]:
        run_id = str(uuid4())
        now = datetime.now(timezone.utc)
        with self._lock, self._connect() as conn:
            with conn.cursor(row_factory=dict_row) as cur:
                cur.execute(
                    """
                    INSERT INTO runtime_runs(
                      run_id, tenant_id, run_type, agent_id, status, input_json, output_json, metadata_json, trace_id, parent_run_id, started_at, completed_at
                    ) VALUES (%s,%s,%s,%s,%s,%s::jsonb,%s::jsonb,%s::jsonb,%s,%s,%s,%s)
                    """,
                    (
                        run_id,
                        tenant_id,
                        run_type,
                        str(agent_id) if agent_id not in (None, "") else None,
                        status,
                        json.dumps(input_payload or {}, ensure_ascii=True),
                        json.dumps({}, ensure_ascii=True),
                        json.dumps(metadata or {}, ensure_ascii=True),
                        trace_id,
                        parent_run_id,
                        now,
                        None,
                    ),
                )
                cur.execute("SELECT * FROM runtime_runs WHERE run_id = %s", (run_id,))
                row = cur.fetchone()
            conn.commit()
        return self._row_to_run(row) if row else {}

    def add_step(
        self,
        *,
        run_id: str,
        step_type: str,
        status: str,
        detail: Optional[dict[str, Any]] = None,
        parent_step_id: Optional[str] = None,
    ) -> dict[str, Any]:
        step_id = str(uuid4())
        now = datetime.now(timezone.utc)
        with self._lock, self._connect() as conn:
            with conn.cursor(row_factory=dict_row) as cur:
                cur.execute(
                    """
                    INSERT INTO runtime_run_steps(
                      step_id, run_id, step_type, status, detail_json, parent_step_id, created_at
                    ) VALUES (%s,%s,%s,%s,%s::jsonb,%s,%s)
                    """,
                    (
                        step_id,
                        run_id,
                        step_type,
                        status,
                        json.dumps(detail or {}, ensure_ascii=True),
                        parent_step_id,
                        now,
                    ),
                )
                cur.execute("SELECT * FROM runtime_run_steps WHERE step_id = %s", (step_id,))
                row = cur.fetchone()
            conn.commit()
        return self._row_to_step(row) if row else {}

    def complete_run(self, *, run_id: str, status: str = "success", output_payload: Optional[dict[str, Any]] = None) -> None:
        with self._lock, self._connect() as conn:
            with conn.cursor() as cur:
                cur.execute(
                    "UPDATE runtime_runs SET status = %s, output_json = %s::jsonb, completed_at = %s WHERE run_id = %s",
                    (status, json.dumps(output_payload or {}, ensure_ascii=True), datetime.now(timezone.utc), run_id),
                )
            conn.commit()

    def list_runs(
        self,
        *,
        tenant_id: str,
        run_type: Optional[str] = None,
        agent_id: Optional[str] = None,
        page: int = 1,
        page_size: int = 20,
        limit: Optional[int] = None,
    ) -> dict[str, Any]:
        where = ["tenant_id = %s"]
        values: list[Any] = [tenant_id]
        if run_type:
            where.append("run_type = %s")
            values.append(run_type)
        if agent_id:
            where.append("(agent_id = %s OR metadata_json ->> 'agent_id' = %s)")
            values.extend([str(agent_id), str(agent_id)])
        where_sql = " AND ".join(where)

        with self._connect() as conn:
            with conn.cursor(row_factory=dict_row) as cur:
                cur.execute(f"SELECT COUNT(1) AS cnt FROM runtime_runs WHERE {where_sql}", tuple(values))
                total = int(cur.fetchone()["cnt"])

                if limit is not None:
                    size = max(1, min(int(limit), 200))
                    cur.execute(
                        f"SELECT * FROM runtime_runs WHERE {where_sql} ORDER BY started_at DESC LIMIT %s",
                        tuple(values + [size]),
                    )
                    rows = cur.fetchall()
                    return {"count": total, "results": [self._row_to_run(r) for r in rows], "page": 1, "page_size": size}

                page_no = max(1, int(page))
                size = max(1, min(int(page_size), 200))
                offset = (page_no - 1) * size
                cur.execute(
                    f"SELECT * FROM runtime_runs WHERE {where_sql} ORDER BY started_at DESC LIMIT %s OFFSET %s",
                    tuple(values + [size, offset]),
                )
                rows = cur.fetchall()
                return {"count": total, "results": [self._row_to_run(r) for r in rows], "page": page_no, "page_size": size}

    def get_run_detail(self, *, tenant_id: str, run_id: str) -> dict[str, Any]:
        with self._connect() as conn:
            with conn.cursor(row_factory=dict_row) as cur:
                cur.execute("SELECT * FROM runtime_runs WHERE tenant_id = %s AND run_id = %s", (tenant_id, run_id))
                run = cur.fetchone()
                if not run:
                    raise LookupError("run not found")
                cur.execute("SELECT * FROM runtime_run_steps WHERE run_id = %s ORDER BY created_at ASC", (run_id,))
                steps = cur.fetchall()
                return {"run": self._row_to_run(run), "run_steps": [self._row_to_step(s) for s in steps]}

    def reset_for_test(self) -> None:
        with self._lock, self._connect() as conn:
            with conn.cursor() as cur:
                cur.execute("DELETE FROM runtime_run_steps")
                cur.execute("DELETE FROM runtime_runs")
            conn.commit()


def _build_store() -> RunsStore:
    backend = os.environ.get("RUNTIME_RUNS_BACKEND", "sqlite").strip().lower()
    if backend == "postgres":
        try:
            from psycopg.rows import dict_row  # type: ignore
        except Exception as exc:
            raise RuntimeError("RUNTIME_RUNS_BACKEND=postgres requires psycopg") from exc
        globals()["dict_row"] = dict_row
        dsn = os.environ.get("RUNTIME_RUNS_PG_DSN")
        if not dsn:
            host = os.environ.get("RUNTIME_RUNS_PG_HOST", "127.0.0.1")
            port = os.environ.get("RUNTIME_RUNS_PG_PORT", "5432")
            db = os.environ.get("RUNTIME_RUNS_PG_DATABASE", "fipai")
            user = os.environ.get("RUNTIME_RUNS_PG_USER", "fipai")
            password = os.environ.get("RUNTIME_RUNS_PG_PASSWORD", "fipai")
            sslmode = os.environ.get("RUNTIME_RUNS_PG_SSLMODE", "disable")
            dsn = f"host={host} port={port} dbname={db} user={user} password={password} sslmode={sslmode}"
        return PostgresRunsStore(dsn=dsn)
    if backend == "memory":
        return InMemoryRunsStore()
    db_path = os.environ.get("RUNTIME_RUNS_SQLITE_PATH", "/tmp/platform-runtime-runs.db")
    return SqliteRunsStore(db_path=db_path)


def get_runs_store() -> RunsStore:
    global _RUNS_STORE
    if _RUNS_STORE is None:
        _RUNS_STORE = _build_store()
    return _RUNS_STORE
