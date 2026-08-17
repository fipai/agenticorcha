from __future__ import annotations

import asyncio
import csv
import hashlib
import io
import json
import os
import sqlite3
from contextlib import asynccontextmanager
from datetime import datetime, timezone
from pathlib import Path
from typing import Any, Dict, List, Optional
from uuid import uuid4

from fastapi import Depends, FastAPI, Header, HTTPException, Query, status
from fastapi.responses import JSONResponse, PlainTextResponse, StreamingResponse
from pydantic import BaseModel, Field

from app.models_gateway import get_provider
from app.telemetry import get_infra_telemetry
from app.vector_service import get_vector_service
from app.jwt_auth import get_jwt_handler

try:
    import psycopg
    from psycopg.rows import dict_row
except Exception:  # pragma: no cover
    psycopg = None
    dict_row = None

@asynccontextmanager
async def _app_lifespan(_: FastAPI):
    _init_auth_db()
    yield


app = FastAPI(
    title="AgenticOrcha Infrastructure",
    version="0.2.0",
    description="Infrastructure service for auth, model gateway, vector and audit baselines.",
    lifespan=_app_lifespan,
)

INFRA_DATABASE_URL = os.environ.get("INFRA_DATABASE_URL", "").strip()
INFRA_DB_PATH = os.environ.get("INFRA_DB_PATH", "/tmp/aocha_infrastructure.db")
USE_POSTGRES = INFRA_DATABASE_URL.startswith("postgresql://") or INFRA_DATABASE_URL.startswith("postgres://")
INTERNAL_API_TOKEN = os.environ.get("INTERNAL_API_TOKEN", "dev-internal-token").strip()
APP_ENV = os.environ.get("APP_ENV", "dev").strip().lower()


def _validate_runtime_security() -> None:
    if APP_ENV not in {"prod", "production"}:
        return
    if INTERNAL_API_TOKEN == "dev-internal-token":
        raise RuntimeError("INTERNAL_API_TOKEN must be explicitly set in production mode")


_validate_runtime_security()

class AuthVerifyResponse(BaseModel):
    valid: bool
    user_id: str
    tenant_id: str
    roles: List[str] = Field(default_factory=list)


class AuditLogRequest(BaseModel):
    tenant_id: str
    actor: str
    action: str
    source: str
    details: Dict[str, Any] = Field(default_factory=dict)


class ChatMessage(BaseModel):
    role: str
    content: str


class ModelChatRequest(BaseModel):
    model: str = "gpt-4o-mini"
    messages: List[ChatMessage] = Field(default_factory=list)
    temperature: float = 0.7
    stream: bool = False
    provider: str = "mock"


class VectorUpsertRequest(BaseModel):
    tenant_id: str
    collection_type: str
    content: str
    vector: List[float] = Field(default_factory=list)
    agent_id: Optional[str] = None
    metadata: Dict[str, Any] = Field(default_factory=dict)


class VectorQueryRequest(BaseModel):
    tenant_id: str
    collection_type: str
    query_vector: List[float] = Field(default_factory=list)
    top_k: int = 5
    agent_id: Optional[str] = None


class AuthRegisterRequest(BaseModel):
    email: str
    password: str
    name: str = ""
    tenant_id: str = "1"


class AuthLoginRequest(BaseModel):
    email: str
    password: str
    tenant_id: str = "1"


class AuditExportJobRequest(BaseModel):
    tenant_id: str
    agent_id: Optional[str] = None
    action: Optional[str] = None
    actor: Optional[str] = None
    source: Optional[str] = None
    from_time: Optional[str] = None
    to_time: Optional[str] = None


class AuditExportJob(BaseModel):
    job_id: str
    status: str
    created_at: str
    ready_at: Optional[str] = None
    expires_at: Optional[str] = None
    filename: str
    row_count: Optional[int] = None
    error: Optional[str] = None
    filter: Dict[str, Any] = Field(default_factory=dict)


_AUDIT_EXPORT_TTL_SECONDS = int(os.environ.get("INFRA_AUDIT_EXPORT_TTL_SECONDS", "3600"))


def _utc_now() -> str:
    return datetime.now(timezone.utc).isoformat()


def _hash_password(password: str) -> str:
    return hashlib.sha256(password.encode("utf-8")).hexdigest()


def _sql(query: str) -> str:
    if USE_POSTGRES:
        return query.replace("?", "%s")
    return query


def _connect():
    if USE_POSTGRES:
        if psycopg is None:
            raise RuntimeError("psycopg is required when INFRA_DATABASE_URL is set")
        return psycopg.connect(INFRA_DATABASE_URL, autocommit=False, row_factory=dict_row)
    Path(INFRA_DB_PATH).parent.mkdir(parents=True, exist_ok=True)
    conn = sqlite3.connect(INFRA_DB_PATH, check_same_thread=False)
    conn.row_factory = sqlite3.Row
    return conn


def _require_internal_token(x_internal_token: str = Header(default="")) -> None:
    if not INTERNAL_API_TOKEN:
        raise HTTPException(status_code=status.HTTP_500_INTERNAL_SERVER_ERROR, detail="internal token not configured")
    if x_internal_token != INTERNAL_API_TOKEN:
        raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED, detail="unauthorized internal request")


def _init_auth_db() -> None:
    with _connect() as conn:
        if USE_POSTGRES:
            conn.execute(
                """
                CREATE TABLE IF NOT EXISTS tenants (
                    id TEXT PRIMARY KEY,
                    name TEXT NOT NULL,
                    created_at TIMESTAMPTZ NOT NULL
                )
                """
            )
            conn.execute(
                """
                CREATE TABLE IF NOT EXISTS roles (
                    id TEXT PRIMARY KEY,
                    name TEXT NOT NULL UNIQUE,
                    created_at TIMESTAMPTZ NOT NULL
                )
                """
            )
            conn.execute(
                """
                CREATE TABLE IF NOT EXISTS users (
                    id TEXT PRIMARY KEY,
                    tenant_id TEXT NOT NULL,
                    email TEXT NOT NULL,
                    name TEXT NOT NULL,
                    password_hash TEXT NOT NULL,
                    is_active BOOLEAN NOT NULL DEFAULT TRUE,
                    created_at TIMESTAMPTZ NOT NULL,
                    UNIQUE(tenant_id, email)
                )
                """
            )
            conn.execute(
                """
                CREATE TABLE IF NOT EXISTS user_roles (
                    user_id TEXT NOT NULL,
                    role_id TEXT NOT NULL,
                    created_at TIMESTAMPTZ NOT NULL,
                    PRIMARY KEY(user_id, role_id)
                )
                """
            )
            conn.execute(
                """
                CREATE TABLE IF NOT EXISTS auth_tokens (
                    token TEXT PRIMARY KEY,
                    user_id TEXT NOT NULL,
                    tenant_id TEXT NOT NULL,
                    created_at TIMESTAMPTZ NOT NULL,
                    revoked_at TIMESTAMPTZ
                )
                """
            )
            conn.execute(
                """
                CREATE TABLE IF NOT EXISTS audit_logs (
                    event_id TEXT PRIMARY KEY,
                    timestamp TIMESTAMPTZ NOT NULL,
                    tenant_id TEXT NOT NULL,
                    actor TEXT NOT NULL,
                    action TEXT NOT NULL,
                    source TEXT NOT NULL,
                    details JSONB NOT NULL DEFAULT '{}'::jsonb,
                    trace_id TEXT,
                    run_id TEXT,
                    parent_run_id TEXT
                )
                """
            )
            conn.execute("CREATE INDEX IF NOT EXISTS idx_audit_logs_tenant_ts ON audit_logs(tenant_id, timestamp DESC)")
            conn.execute("CREATE INDEX IF NOT EXISTS idx_audit_logs_action ON audit_logs(action)")
            conn.execute("CREATE INDEX IF NOT EXISTS idx_audit_logs_actor ON audit_logs(actor)")
            conn.execute(
                """
                CREATE TABLE IF NOT EXISTS audit_export_jobs (
                    job_id TEXT PRIMARY KEY,
                    status TEXT NOT NULL,
                    created_at TIMESTAMPTZ NOT NULL,
                    ready_at TIMESTAMPTZ,
                    expires_at TIMESTAMPTZ,
                    filename TEXT NOT NULL,
                    row_count INTEGER,
                    error TEXT,
                    filter JSONB NOT NULL DEFAULT '{}'::jsonb
                )
                """
            )
            conn.execute(
                """
                CREATE TABLE IF NOT EXISTS audit_export_contents (
                    job_id TEXT PRIMARY KEY,
                    content TEXT NOT NULL
                )
                """
            )
            conn.execute("CREATE INDEX IF NOT EXISTS idx_audit_export_jobs_status ON audit_export_jobs(status, created_at DESC)")

            now = _utc_now()
            conn.execute(
                """
                INSERT INTO tenants (id, name, created_at)
                VALUES ('1', 'default', %s)
                ON CONFLICT (id) DO NOTHING
                """,
                (now,),
            )
            conn.execute(
                """
                INSERT INTO roles (id, name, created_at)
                VALUES ('role_admin', 'admin', %s), ('role_developer', 'developer', %s)
                ON CONFLICT (name) DO NOTHING
                """,
                (now, now),
            )
            conn.execute(
                """
                INSERT INTO users (id, tenant_id, email, name, password_hash, is_active, created_at)
                VALUES ('admin', '1', 'admin@fipai.cn', 'Admin', %s, TRUE, %s)
                ON CONFLICT (tenant_id, email) DO NOTHING
                """,
                (_hash_password("admin123456"), now),
            )
            conn.execute(
                """
                INSERT INTO user_roles (user_id, role_id, created_at)
                VALUES ('admin', 'role_admin', %s)
                ON CONFLICT (user_id, role_id) DO NOTHING
                """,
                (now,),
            )
        else:
            conn.execute(
                """
                CREATE TABLE IF NOT EXISTS tenants (
                    id TEXT PRIMARY KEY,
                    name TEXT NOT NULL,
                    created_at TEXT NOT NULL
                )
                """
            )
            conn.execute(
                """
                CREATE TABLE IF NOT EXISTS roles (
                    id TEXT PRIMARY KEY,
                    name TEXT NOT NULL UNIQUE,
                    created_at TEXT NOT NULL
                )
                """
            )
            conn.execute(
                """
                CREATE TABLE IF NOT EXISTS users (
                    id TEXT PRIMARY KEY,
                    tenant_id TEXT NOT NULL,
                    email TEXT NOT NULL,
                    name TEXT NOT NULL,
                    password_hash TEXT NOT NULL,
                    is_active INTEGER NOT NULL DEFAULT 1,
                    created_at TEXT NOT NULL,
                    UNIQUE(tenant_id, email)
                )
                """
            )
            conn.execute(
                """
                CREATE TABLE IF NOT EXISTS user_roles (
                    user_id TEXT NOT NULL,
                    role_id TEXT NOT NULL,
                    created_at TEXT NOT NULL,
                    PRIMARY KEY(user_id, role_id)
                )
                """
            )
            conn.execute(
                """
                CREATE TABLE IF NOT EXISTS auth_tokens (
                    token TEXT PRIMARY KEY,
                    user_id TEXT NOT NULL,
                    tenant_id TEXT NOT NULL,
                    created_at TEXT NOT NULL,
                    revoked_at TEXT
                )
                """
            )
            conn.execute(
                """
                CREATE TABLE IF NOT EXISTS audit_logs (
                    event_id TEXT PRIMARY KEY,
                    timestamp TEXT NOT NULL,
                    tenant_id TEXT NOT NULL,
                    actor TEXT NOT NULL,
                    action TEXT NOT NULL,
                    source TEXT NOT NULL,
                    details TEXT NOT NULL DEFAULT '{}',
                    trace_id TEXT,
                    run_id TEXT,
                    parent_run_id TEXT
                )
                """
            )
            conn.execute("CREATE INDEX IF NOT EXISTS idx_audit_logs_tenant_ts ON audit_logs(tenant_id, timestamp DESC)")
            conn.execute("CREATE INDEX IF NOT EXISTS idx_audit_logs_action ON audit_logs(action)")
            conn.execute("CREATE INDEX IF NOT EXISTS idx_audit_logs_actor ON audit_logs(actor)")
            conn.execute(
                """
                CREATE TABLE IF NOT EXISTS audit_export_jobs (
                    job_id TEXT PRIMARY KEY,
                    status TEXT NOT NULL,
                    created_at TEXT NOT NULL,
                    ready_at TEXT,
                    expires_at TEXT,
                    filename TEXT NOT NULL,
                    row_count INTEGER,
                    error TEXT,
                    filter_json TEXT NOT NULL DEFAULT '{}'
                )
                """
            )
            conn.execute(
                """
                CREATE TABLE IF NOT EXISTS audit_export_contents (
                    job_id TEXT PRIMARY KEY,
                    content TEXT NOT NULL
                )
                """
            )
            conn.execute("CREATE INDEX IF NOT EXISTS idx_audit_export_jobs_status ON audit_export_jobs(status, created_at DESC)")
            now = _utc_now()
            conn.execute(
                "INSERT OR IGNORE INTO tenants (id, name, created_at) VALUES (?, ?, ?)",
                ("1", "default", now),
            )
            conn.execute(
                "INSERT OR IGNORE INTO roles (id, name, created_at) VALUES (?, ?, ?)",
                ("role_admin", "admin", now),
            )
            conn.execute(
                "INSERT OR IGNORE INTO roles (id, name, created_at) VALUES (?, ?, ?)",
                ("role_developer", "developer", now),
            )
            conn.execute(
                """
                INSERT OR IGNORE INTO users (id, tenant_id, email, name, password_hash, is_active, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """,
                ("admin", "1", "admin@fipai.cn", "Admin", _hash_password("admin123456"), 1, now),
            )
            conn.execute(
                "INSERT OR IGNORE INTO user_roles (user_id, role_id, created_at) VALUES (?, ?, ?)",
                ("admin", "role_admin", now),
            )
        conn.commit()


def _get_user_roles(conn, user_id: str) -> List[str]:
    rows = conn.execute(
        _sql(
            """
            SELECT r.name
              FROM user_roles ur
              JOIN roles r ON r.id = ur.role_id
             WHERE ur.user_id = ?
             ORDER BY r.name
            """
        ),
        (user_id,),
    ).fetchall()
    return [str(r["name"]) for r in rows]


def _load_user_by_token(token: str) -> Optional[Dict[str, Any]]:
    with _connect() as conn:
        row = conn.execute(
            _sql(
                """
                SELECT u.id, u.tenant_id, u.email, u.name, u.is_active
                  FROM auth_tokens t
                  JOIN users u ON u.id = t.user_id
                 WHERE t.token = ? AND t.revoked_at IS NULL
                """
            ),
            (token,),
        ).fetchone()
        if row is None:
            return None
        user = {
            "id": str(row["id"]),
            "tenant_id": str(row["tenant_id"]),
            "email": str(row["email"]),
            "name": str(row["name"]),
            "is_active": bool(row["is_active"]),
            "roles": _get_user_roles(conn, str(row["id"])),
        }
        return user


def _load_user_by_identity(tenant_id: str, user_id: str) -> Optional[Dict[str, Any]]:
    with _connect() as conn:
        row = conn.execute(
            _sql(
                """
                SELECT id, tenant_id, email, name, is_active
                  FROM users
                 WHERE tenant_id = ? AND id = ?
                """
            ),
            (tenant_id, user_id),
        ).fetchone()
        if row is None:
            return None
        return {
            "id": str(row["id"]),
            "tenant_id": str(row["tenant_id"]),
            "email": str(row["email"]),
            "name": str(row["name"]),
            "is_active": bool(row["is_active"]),
            "roles": _get_user_roles(conn, str(row["id"])),
        }


def _issue_token(user: Dict[str, Any]) -> str:
    token = str(uuid4())
    now = _utc_now()
    with _connect() as conn:
        conn.execute(
            _sql(
                """
                INSERT INTO auth_tokens (token, user_id, tenant_id, created_at, revoked_at)
                VALUES (?, ?, ?, ?, NULL)
                """
            ),
            (token, str(user["id"]), str(user["tenant_id"]), now),
        )
        conn.commit()
    return token


def _revoke_token(token: str) -> None:
    now = _utc_now()
    with _connect() as conn:
        conn.execute(
            _sql("UPDATE auth_tokens SET revoked_at = ? WHERE token = ? AND revoked_at IS NULL"),
            (now, token),
        )
        conn.commit()


def _resolve_user_from_authorization(authorization: str) -> Dict[str, Any]:
    if not authorization.startswith("Bearer "):
        raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED, detail="missing bearer token")
    token = authorization[len("Bearer ") :].strip()
    if not token:
        raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED, detail="empty token")

    # Try JWT validation first
    jwt_handler = get_jwt_handler()
    jwt_claims = jwt_handler.validate_token(token)
    if jwt_claims is not None:
        return {
            "id": jwt_claims.user_id,
            "tenant_id": jwt_claims.tenant_id,
            "roles": jwt_claims.roles,
            "product_scopes": jwt_claims.product_scopes,
            "email": "",
            "name": jwt_claims.user_id,
        }

    # Fall back to UUID token lookup
    user = _load_user_by_token(token)
    if user is not None:
        return user

    # Backward compatibility for old user-tenant-user token format.
    if token.startswith("user-"):
        parts = token.split("-", 2)
        if len(parts) == 3 and parts[1] and parts[2]:
            loaded = _load_user_by_identity(parts[1], parts[2])
            if loaded is not None:
                return loaded
            return {"id": parts[2], "tenant_id": parts[1], "roles": ["developer"], "email": "", "name": parts[2]}

    raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED, detail="invalid token")


def _details_to_db(value: Dict[str, Any]) -> Any:
    if USE_POSTGRES:
        return json.dumps(value or {}, ensure_ascii=True)
    return json.dumps(value or {}, ensure_ascii=True)


def _details_from_db(value: Any) -> Dict[str, Any]:
    if isinstance(value, dict):
        return value
    if value in (None, ""):
        return {}
    try:
        return json.loads(value)
    except Exception:
        return {}


def _build_audit_where(
    *,
    tenant_id: Optional[str],
    action: Optional[str],
    actor: Optional[str],
    source: Optional[str],
    from_time: Optional[str],
    to_time: Optional[str],
) -> tuple[str, list[Any]]:
    clauses: list[str] = []
    params: list[Any] = []
    if tenant_id:
        clauses.append("tenant_id = ?")
        params.append(tenant_id)
    if action:
        clauses.append("action = ?")
        params.append(action)
    if actor:
        clauses.append("actor = ?")
        params.append(actor)
    if source:
        clauses.append("source = ?")
        params.append(source)
    if from_time:
        clauses.append("timestamp >= ?")
        params.append(from_time)
    if to_time:
        clauses.append("timestamp <= ?")
        params.append(to_time)
    where = f"WHERE {' AND '.join(clauses)}" if clauses else ""
    return where, params


def _parse_iso_datetime(value: Optional[str]) -> Optional[datetime]:
    if not value:
        return None
    text = value.strip()
    if not text:
        return None
    try:
        if text.endswith("Z"):
            text = text[:-1] + "+00:00"
        dt = datetime.fromisoformat(text)
        if dt.tzinfo is None:
            dt = dt.replace(tzinfo=timezone.utc)
        return dt
    except Exception:
        return None


def _to_iso_z(dt: Optional[datetime]) -> Optional[str]:
    if dt is None:
        return None
    return dt.astimezone(timezone.utc).isoformat().replace("+00:00", "Z")


def _list_audit_records(
    *,
    tenant_id: Optional[str],
    agent_id: Optional[str],
    action: Optional[str],
    actor: Optional[str],
    source: Optional[str],
    from_time: Optional[str],
    to_time: Optional[str],
    page: int,
    page_size: int,
) -> tuple[int, list[Dict[str, Any]]]:
    where, params = _build_audit_where(
        tenant_id=tenant_id,
        action=action,
        actor=actor,
        source=source,
        from_time=from_time,
        to_time=to_time,
    )
    offset = (page - 1) * page_size
    with _connect() as conn:
        if agent_id:
            rows_all = conn.execute(
                _sql(
                    f"""
                    SELECT event_id, timestamp, tenant_id, actor, action, source, details, trace_id, run_id, parent_run_id
                      FROM audit_logs
                      {where}
                     ORDER BY timestamp DESC
                     LIMIT 5000
                    """
                ),
                tuple(params),
            ).fetchall()
            filtered = [r for r in rows_all if str(_details_from_db(r["details"]).get("agent_id") or "") == str(agent_id)]
            total = len(filtered)
            rows = filtered[offset : offset + page_size]
        else:
            total_row = conn.execute(
                _sql(f"SELECT COUNT(*) AS total FROM audit_logs {where}"),
                tuple(params),
            ).fetchone()
            total = int(total_row["total"] if total_row and total_row["total"] is not None else 0)
            rows = conn.execute(
                _sql(
                    f"""
                    SELECT event_id, timestamp, tenant_id, actor, action, source, details, trace_id, run_id, parent_run_id
                      FROM audit_logs
                      {where}
                     ORDER BY timestamp DESC
                     LIMIT ? OFFSET ?
                    """
                ),
                tuple(params + [page_size, offset]),
            ).fetchall()
    records = [
        {
            "event_id": str(r["event_id"]),
            "timestamp": str(r["timestamp"]),
            "tenant_id": str(r["tenant_id"]),
            "actor": str(r["actor"]),
            "action": str(r["action"]),
            "source": str(r["source"]),
            "details": _details_from_db(r["details"]),
            "trace_id": r["trace_id"],
            "run_id": r["run_id"],
            "parent_run_id": r["parent_run_id"],
        }
        for r in rows
    ]
    return total, records


def _render_audit_csv(rows: list[Dict[str, Any]]) -> str:
    out = io.StringIO()
    writer = csv.writer(out)
    writer.writerow(["event_id", "timestamp", "tenant_id", "actor", "action", "source", "trace_id", "run_id", "parent_run_id", "details"])
    for item in rows:
        writer.writerow(
            [
                item.get("event_id", ""),
                item.get("timestamp", ""),
                item.get("tenant_id", ""),
                item.get("actor", ""),
                item.get("action", ""),
                item.get("source", ""),
                item.get("trace_id", ""),
                item.get("run_id", ""),
                item.get("parent_run_id", ""),
                json.dumps(item.get("details", {}), ensure_ascii=True),
            ]
        )
    return out.getvalue()


def _write_audit_event(
    *,
    tenant_id: str,
    actor: str,
    action: str,
    source: str,
    details: Optional[Dict[str, Any]] = None,
    trace_id: Optional[str] = None,
    run_id: Optional[str] = None,
    parent_run_id: Optional[str] = None,
) -> str:
    event_id = str(uuid4())
    ts = _utc_now()
    with _connect() as conn:
        conn.execute(
            _sql(
                """
                INSERT INTO audit_logs (
                    event_id, timestamp, tenant_id, actor, action, source, details,
                    trace_id, run_id, parent_run_id
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """
            ),
            (
                event_id,
                ts,
                tenant_id,
                actor,
                action,
                source,
                _details_to_db(details or {}),
                trace_id,
                run_id,
                parent_run_id,
            ),
        )
        conn.commit()
    return event_id


@app.get("/health")
async def health() -> Dict[str, str]:
    db_target = "postgresql" if USE_POSTGRES else INFRA_DB_PATH
    return {"service": "infrastructure", "status": "ok", "db_target": db_target}


@app.post("/internal/auth/verify", response_model=AuthVerifyResponse)
async def auth_verify(
    authorization: str = Header(default=""),
    _internal: None = Depends(_require_internal_token),
):
    get_infra_telemetry().record("auth_verify")
    user = _resolve_user_from_authorization(authorization)
    return AuthVerifyResponse(
        valid=True,
        user_id=str(user.get("id") or ""),
        tenant_id=str(user.get("tenant_id") or "1"),
        roles=[str(x) for x in (user.get("roles") or [])],
    )


@app.post("/api/infra/auth/register")
async def auth_register(body: AuthRegisterRequest):
    email = body.email.strip().lower()
    if not email or "@" not in email:
        raise HTTPException(status_code=400, detail="invalid email")
    if len(body.password) < 6:
        raise HTTPException(status_code=400, detail="password too short")
    tenant_id = (body.tenant_id or "1").strip() or "1"

    with _connect() as conn:
        exists = conn.execute(
            _sql("SELECT id FROM users WHERE tenant_id = ? AND email = ?"),
            (tenant_id, email),
        ).fetchone()
        if exists is not None:
            raise HTTPException(status_code=409, detail="user already exists")

        now = _utc_now()
        user_id = str(uuid4())[:12]
        conn.execute(
            _sql("INSERT INTO tenants (id, name, created_at) VALUES (?, ?, ?) ON CONFLICT (id) DO NOTHING")
            if USE_POSTGRES
            else _sql("INSERT OR IGNORE INTO tenants (id, name, created_at) VALUES (?, ?, ?)"),
            (tenant_id, f"tenant-{tenant_id}", now),
        )
        conn.execute(
            _sql(
                """
                INSERT INTO users (id, tenant_id, email, name, password_hash, is_active, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """
            ),
            (user_id, tenant_id, email, body.name.strip() or email.split("@")[0], _hash_password(body.password), 1 if not USE_POSTGRES else True, now),
        )
        role = conn.execute(_sql("SELECT id FROM roles WHERE name = ?"), ("developer",)).fetchone()
        role_id = str(role["id"]) if role else "role_developer"
        conn.execute(
            _sql("INSERT INTO user_roles (user_id, role_id, created_at) VALUES (?, ?, ?) ON CONFLICT (user_id, role_id) DO NOTHING")
            if USE_POSTGRES
            else _sql("INSERT OR IGNORE INTO user_roles (user_id, role_id, created_at) VALUES (?, ?, ?)"),
            (user_id, role_id, now),
        )
        conn.commit()

    user = _load_user_by_identity(tenant_id, user_id) or {
        "id": user_id,
        "tenant_id": tenant_id,
        "email": email,
        "name": body.name.strip() or email.split("@")[0],
        "roles": ["developer"],
    }
    token = _issue_token(user)
    _write_audit_event(
        tenant_id=str(user["tenant_id"]),
        actor=str(user["id"]),
        action="auth.register",
        source="infrastructure",
        details={"email": user["email"]},
    )
    return {
        "success": True,
        "token": token,
        "user": {
            "id": user["id"],
            "email": user["email"],
            "name": user["name"],
            "tenant_id": user["tenant_id"],
            "roles": user.get("roles", []),
        },
    }


@app.post("/api/infra/auth/login")
async def auth_login(body: AuthLoginRequest):
    email = body.email.strip().lower()
    tenant_id = (body.tenant_id or "1").strip() or "1"
    with _connect() as conn:
        user = conn.execute(
            _sql("SELECT * FROM users WHERE tenant_id = ? AND email = ?"),
            (tenant_id, email),
        ).fetchone()
        if user is None:
            raise HTTPException(status_code=401, detail="invalid credentials")
        if str(user["password_hash"]) != _hash_password(body.password):
            raise HTTPException(status_code=401, detail="invalid credentials")
        if not bool(user["is_active"]):
            raise HTTPException(status_code=403, detail="user disabled")
        roles = _get_user_roles(conn, str(user["id"]))
        user_obj = {
            "id": str(user["id"]),
            "tenant_id": str(user["tenant_id"]),
            "email": str(user["email"]),
            "name": str(user["name"]),
            "roles": roles,
        }

    # Issue JWT token instead of UUID token
    jwt_handler = get_jwt_handler()
    # Default product_scopes for existing users (all products for admin)
    product_scopes = ["agenticorcha", "datacognis", "decisionops"] if "admin" in roles else ["agenticorcha"]
    token = jwt_handler.create_token(
        user_id=user_obj["id"],
        tenant_id=user_obj["tenant_id"],
        roles=roles,
        product_scopes=product_scopes,
    )
    _write_audit_event(
        tenant_id=str(user_obj["tenant_id"]),
        actor=str(user_obj["id"]),
        action="auth.login",
        source="infrastructure",
        details={"email": user_obj["email"]},
    )
    return {
        "token": token,
        "user": {
            "id": user_obj["id"],
            "email": user_obj["email"],
            "name": user_obj["name"],
            "tenant_id": user_obj["tenant_id"],
            "roles": user_obj.get("roles", []),
            "product_scopes": product_scopes,
        },
    }


@app.post("/api/infra/auth/logout")
async def auth_logout(authorization: str = Header(default="")):
    if authorization.startswith("Bearer "):
        token = authorization[len("Bearer ") :].strip()
        if token:
            user = _load_user_by_token(token)
            _revoke_token(token)
            if user is not None:
                _write_audit_event(
                    tenant_id=str(user.get("tenant_id") or "1"),
                    actor=str(user.get("id") or "unknown"),
                    action="auth.logout",
                    source="infrastructure",
                    details={},
                )
    return {"success": True}


@app.get("/api/infra/auth/userinfo")
async def auth_userinfo(authorization: str = Header(default="")):
    user = _resolve_user_from_authorization(authorization)
    return {
        "user": {
            "id": user.get("id"),
            "email": user.get("email", ""),
            "username": user.get("name") or user.get("id"),
            "name": user.get("name") or user.get("id"),
            "tenant_id": user.get("tenant_id", "1"),
            "roles": user.get("roles", []),
            "product_scopes": user.get("product_scopes", []),
        }
    }


@app.post("/internal/audit/log")
async def audit_log(
    body: AuditLogRequest,
    x_trace_id: Optional[str] = Header(default=None),
    x_run_id: Optional[str] = Header(default=None),
    x_parent_run_id: Optional[str] = Header(default=None),
    _internal: None = Depends(_require_internal_token),
):
    event_id = _write_audit_event(
        tenant_id=body.tenant_id,
        actor=body.actor,
        action=body.action,
        source=body.source,
        details=body.details,
        trace_id=x_trace_id,
        run_id=x_run_id,
        parent_run_id=x_parent_run_id,
    )
    return {"success": True, "event_id": event_id}


@app.get("/internal/audit/logs")
async def audit_logs(
    tenant_id: Optional[str] = Query(default=None),
    agent_id: Optional[str] = Query(default=None),
    action: Optional[str] = Query(default=None),
    actor: Optional[str] = Query(default=None),
    source: Optional[str] = Query(default=None),
    from_time: Optional[str] = Query(default=None),
    to_time: Optional[str] = Query(default=None),
    page: int = Query(default=1, ge=1),
    page_size: int = Query(default=100, ge=1, le=1000),
    _internal: None = Depends(_require_internal_token),
):
    total, results = _list_audit_records(
        tenant_id=tenant_id,
        agent_id=agent_id,
        action=action,
        actor=actor,
        source=source,
        from_time=from_time,
        to_time=to_time,
        page=page,
        page_size=page_size,
    )
    return {"count": total, "total": total, "page": page, "page_size": page_size, "results": results}


@app.get("/api/infra/audit/logs")
async def infra_audit_logs(
    tenant_id: Optional[str] = Query(default=None),
    agent_id: Optional[str] = Query(default=None),
    action: Optional[str] = Query(default=None),
    actor: Optional[str] = Query(default=None),
    source: Optional[str] = Query(default=None),
    from_time: Optional[str] = Query(default=None),
    to_time: Optional[str] = Query(default=None),
    page: int = Query(default=1, ge=1),
    page_size: int = Query(default=20, ge=1, le=200),
):
    return await audit_logs(
        tenant_id=tenant_id,
        agent_id=agent_id,
        action=action,
        actor=actor,
        source=source,
        from_time=from_time,
        to_time=to_time,
        page=page,
        page_size=page_size,
    )


@app.get("/api/infra/audit/logs/export")
async def infra_audit_logs_export(
    tenant_id: Optional[str] = Query(default=None),
    agent_id: Optional[str] = Query(default=None),
    action: Optional[str] = Query(default=None),
    actor: Optional[str] = Query(default=None),
    source: Optional[str] = Query(default=None),
    from_time: Optional[str] = Query(default=None),
    to_time: Optional[str] = Query(default=None),
):
    payload = await audit_logs(
        tenant_id=tenant_id,
        agent_id=agent_id,
        action=action,
        actor=actor,
        source=source,
        from_time=from_time,
        to_time=to_time,
        page=1,
        page_size=1000,
    )
    rows = payload.get("results", []) if isinstance(payload, dict) else []
    return PlainTextResponse(
        content=_render_audit_csv(rows),
        media_type="text/csv",
        headers={"Content-Disposition": "attachment; filename=infra-audit-events.csv"},
    )


def _upsert_export_job(job: AuditExportJob) -> None:
    with _connect() as conn:
        if USE_POSTGRES:
            conn.execute(
                _sql(
                    """
                    INSERT INTO audit_export_jobs (job_id, status, created_at, ready_at, expires_at, filename, row_count, error, filter)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb)
                    ON CONFLICT (job_id) DO UPDATE SET
                        status = excluded.status,
                        created_at = excluded.created_at,
                        ready_at = excluded.ready_at,
                        expires_at = excluded.expires_at,
                        filename = excluded.filename,
                        row_count = excluded.row_count,
                        error = excluded.error,
                        filter = excluded.filter
                    """
                ),
                (
                    job.job_id,
                    job.status,
                    job.created_at,
                    job.ready_at,
                    job.expires_at,
                    job.filename,
                    job.row_count,
                    job.error,
                    json.dumps(job.filter or {}, ensure_ascii=True),
                ),
            )
        else:
            conn.execute(
                _sql(
                    """
                    INSERT INTO audit_export_jobs (job_id, status, created_at, ready_at, expires_at, filename, row_count, error, filter_json)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                    ON CONFLICT (job_id) DO UPDATE SET
                        status = excluded.status,
                        created_at = excluded.created_at,
                        ready_at = excluded.ready_at,
                        expires_at = excluded.expires_at,
                        filename = excluded.filename,
                        row_count = excluded.row_count,
                        error = excluded.error,
                        filter_json = excluded.filter_json
                    """
                ),
                (
                    job.job_id,
                    job.status,
                    job.created_at,
                    job.ready_at,
                    job.expires_at,
                    job.filename,
                    job.row_count,
                    job.error,
                    json.dumps(job.filter or {}, ensure_ascii=True),
                ),
            )
        conn.commit()


def _set_export_content(job_id: str, content: str) -> None:
    with _connect() as conn:
        conn.execute(
            _sql(
                """
                INSERT INTO audit_export_contents (job_id, content)
                VALUES (?, ?)
                ON CONFLICT (job_id) DO UPDATE SET content = excluded.content
                """
            ),
            (job_id, content),
        )
        conn.commit()


def _get_export_job(job_id: str) -> Optional[AuditExportJob]:
    with _connect() as conn:
        row = conn.execute(
            _sql("SELECT * FROM audit_export_jobs WHERE job_id = ?"),
            (job_id,),
        ).fetchone()
    if row is None:
        return None
    filter_raw = row["filter"] if USE_POSTGRES else row["filter_json"]
    job = AuditExportJob(
        job_id=str(row["job_id"]),
        status=str(row["status"]),
        created_at=str(row["created_at"]),
        ready_at=str(row["ready_at"]) if row["ready_at"] is not None else None,
        expires_at=str(row["expires_at"]) if row["expires_at"] is not None else None,
        filename=str(row["filename"]),
        row_count=int(row["row_count"]) if row["row_count"] is not None else None,
        error=str(row["error"]) if row["error"] is not None else None,
        filter=_details_from_db(filter_raw),
    )
    return job


def _find_reusable_export_job(filter_payload: Dict[str, Any]) -> Optional[AuditExportJob]:
    with _connect() as conn:
        if USE_POSTGRES:
            row = conn.execute(
                _sql(
                    """
                    SELECT * FROM audit_export_jobs
                    WHERE filter = ?::jsonb AND status IN ('pending', 'ready')
                    ORDER BY created_at DESC
                    LIMIT 1
                    """
                ),
                (json.dumps(filter_payload, ensure_ascii=True),),
            ).fetchone()
        else:
            row = conn.execute(
                _sql(
                    """
                    SELECT * FROM audit_export_jobs
                    WHERE filter_json = ? AND status IN ('pending', 'ready')
                    ORDER BY created_at DESC
                    LIMIT 1
                    """
                ),
                (json.dumps(filter_payload, ensure_ascii=True),),
            ).fetchone()
    if row is None:
        return None
    return _get_export_job(str(row["job_id"]))


def _get_export_content(job_id: str) -> Optional[str]:
    with _connect() as conn:
        row = conn.execute(
            _sql("SELECT content FROM audit_export_contents WHERE job_id = ?"),
            (job_id,),
        ).fetchone()
    if row is None:
        return None
    return str(row["content"])


@app.post("/api/infra/audit/export-jobs", response_model=AuditExportJob)
async def infra_audit_export_job_create(body: AuditExportJobRequest):
    if not body.tenant_id:
        raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail="tenant_id is required")

    filter_payload = {
        "tenant_id": body.tenant_id,
        "agent_id": body.agent_id,
        "action": body.action,
        "actor": body.actor,
        "source": body.source,
        "from_time": body.from_time,
        "to_time": body.to_time,
    }
    reusable = _find_reusable_export_job(filter_payload)
    if reusable and reusable.expires_at:
        exp = _parse_iso_datetime(reusable.expires_at)
        if exp and exp > datetime.now(timezone.utc):
            return reusable

    now = datetime.now(timezone.utc)
    expires = datetime.fromtimestamp(now.timestamp() + _AUDIT_EXPORT_TTL_SECONDS, tz=timezone.utc)
    total, rows = _list_audit_records(
        tenant_id=body.tenant_id,
        agent_id=body.agent_id,
        action=body.action,
        actor=body.actor,
        source=body.source,
        from_time=body.from_time,
        to_time=body.to_time,
        page=1,
        page_size=1000,
    )
    job = AuditExportJob(
        job_id=str(uuid4()),
        status="ready",
        created_at=_to_iso_z(now) or _utc_now(),
        ready_at=_to_iso_z(now),
        expires_at=_to_iso_z(expires),
        filename=f"audit_events_{body.tenant_id}.csv",
        row_count=total,
        error=None,
        filter=filter_payload,
    )
    _upsert_export_job(job)
    _set_export_content(job.job_id, _render_audit_csv(rows))
    return job


@app.get("/api/infra/audit/export-jobs/{job_id}", response_model=AuditExportJob)
async def infra_audit_export_job_get(job_id: str):
    job = _get_export_job(job_id)
    if job is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="job not found")
    if job.expires_at:
        exp = _parse_iso_datetime(job.expires_at)
        if exp and exp <= datetime.now(timezone.utc):
            job.status = "expired"
            _upsert_export_job(job)
    return job


@app.get("/api/infra/audit/export-jobs/{job_id}/download")
async def infra_audit_export_job_download(job_id: str):
    job = _get_export_job(job_id)
    if job is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="job not found")
    if job.status != "ready":
        raise HTTPException(status_code=status.HTTP_409_CONFLICT, detail="job not ready")
    if job.expires_at:
        exp = _parse_iso_datetime(job.expires_at)
        if exp and exp <= datetime.now(timezone.utc):
            job.status = "expired"
            _upsert_export_job(job)
            raise HTTPException(status_code=status.HTTP_410_GONE, detail="download expired")
    content = _get_export_content(job_id)
    if content is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="job content missing")
    headers = {"Content-Disposition": f"attachment; filename={job.filename}"}
    return PlainTextResponse(content=content, media_type="text/csv", headers=headers)


@app.post("/v1/models/chat")
async def model_chat(body: ModelChatRequest, x_tenant_id: Optional[str] = Header(default=None)):
    get_infra_telemetry().record("model_chat")
    provider = get_provider(body.provider)
    result = provider.chat(
        model=body.model,
        messages=[{"role": m.role, "content": m.content} for m in body.messages],
        temperature=body.temperature,
    )
    response_payload = {
        "id": str(uuid4()),
        "tenant_id": x_tenant_id,
        "model": body.model,
        "provider": body.provider,
        "content": result.get("content", ""),
        "usage": result.get("usage", {}),
    }
    if not body.stream:
        return JSONResponse(response_payload)

    async def _sse():
        text = str(response_payload.get("content") or "")
        for i in range(0, len(text), 32):
            chunk = text[i : i + 32]
            yield f"event: message\ndata: {json.dumps({'delta': chunk})}\n\n"
            await asyncio.sleep(0)
        yield f"event: usage\ndata: {json.dumps(response_payload.get('usage', {}))}\n\n"
        yield "event: done\ndata: [DONE]\n\n"

    return StreamingResponse(
        _sse(),
        media_type="text/event-stream",
        headers={"Cache-Control": "no-cache", "X-Accel-Buffering": "no"},
    )


@app.post("/v1/vectors/upsert")
async def vector_upsert(body: VectorUpsertRequest):
    try:
        row = get_vector_service().upsert(
            tenant_id=body.tenant_id,
            collection_type=body.collection_type,
            content=body.content,
            vector=body.vector,
            agent_id=body.agent_id,
            metadata=body.metadata,
        )
        return {"success": True, "item": row}
    except ValueError as exc:
        raise HTTPException(status_code=400, detail=str(exc))


@app.post("/v1/vectors/query")
async def vector_query(body: VectorQueryRequest):
    get_infra_telemetry().record("vector_query")
    try:
        return get_vector_service().query(
            tenant_id=body.tenant_id,
            collection_type=body.collection_type,
            query_vector=body.query_vector,
            top_k=body.top_k,
            agent_id=body.agent_id,
        )
    except ValueError as exc:
        raise HTTPException(status_code=400, detail=str(exc))


@app.get("/metrics", response_class=PlainTextResponse)
async def infra_metrics():
    return get_infra_telemetry().render_prometheus()
