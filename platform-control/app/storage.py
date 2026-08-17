from __future__ import annotations

import json
import sqlite3
import threading
from pathlib import Path
from typing import Any


class SQLiteControlStorage:
    def __init__(self, db_path: str):
        self._db_path = Path(db_path)
        self._db_path.parent.mkdir(parents=True, exist_ok=True)
        self._conn = sqlite3.connect(str(self._db_path), check_same_thread=False)
        self._conn.row_factory = sqlite3.Row
        self._lock = threading.Lock()
        self._init_schema()

    def _init_schema(self) -> None:
        with self._lock:
            cur = self._conn.cursor()
            cur.execute(
                """
                CREATE TABLE IF NOT EXISTS agent_specs (
                    tenant_id TEXT NOT NULL,
                    agent_id TEXT NOT NULL,
                    lifecycle TEXT NOT NULL,
                    current_version TEXT NOT NULL,
                    draft_json TEXT NOT NULL,
                    validated INTEGER NOT NULL,
                    published_json TEXT,
                    history_json TEXT NOT NULL,
                    updated_at TEXT NOT NULL,
                    PRIMARY KEY (tenant_id, agent_id)
                )
                """
            )
            cur.execute(
                """
                CREATE TABLE IF NOT EXISTS control_audit_events (
                    event_id TEXT PRIMARY KEY,
                    timestamp TEXT NOT NULL,
                    tenant_id TEXT NOT NULL,
                    agent_id TEXT,
                    action TEXT NOT NULL,
                    actor TEXT NOT NULL,
                    details_json TEXT NOT NULL
                )
                """
            )
            cur.execute(
                "CREATE INDEX IF NOT EXISTS idx_control_audit_tenant_ts ON control_audit_events(tenant_id, timestamp DESC)"
            )
            cur.execute(
                "PRAGMA journal_mode=WAL"
            )
            self._conn.commit()

    @staticmethod
    def _loads(payload: str | None, default: Any) -> Any:
        if not payload:
            return default
        try:
            return json.loads(payload)
        except Exception:
            return default

    @staticmethod
    def _dumps(payload: Any) -> str:
        normalized = payload if payload is not None else {}
        return json.dumps(normalized, ensure_ascii=False, separators=(",", ":"))

    def get_agent_spec(self, tenant_id: str, agent_id: str) -> dict[str, Any] | None:
        with self._lock:
            row = self._conn.execute(
                "SELECT * FROM agent_specs WHERE tenant_id=? AND agent_id=?",
                (tenant_id, agent_id),
            ).fetchone()
        if not row:
            return None
        return {
            "tenant_id": row["tenant_id"],
            "agent_id": row["agent_id"],
            "lifecycle": row["lifecycle"],
            "current_version": row["current_version"],
            "draft": self._loads(row["draft_json"], {}),
            "validated": bool(row["validated"]),
            "published": self._loads(row["published_json"], None),
            "history": self._loads(row["history_json"], []),
        }

    def upsert_agent_spec(self, payload: dict[str, Any], updated_at: str) -> None:
        with self._lock:
            self._conn.execute(
                """
                INSERT INTO agent_specs(
                    tenant_id, agent_id, lifecycle, current_version, draft_json, validated,
                    published_json, history_json, updated_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT(tenant_id, agent_id) DO UPDATE SET
                    lifecycle=excluded.lifecycle,
                    current_version=excluded.current_version,
                    draft_json=excluded.draft_json,
                    validated=excluded.validated,
                    published_json=excluded.published_json,
                    history_json=excluded.history_json,
                    updated_at=excluded.updated_at
                """,
                (
                    str(payload.get("tenant_id") or ""),
                    str(payload.get("agent_id") or ""),
                    str(payload.get("lifecycle") or "draft"),
                    str(payload.get("current_version") or "v0"),
                    self._dumps(payload.get("draft") or {}),
                    1 if payload.get("validated") else 0,
                    self._dumps(payload.get("published")) if payload.get("published") is not None else None,
                    self._dumps(payload.get("history") or []),
                    updated_at,
                ),
            )
            self._conn.commit()

    def append_audit_event(
        self,
        *,
        event_id: str,
        timestamp: str,
        tenant_id: str,
        agent_id: str | None,
        action: str,
        actor: str,
        details: dict[str, Any] | None = None,
    ) -> None:
        with self._lock:
            self._conn.execute(
                """
                INSERT OR REPLACE INTO control_audit_events(
                    event_id, timestamp, tenant_id, agent_id, action, actor, details_json
                ) VALUES (?, ?, ?, ?, ?, ?, ?)
                """,
                (
                    event_id,
                    timestamp,
                    tenant_id,
                    agent_id,
                    action,
                    actor,
                    self._dumps(details or {}),
                ),
            )
            self._conn.commit()

    def query_audit_events(
        self,
        *,
        tenant_id: str,
        agent_id: str | None = None,
        action: str | None = None,
        actor: str | None = None,
        from_time: str | None = None,
        to_time: str | None = None,
    ) -> list[dict[str, Any]]:
        clauses = ["tenant_id = ?"]
        params: list[Any] = [tenant_id]
        if agent_id:
            clauses.append("agent_id = ?")
            params.append(agent_id)
        if action:
            clauses.append("action = ?")
            params.append(action)
        if actor:
            clauses.append("actor = ?")
            params.append(actor)
        if from_time:
            clauses.append("timestamp >= ?")
            params.append(from_time)
        if to_time:
            clauses.append("timestamp <= ?")
            params.append(to_time)
        where_sql = " AND ".join(clauses)
        with self._lock:
            rows = self._conn.execute(
                f"""
                SELECT event_id, timestamp, tenant_id, agent_id, action, actor, details_json
                FROM control_audit_events
                WHERE {where_sql}
                ORDER BY timestamp DESC
                """,
                tuple(params),
            ).fetchall()
        return [
            {
                "event_id": row["event_id"],
                "timestamp": row["timestamp"],
                "tenant_id": row["tenant_id"],
                "agent_id": row["agent_id"],
                "action": row["action"],
                "actor": row["actor"],
                "details": self._loads(row["details_json"], {}),
            }
            for row in rows
        ]
