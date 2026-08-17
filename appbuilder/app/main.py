from __future__ import annotations

import json
import os
import sqlite3
from datetime import datetime, timezone
from contextlib import asynccontextmanager
from typing import Any, Optional

from fastapi import FastAPI, Header, HTTPException, Query
from pydantic import BaseModel, Field

try:
    import psycopg
    from psycopg.rows import dict_row
except Exception:  # pragma: no cover - optional dependency for local sqlite mode
    psycopg = None
    dict_row = None

@asynccontextmanager
async def _app_lifespan(_: FastAPI):
    _init_db()
    yield


app = FastAPI(
    title="AgenticOrcha AppBuilder",
    version="0.2.0",
    description="AppBuilder domain for agent/skill/resource/workflow/trigger configuration APIs.",
    lifespan=_app_lifespan,
)

DB_PATH = os.environ.get("APPBUILDER_DB_PATH", "/tmp/aocha_appbuilder.db")
DATABASE_URL = os.environ.get("APPBUILDER_DATABASE_URL", "").strip()
USE_POSTGRES = DATABASE_URL.startswith("postgresql://") or DATABASE_URL.startswith("postgres://")
_RUNTIME_DEFAULTS: dict[str, dict[str, Any]] = {
    "scheduler": {"enabled": True, "max_concurrency": 10},
    "memory": {"short_term_ttl_seconds": 7200, "long_term_enabled": True},
    "collaboration": {"max_depth": 3, "handoff_enabled": True},
    "release": {"gray_enabled": True, "default_ratio": 10},
    "optimization": {"ab_test_enabled": False, "human_review_enabled": True},
    "resources": {"max_tokens_per_run": 16000, "max_runs_per_minute": 120},
}
_RUNTIME_SCHEMA_VERSION = "2026-06-19"
_RUNTIME_SCHEMAS: dict[str, dict[str, Any]] = {
    "scheduler": {
        "required": ["rules"],
        "properties": {"rules": "array"},
    },
    "memory": {
        "required": ["memories"],
        "properties": {"memories": "array"},
    },
    "collaboration": {
        "required": ["workflows"],
        "properties": {"workflows": "array"},
    },
    "release": {
        "required": ["versions"],
        "properties": {"versions": "array"},
    },
    "optimization": {
        "required": ["feedback", "optimizations"],
        "properties": {"feedback": "array", "optimizations": "array"},
    },
    "resources": {
        "required": ["budgets", "permissions", "auditLogs"],
        "properties": {"budgets": "array", "permissions": "array", "auditLogs": "array"},
    },
}


class AgentCreateRequest(BaseModel):
    name: str
    agent_type: str = "assistant"
    description: str = ""
    status: str = "idle"
    is_active: bool = True
    capabilities: list[str] = Field(default_factory=list)
    skills: list[dict[str, Any]] = Field(default_factory=list)
    workflows: list[dict[str, Any]] = Field(default_factory=list)
    expertise: dict[str, Any] = Field(default_factory=dict)
    config: dict[str, Any] = Field(default_factory=dict)
    location: dict[str, Any] = Field(default_factory=dict)
    availability: dict[str, Any] = Field(default_factory=dict)


class AgentUpdateRequest(BaseModel):
    name: Optional[str] = None
    agent_type: Optional[str] = None
    description: Optional[str] = None
    status: Optional[str] = None
    is_active: Optional[bool] = None
    capabilities: Optional[list[str]] = None
    skills: Optional[list[dict[str, Any]]] = None
    workflows: Optional[list[dict[str, Any]]] = None
    expertise: Optional[dict[str, Any]] = None
    config: Optional[dict[str, Any]] = None
    location: Optional[dict[str, Any]] = None
    availability: Optional[dict[str, Any]] = None


class WorkflowRequest(BaseModel):
    name: str
    description: str = ""
    graph_data: dict[str, Any] = Field(default_factory=dict)
    is_active: bool = True
    version: str = "v1"


class TriggerRequest(BaseModel):
    name: str
    trigger_type: str = "webhook"
    cron_expr: str = ""
    webhook_path: str = ""
    event_source: str = ""
    agent_id: Optional[int] = None
    workflow_id: Optional[int] = None
    enabled: bool = True
    config: dict[str, Any] = Field(default_factory=dict)


class PromptConfigRequest(BaseModel):
    agent_id: Optional[int] = None
    system_prompt: str = ""
    user_prompt_template: str = ""
    config: dict[str, Any] = Field(default_factory=dict)


def _utc_now() -> str:
    return datetime.now(timezone.utc).isoformat()


def _connect() -> sqlite3.Connection:
    if USE_POSTGRES:
        if psycopg is None:
            raise RuntimeError("psycopg is required when APPBUILDER_DATABASE_URL is set")
        return psycopg.connect(DATABASE_URL, autocommit=False, row_factory=dict_row)
    conn = sqlite3.connect(DB_PATH, check_same_thread=False)
    conn.row_factory = sqlite3.Row
    return conn


def _sql(query: str) -> str:
    if USE_POSTGRES:
        return query.replace("?", "%s")
    return query


def _parse_json(value: Any, default: Any) -> Any:
    if value is None:
        return default
    if isinstance(value, (dict, list)):
        return value
    try:
        return json.loads(value)
    except Exception:
        return default


def _tenant_scope(x_tenant_id: str, tenant_id: Optional[str]) -> str:
    resolved = (x_tenant_id or tenant_id or "").strip()
    if not resolved:
        raise HTTPException(status_code=400, detail="X-Tenant-Id header is required")
    return resolved


def _runtime_type_ok(value: Any, expected: str) -> bool:
    if expected == "array":
        return isinstance(value, list)
    if expected == "object":
        return isinstance(value, dict)
    if expected == "boolean":
        return isinstance(value, bool)
    if expected == "number":
        return isinstance(value, (int, float))
    if expected == "string":
        return isinstance(value, str)
    return True


def _validate_runtime_payload(module_name: str, payload: Any) -> tuple[dict[str, Any], list[str]]:
    if not isinstance(payload, dict):
        return {}, ["payload must be an object"]

    schema = _RUNTIME_SCHEMAS.get(module_name, {})
    errors: list[str] = []
    required = schema.get("required") if isinstance(schema.get("required"), list) else []
    prop_types = schema.get("properties") if isinstance(schema.get("properties"), dict) else {}

    for key in required:
        if key not in payload:
            errors.append(f"{key} is required")

    for key, expected in prop_types.items():
        if key in payload and isinstance(expected, str) and not _runtime_type_ok(payload[key], expected):
            errors.append(f"{key} must be {expected}")

    normalized = dict(payload)
    defaults = _RUNTIME_DEFAULTS.get(module_name, {})
    for key, value in defaults.items():
        normalized.setdefault(key, value)
    return normalized, errors


def _agent_row_to_dict(row: sqlite3.Row) -> dict[str, Any]:
    return {
        "id": row["id"],
        "tenant_id": row["tenant_id"],
        "name": row["name"],
        "agent_type": row["agent_type"],
        "description": row["description"] or "",
        "status": row["status"] or "idle",
        "is_active": bool(row["is_active"]),
        "capabilities": _parse_json(row["capabilities"], []),
        "skills": _parse_json(row["skills"], []),
        "workflows": _parse_json(row["workflows"], []),
        "expertise": _parse_json(row["expertise"], {}),
        "config": _parse_json(row["config"], {}),
        "location": _parse_json(row["location"], {}),
        "availability": _parse_json(row["availability"], {}),
        "created_at": row["created_at"],
        "updated_at": row["updated_at"],
    }


def _workflow_row_to_dict(row: sqlite3.Row) -> dict[str, Any]:
    return {
        "id": row["id"],
        "tenant_id": row["tenant_id"],
        "name": row["name"],
        "description": row["description"] or "",
        "graph_data": _parse_json(row["graph_data"], {}),
        "is_active": bool(row["is_active"]),
        "version": row["version"] or "v1",
        "created_at": row["created_at"],
        "updated_at": row["updated_at"],
    }


def _trigger_row_to_dict(row: sqlite3.Row) -> dict[str, Any]:
    return {
        "id": row["id"],
        "tenant_id": row["tenant_id"],
        "name": row["name"],
        "trigger_type": row["trigger_type"],
        "cron_expr": row["cron_expr"] or "",
        "webhook_path": row["webhook_path"] or "",
        "event_source": row["event_source"] or "",
        "agent_id": row["agent_id"],
        "workflow_id": row["workflow_id"],
        "enabled": bool(row["enabled"]),
        "config": _parse_json(row["config"], {}),
        "created_at": row["created_at"],
        "updated_at": row["updated_at"],
    }


def _init_db() -> None:
    if not USE_POSTGRES:
        os.makedirs(os.path.dirname(DB_PATH), exist_ok=True)
    with _connect() as conn:
        if USE_POSTGRES:
            conn.execute(
                """
                CREATE TABLE IF NOT EXISTS agents (
                    id BIGSERIAL PRIMARY KEY,
                    tenant_id TEXT NOT NULL,
                    name TEXT NOT NULL,
                    agent_type TEXT NOT NULL,
                    description TEXT DEFAULT '',
                    status TEXT DEFAULT 'idle',
                    is_active BOOLEAN NOT NULL DEFAULT TRUE,
                    capabilities JSONB NOT NULL DEFAULT '[]'::jsonb,
                    skills JSONB NOT NULL DEFAULT '[]'::jsonb,
                    workflows JSONB NOT NULL DEFAULT '[]'::jsonb,
                    expertise JSONB NOT NULL DEFAULT '{}'::jsonb,
                    config JSONB NOT NULL DEFAULT '{}'::jsonb,
                    location JSONB NOT NULL DEFAULT '{}'::jsonb,
                    availability JSONB NOT NULL DEFAULT '{}'::jsonb,
                    created_at TIMESTAMPTZ NOT NULL,
                    updated_at TIMESTAMPTZ NOT NULL
                )
                """
            )
            conn.execute(
                """
                CREATE TABLE IF NOT EXISTS workflows (
                    id BIGSERIAL PRIMARY KEY,
                    tenant_id TEXT NOT NULL,
                    name TEXT NOT NULL,
                    description TEXT DEFAULT '',
                    graph_data JSONB NOT NULL DEFAULT '{}'::jsonb,
                    is_active BOOLEAN NOT NULL DEFAULT TRUE,
                    version TEXT DEFAULT 'v1',
                    created_at TIMESTAMPTZ NOT NULL,
                    updated_at TIMESTAMPTZ NOT NULL
                )
                """
            )
            conn.execute(
                """
                CREATE TABLE IF NOT EXISTS triggers (
                    id BIGSERIAL PRIMARY KEY,
                    tenant_id TEXT NOT NULL,
                    name TEXT NOT NULL,
                    trigger_type TEXT NOT NULL,
                    cron_expr TEXT DEFAULT '',
                    webhook_path TEXT DEFAULT '',
                    event_source TEXT DEFAULT '',
                    agent_id BIGINT,
                    workflow_id BIGINT,
                    enabled BOOLEAN NOT NULL DEFAULT TRUE,
                    config JSONB NOT NULL DEFAULT '{}'::jsonb,
                    created_at TIMESTAMPTZ NOT NULL,
                    updated_at TIMESTAMPTZ NOT NULL
                )
                """
            )
            conn.execute(
                """
                CREATE TABLE IF NOT EXISTS prompt_configs (
                    id BIGSERIAL PRIMARY KEY,
                    tenant_id TEXT NOT NULL,
                    agent_id BIGINT,
                    system_prompt TEXT DEFAULT '',
                    user_prompt_template TEXT DEFAULT '',
                    config JSONB NOT NULL DEFAULT '{}'::jsonb,
                    created_at TIMESTAMPTZ NOT NULL,
                    updated_at TIMESTAMPTZ NOT NULL,
                    UNIQUE(tenant_id, agent_id)
                )
                """
            )
            conn.execute(
                """
                CREATE TABLE IF NOT EXISTS runtime_module_configs (
                    id BIGSERIAL PRIMARY KEY,
                    tenant_id TEXT NOT NULL,
                    module_name TEXT NOT NULL,
                    config JSONB NOT NULL DEFAULT '{}'::jsonb,
                    created_at TIMESTAMPTZ NOT NULL,
                    updated_at TIMESTAMPTZ NOT NULL,
                    UNIQUE(tenant_id, module_name)
                )
                """
            )
        else:
            conn.execute(
                """
                CREATE TABLE IF NOT EXISTS agents (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    tenant_id TEXT NOT NULL,
                    name TEXT NOT NULL,
                    agent_type TEXT NOT NULL,
                    description TEXT DEFAULT '',
                    status TEXT DEFAULT 'idle',
                    is_active INTEGER NOT NULL DEFAULT 1,
                    capabilities TEXT NOT NULL DEFAULT '[]',
                    skills TEXT NOT NULL DEFAULT '[]',
                    workflows TEXT NOT NULL DEFAULT '[]',
                    expertise TEXT NOT NULL DEFAULT '{}',
                    config TEXT NOT NULL DEFAULT '{}',
                    location TEXT NOT NULL DEFAULT '{}',
                    availability TEXT NOT NULL DEFAULT '{}',
                    created_at TEXT NOT NULL,
                    updated_at TEXT NOT NULL
                )
                """
            )
            conn.execute(
                """
                CREATE TABLE IF NOT EXISTS workflows (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    tenant_id TEXT NOT NULL,
                    name TEXT NOT NULL,
                    description TEXT DEFAULT '',
                    graph_data TEXT NOT NULL DEFAULT '{}',
                    is_active INTEGER NOT NULL DEFAULT 1,
                    version TEXT DEFAULT 'v1',
                    created_at TEXT NOT NULL,
                    updated_at TEXT NOT NULL
                )
                """
            )
            conn.execute(
                """
                CREATE TABLE IF NOT EXISTS triggers (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    tenant_id TEXT NOT NULL,
                    name TEXT NOT NULL,
                    trigger_type TEXT NOT NULL,
                    cron_expr TEXT DEFAULT '',
                    webhook_path TEXT DEFAULT '',
                    event_source TEXT DEFAULT '',
                    agent_id INTEGER,
                    workflow_id INTEGER,
                    enabled INTEGER NOT NULL DEFAULT 1,
                    config TEXT NOT NULL DEFAULT '{}',
                    created_at TEXT NOT NULL,
                    updated_at TEXT NOT NULL
                )
                """
            )
            conn.execute(
                """
                CREATE TABLE IF NOT EXISTS prompt_configs (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    tenant_id TEXT NOT NULL,
                    agent_id INTEGER,
                    system_prompt TEXT DEFAULT '',
                    user_prompt_template TEXT DEFAULT '',
                    config TEXT NOT NULL DEFAULT '{}',
                    created_at TEXT NOT NULL,
                    updated_at TEXT NOT NULL,
                    UNIQUE(tenant_id, agent_id)
                )
                """
            )
            conn.execute(
                """
                CREATE TABLE IF NOT EXISTS runtime_module_configs (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    tenant_id TEXT NOT NULL,
                    module_name TEXT NOT NULL,
                    config TEXT NOT NULL DEFAULT '{}',
                    created_at TEXT NOT NULL,
                    updated_at TEXT NOT NULL,
                    UNIQUE(tenant_id, module_name)
                )
                """
            )
        conn.commit()


@app.get("/health")
async def health():
    db_target = "postgresql" if USE_POSTGRES else DB_PATH
    return {"service": "appbuilder", "status": "ok", "db_target": db_target}


@app.get("/api/appbuilder/agents/")
async def agents_list(
    x_tenant_id: str = Header(default=""),
    tenant_id: Optional[str] = Query(default=None),
):
    t = _tenant_scope(x_tenant_id, tenant_id)
    with _connect() as conn:
        rows = conn.execute(
            _sql("SELECT * FROM agents WHERE tenant_id = ? ORDER BY id DESC"),
            (t,),
        ).fetchall()
    items = [_agent_row_to_dict(row) for row in rows]
    return {"tenant_id": t, "results": items, "count": len(items)}


@app.post("/api/appbuilder/agents/")
async def agents_create(
    body: AgentCreateRequest,
    x_tenant_id: str = Header(default=""),
    tenant_id: Optional[str] = Query(default=None),
):
    t = _tenant_scope(x_tenant_id, tenant_id)
    now = _utc_now()
    with _connect() as conn:
        cur = conn.execute(
            """
            INSERT INTO agents (
                tenant_id, name, agent_type, description, status, is_active, capabilities,
                skills, workflows, expertise, config, location, availability, created_at, updated_at
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            RETURNING id
            """,
            (
                t,
                body.name,
                body.agent_type,
                body.description,
                body.status,
                1 if body.is_active else 0,
                json.dumps(body.capabilities, ensure_ascii=True),
                json.dumps(body.skills, ensure_ascii=True),
                json.dumps(body.workflows, ensure_ascii=True),
                json.dumps(body.expertise, ensure_ascii=True),
                json.dumps(body.config, ensure_ascii=True),
                json.dumps(body.location, ensure_ascii=True),
                json.dumps(body.availability, ensure_ascii=True),
                now,
                now,
            ),
        )
        agent_id = int(cur.fetchone()["id"] if USE_POSTGRES else cur.fetchone()[0])
        row = conn.execute(
            _sql("SELECT * FROM agents WHERE id = ? AND tenant_id = ?"),
            (agent_id, t),
        ).fetchone()
        conn.commit()
    if row is None:
        raise HTTPException(status_code=500, detail="failed to create agent")
    return _agent_row_to_dict(row)


@app.get("/api/appbuilder/agents/{agent_id}")
@app.get("/api/appbuilder/agents/{agent_id}/")
async def agents_detail(
    agent_id: int,
    x_tenant_id: str = Header(default=""),
    tenant_id: Optional[str] = Query(default=None),
):
    t = _tenant_scope(x_tenant_id, tenant_id)
    with _connect() as conn:
        row = conn.execute(
            _sql("SELECT * FROM agents WHERE id = ? AND tenant_id = ?"),
            (agent_id, t),
        ).fetchone()
    if row is None:
        raise HTTPException(status_code=404, detail="agent not found")
    return _agent_row_to_dict(row)


@app.get("/internal/agents/{agent_id}")
async def internal_agent_detail(
    agent_id: int,
    tenant_id: str = Query(...),
):
    with _connect() as conn:
        row = conn.execute(
            "SELECT * FROM agents WHERE id = ? AND tenant_id = ?",
            (agent_id, tenant_id),
        ).fetchone()
    if row is None:
        raise HTTPException(status_code=404, detail="agent not found")
    agent = _agent_row_to_dict(row)
    return {"agent_id": agent_id, "tenant_id": tenant_id, "config": agent}


@app.put("/api/appbuilder/agents/{agent_id}/")
async def agents_update(
    agent_id: int,
    body: AgentUpdateRequest,
    x_tenant_id: str = Header(default=""),
    tenant_id: Optional[str] = Query(default=None),
):
    t = _tenant_scope(x_tenant_id, tenant_id)
    with _connect() as conn:
        row = conn.execute(
            _sql("SELECT * FROM agents WHERE id = ? AND tenant_id = ?"),
            (agent_id, t),
        ).fetchone()
        if row is None:
            raise HTTPException(status_code=404, detail="agent not found")

        current = _agent_row_to_dict(row)
        updated = {
            "name": body.name if body.name is not None else current["name"],
            "agent_type": body.agent_type if body.agent_type is not None else current["agent_type"],
            "description": body.description if body.description is not None else current["description"],
            "status": body.status if body.status is not None else current["status"],
            "is_active": body.is_active if body.is_active is not None else current["is_active"],
            "capabilities": body.capabilities if body.capabilities is not None else current["capabilities"],
            "skills": body.skills if body.skills is not None else current["skills"],
            "workflows": body.workflows if body.workflows is not None else current["workflows"],
            "expertise": body.expertise if body.expertise is not None else current["expertise"],
            "config": body.config if body.config is not None else current["config"],
            "location": body.location if body.location is not None else current["location"],
            "availability": body.availability if body.availability is not None else current["availability"],
        }
        now = _utc_now()
        conn.execute(
            _sql(
            """
            UPDATE agents
               SET name = ?, agent_type = ?, description = ?, status = ?, is_active = ?,
                   capabilities = ?, skills = ?, workflows = ?, expertise = ?, config = ?,
                   location = ?, availability = ?, updated_at = ?
             WHERE id = ? AND tenant_id = ?
            """,
            ),
            (
                updated["name"],
                updated["agent_type"],
                updated["description"],
                updated["status"],
                1 if updated["is_active"] else 0,
                json.dumps(updated["capabilities"], ensure_ascii=True),
                json.dumps(updated["skills"], ensure_ascii=True),
                json.dumps(updated["workflows"], ensure_ascii=True),
                json.dumps(updated["expertise"], ensure_ascii=True),
                json.dumps(updated["config"], ensure_ascii=True),
                json.dumps(updated["location"], ensure_ascii=True),
                json.dumps(updated["availability"], ensure_ascii=True),
                now,
                agent_id,
                t,
            ),
        )
        out = conn.execute(
            _sql("SELECT * FROM agents WHERE id = ? AND tenant_id = ?"),
            (agent_id, t),
        ).fetchone()
        conn.commit()
    if out is None:
        raise HTTPException(status_code=404, detail="agent not found")
    return _agent_row_to_dict(out)


@app.delete("/api/appbuilder/agents/{agent_id}/")
async def agents_delete(
    agent_id: int,
    x_tenant_id: str = Header(default=""),
    tenant_id: Optional[str] = Query(default=None),
):
    t = _tenant_scope(x_tenant_id, tenant_id)
    with _connect() as conn:
        cur = conn.execute(
            _sql("DELETE FROM agents WHERE id = ? AND tenant_id = ?"),
            (agent_id, t),
        )
        conn.commit()
    if cur.rowcount <= 0:
        raise HTTPException(status_code=404, detail="agent not found")
    return {"success": True}


@app.get("/api/appbuilder/skills/")
async def skills_list(x_tenant_id: str = Header(default=""), tenant_id: Optional[str] = Query(default=None)):
    t = _tenant_scope(x_tenant_id, tenant_id)
    return {"tenant_id": t, "results": [], "count": 0}


@app.get("/api/appbuilder/resources/")
async def resources_list(x_tenant_id: str = Header(default=""), tenant_id: Optional[str] = Query(default=None)):
    t = _tenant_scope(x_tenant_id, tenant_id)
    return {"tenant_id": t, "results": [], "count": 0}


@app.get("/api/appbuilder/workflows/")
async def workflows_list(x_tenant_id: str = Header(default=""), tenant_id: Optional[str] = Query(default=None)):
    t = _tenant_scope(x_tenant_id, tenant_id)
    with _connect() as conn:
        rows = conn.execute(
            _sql("SELECT * FROM workflows WHERE tenant_id = ? ORDER BY id DESC"),
            (t,),
        ).fetchall()
    items = [_workflow_row_to_dict(row) for row in rows]
    return {"tenant_id": t, "results": items, "count": len(items)}


@app.post("/api/appbuilder/workflows/")
async def workflows_create(
    body: WorkflowRequest,
    x_tenant_id: str = Header(default=""),
    tenant_id: Optional[str] = Query(default=None),
):
    t = _tenant_scope(x_tenant_id, tenant_id)
    now = _utc_now()
    with _connect() as conn:
        cur = conn.execute(
            _sql(
            """
            INSERT INTO workflows (tenant_id, name, description, graph_data, is_active, version, created_at, updated_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?)
            RETURNING id
            """,
            ),
            (
                t,
                body.name,
                body.description,
                json.dumps(body.graph_data, ensure_ascii=True),
                1 if body.is_active else 0,
                body.version,
                now,
                now,
            ),
        )
        workflow_id = int(cur.fetchone()["id"] if USE_POSTGRES else cur.fetchone()[0])
        row = conn.execute(
            _sql("SELECT * FROM workflows WHERE id = ? AND tenant_id = ?"),
            (workflow_id, t),
        ).fetchone()
        conn.commit()
    if row is None:
        raise HTTPException(status_code=500, detail="failed to create workflow")
    return _workflow_row_to_dict(row)


@app.put("/api/appbuilder/workflows/{workflow_id}/")
async def workflows_update(
    workflow_id: int,
    body: WorkflowRequest,
    x_tenant_id: str = Header(default=""),
    tenant_id: Optional[str] = Query(default=None),
):
    t = _tenant_scope(x_tenant_id, tenant_id)
    now = _utc_now()
    with _connect() as conn:
        row = conn.execute(
            _sql("SELECT id FROM workflows WHERE id = ? AND tenant_id = ?"),
            (workflow_id, t),
        ).fetchone()
        if row is None:
            raise HTTPException(status_code=404, detail="workflow not found")
        conn.execute(
            _sql(
            """
            UPDATE workflows
               SET name = ?, description = ?, graph_data = ?, is_active = ?, version = ?, updated_at = ?
             WHERE id = ? AND tenant_id = ?
            """,
            ),
            (
                body.name,
                body.description,
                json.dumps(body.graph_data, ensure_ascii=True),
                1 if body.is_active else 0,
                body.version,
                now,
                workflow_id,
                t,
            ),
        )
        out = conn.execute(
            _sql("SELECT * FROM workflows WHERE id = ? AND tenant_id = ?"),
            (workflow_id, t),
        ).fetchone()
        conn.commit()
    if out is None:
        raise HTTPException(status_code=404, detail="workflow not found")
    return _workflow_row_to_dict(out)


@app.delete("/api/appbuilder/workflows/{workflow_id}/")
async def workflows_delete(
    workflow_id: int,
    x_tenant_id: str = Header(default=""),
    tenant_id: Optional[str] = Query(default=None),
):
    t = _tenant_scope(x_tenant_id, tenant_id)
    with _connect() as conn:
        cur = conn.execute(
            _sql("DELETE FROM workflows WHERE id = ? AND tenant_id = ?"),
            (workflow_id, t),
        )
        conn.commit()
    if cur.rowcount <= 0:
        raise HTTPException(status_code=404, detail="workflow not found")
    return {"success": True}


@app.get("/api/appbuilder/triggers/")
async def triggers_list(x_tenant_id: str = Header(default=""), tenant_id: Optional[str] = Query(default=None)):
    t = _tenant_scope(x_tenant_id, tenant_id)
    with _connect() as conn:
        rows = conn.execute(
            _sql("SELECT * FROM triggers WHERE tenant_id = ? ORDER BY id DESC"),
            (t,),
        ).fetchall()
    items = [_trigger_row_to_dict(row) for row in rows]
    return {"tenant_id": t, "results": items, "count": len(items)}


@app.post("/api/appbuilder/triggers/")
async def triggers_create(
    body: TriggerRequest,
    x_tenant_id: str = Header(default=""),
    tenant_id: Optional[str] = Query(default=None),
):
    t = _tenant_scope(x_tenant_id, tenant_id)
    now = _utc_now()
    with _connect() as conn:
        cur = conn.execute(
            _sql(
            """
            INSERT INTO triggers (
                tenant_id, name, trigger_type, cron_expr, webhook_path, event_source,
                agent_id, workflow_id, enabled, config, created_at, updated_at
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            RETURNING id
            """,
            ),
            (
                t,
                body.name,
                body.trigger_type,
                body.cron_expr,
                body.webhook_path,
                body.event_source,
                body.agent_id,
                body.workflow_id,
                1 if body.enabled else 0,
                json.dumps(body.config, ensure_ascii=True),
                now,
                now,
            ),
        )
        trigger_id = int(cur.fetchone()["id"] if USE_POSTGRES else cur.fetchone()[0])
        row = conn.execute(
            _sql("SELECT * FROM triggers WHERE id = ? AND tenant_id = ?"),
            (trigger_id, t),
        ).fetchone()
        conn.commit()
    if row is None:
        raise HTTPException(status_code=500, detail="failed to create trigger")
    return _trigger_row_to_dict(row)


@app.put("/api/appbuilder/triggers/{trigger_id}/")
async def triggers_update(
    trigger_id: int,
    body: TriggerRequest,
    x_tenant_id: str = Header(default=""),
    tenant_id: Optional[str] = Query(default=None),
):
    t = _tenant_scope(x_tenant_id, tenant_id)
    now = _utc_now()
    with _connect() as conn:
        row = conn.execute(
            _sql("SELECT id FROM triggers WHERE id = ? AND tenant_id = ?"),
            (trigger_id, t),
        ).fetchone()
        if row is None:
            raise HTTPException(status_code=404, detail="trigger not found")
        conn.execute(
            _sql(
            """
            UPDATE triggers
               SET name = ?, trigger_type = ?, cron_expr = ?, webhook_path = ?, event_source = ?,
                   agent_id = ?, workflow_id = ?, enabled = ?, config = ?, updated_at = ?
             WHERE id = ? AND tenant_id = ?
            """,
            ),
            (
                body.name,
                body.trigger_type,
                body.cron_expr,
                body.webhook_path,
                body.event_source,
                body.agent_id,
                body.workflow_id,
                1 if body.enabled else 0,
                json.dumps(body.config, ensure_ascii=True),
                now,
                trigger_id,
                t,
            ),
        )
        out = conn.execute(
            _sql("SELECT * FROM triggers WHERE id = ? AND tenant_id = ?"),
            (trigger_id, t),
        ).fetchone()
        conn.commit()
    if out is None:
        raise HTTPException(status_code=404, detail="trigger not found")
    return _trigger_row_to_dict(out)


@app.delete("/api/appbuilder/triggers/{trigger_id}/")
async def triggers_delete(
    trigger_id: int,
    x_tenant_id: str = Header(default=""),
    tenant_id: Optional[str] = Query(default=None),
):
    t = _tenant_scope(x_tenant_id, tenant_id)
    with _connect() as conn:
        cur = conn.execute(
            _sql("DELETE FROM triggers WHERE id = ? AND tenant_id = ?"),
            (trigger_id, t),
        )
        conn.commit()
    if cur.rowcount <= 0:
        raise HTTPException(status_code=404, detail="trigger not found")
    return {"success": True}


@app.get("/api/appbuilder/prompts/config/")
async def prompts_config_get(
    agent_id: Optional[int] = Query(default=None),
    x_tenant_id: str = Header(default=""),
    tenant_id: Optional[str] = Query(default=None),
):
    t = _tenant_scope(x_tenant_id, tenant_id)
    with _connect() as conn:
        row = conn.execute(
            _sql(
            """
            SELECT * FROM prompt_configs
             WHERE tenant_id = ? AND ((agent_id IS NULL AND ? IS NULL) OR agent_id = ?)
            """,
            ),
            (t, agent_id, agent_id),
        ).fetchone()
    if row is None:
        return {"tenant_id": t, "agent_id": agent_id, "system_prompt": "", "user_prompt_template": "", "config": {}}
    return {
        "tenant_id": t,
        "agent_id": row["agent_id"],
        "system_prompt": row["system_prompt"] or "",
        "user_prompt_template": row["user_prompt_template"] or "",
        "config": _parse_json(row["config"], {}),
        "created_at": row["created_at"],
        "updated_at": row["updated_at"],
    }


@app.post("/api/appbuilder/prompts/config/")
async def prompts_config_post(
    body: PromptConfigRequest,
    x_tenant_id: str = Header(default=""),
    tenant_id: Optional[str] = Query(default=None),
):
    t = _tenant_scope(x_tenant_id, tenant_id)
    now = _utc_now()
    with _connect() as conn:
        conn.execute(
            _sql(
            """
            INSERT INTO prompt_configs (tenant_id, agent_id, system_prompt, user_prompt_template, config, created_at, updated_at)
            VALUES (?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT(tenant_id, agent_id) DO UPDATE SET
                system_prompt = excluded.system_prompt,
                user_prompt_template = excluded.user_prompt_template,
                config = excluded.config,
                updated_at = excluded.updated_at
            """,
            ),
            (
                t,
                body.agent_id,
                body.system_prompt,
                body.user_prompt_template,
                json.dumps(body.config, ensure_ascii=True),
                now,
                now,
            ),
        )
        row = conn.execute(
            _sql(
            """
            SELECT * FROM prompt_configs
             WHERE tenant_id = ? AND ((agent_id IS NULL AND ? IS NULL) OR agent_id = ?)
            """,
            ),
            (t, body.agent_id, body.agent_id),
        ).fetchone()
        conn.commit()
    if row is None:
        raise HTTPException(status_code=500, detail="failed to save prompt config")
    return {
        "tenant_id": t,
        "agent_id": row["agent_id"],
        "system_prompt": row["system_prompt"] or "",
        "user_prompt_template": row["user_prompt_template"] or "",
        "config": _parse_json(row["config"], {}),
        "created_at": row["created_at"],
        "updated_at": row["updated_at"],
    }


@app.get("/api/appbuilder/runtime/{module_name}/")
async def runtime_module_get(
    module_name: str,
    x_tenant_id: str = Header(default=""),
    tenant_id: Optional[str] = Query(default=None),
):
    if module_name not in _RUNTIME_DEFAULTS:
        raise HTTPException(status_code=404, detail="module not found")
    t = _tenant_scope(x_tenant_id, tenant_id)
    with _connect() as conn:
        row = conn.execute(
            _sql("SELECT * FROM runtime_module_configs WHERE tenant_id = ? AND module_name = ?"),
            (t, module_name),
        ).fetchone()
    if row is None:
        return {
            "tenant_id": t,
            "module_name": module_name,
            "config": _RUNTIME_DEFAULTS[module_name],
            "source": "default",
            "schema_version": _RUNTIME_SCHEMA_VERSION,
            "schema": _RUNTIME_SCHEMAS.get(module_name, {}),
            "validation_errors": [],
        }
    return {
        "tenant_id": t,
        "module_name": module_name,
        "config": _parse_json(row["config"], _RUNTIME_DEFAULTS[module_name]),
        "source": "tenant_override",
        "schema_version": _RUNTIME_SCHEMA_VERSION,
        "schema": _RUNTIME_SCHEMAS.get(module_name, {}),
        "validation_errors": [],
        "created_at": row["created_at"],
        "updated_at": row["updated_at"],
    }


@app.put("/api/appbuilder/runtime/{module_name}/")
async def runtime_module_put(
    module_name: str,
    body: dict[str, Any],
    x_tenant_id: str = Header(default=""),
    tenant_id: Optional[str] = Query(default=None),
):
    if module_name not in _RUNTIME_DEFAULTS:
        raise HTTPException(status_code=404, detail="module not found")
    normalized, errors = _validate_runtime_payload(module_name, body)
    if errors:
        raise HTTPException(status_code=400, detail={"message": "invalid runtime module config", "errors": errors})
    t = _tenant_scope(x_tenant_id, tenant_id)
    now = _utc_now()
    with _connect() as conn:
        conn.execute(
            _sql(
            """
            INSERT INTO runtime_module_configs (tenant_id, module_name, config, created_at, updated_at)
            VALUES (?, ?, ?, ?, ?)
            ON CONFLICT(tenant_id, module_name) DO UPDATE SET
                config = excluded.config,
                updated_at = excluded.updated_at
            """,
            ),
            (
                t,
                module_name,
                json.dumps(normalized, ensure_ascii=True),
                now,
                now,
            ),
        )
        row = conn.execute(
            _sql("SELECT * FROM runtime_module_configs WHERE tenant_id = ? AND module_name = ?"),
            (t, module_name),
        ).fetchone()
        conn.commit()
    if row is None:
        raise HTTPException(status_code=500, detail="failed to save runtime config")
    return {
        "tenant_id": t,
        "module_name": module_name,
        "config": _parse_json(row["config"], {}),
        "source": "tenant_override",
        "schema_version": _RUNTIME_SCHEMA_VERSION,
        "schema": _RUNTIME_SCHEMAS.get(module_name, {}),
        "validation_errors": [],
        "created_at": row["created_at"],
        "updated_at": row["updated_at"],
    }
