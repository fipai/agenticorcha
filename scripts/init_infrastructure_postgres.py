#!/usr/bin/env python3
from __future__ import annotations

import argparse
import hashlib
import sys
from datetime import datetime, timezone

import psycopg


def _utc_now() -> str:
    return datetime.now(timezone.utc).isoformat()


def _hash_password(password: str) -> str:
    return hashlib.sha256(password.encode("utf-8")).hexdigest()


DDL = """
CREATE TABLE IF NOT EXISTS tenants (
    id TEXT PRIMARY KEY,
    name TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE IF NOT EXISTS roles (
    id TEXT PRIMARY KEY,
    name TEXT NOT NULL UNIQUE,
    created_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE IF NOT EXISTS users (
    id TEXT PRIMARY KEY,
    tenant_id TEXT NOT NULL,
    email TEXT NOT NULL,
    name TEXT NOT NULL,
    password_hash TEXT NOT NULL,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL,
    UNIQUE(tenant_id, email)
);

CREATE TABLE IF NOT EXISTS user_roles (
    user_id TEXT NOT NULL,
    role_id TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY(user_id, role_id)
);

CREATE TABLE IF NOT EXISTS auth_tokens (
    token TEXT PRIMARY KEY,
    user_id TEXT NOT NULL,
    tenant_id TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    revoked_at TIMESTAMPTZ
);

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
);
CREATE INDEX IF NOT EXISTS idx_audit_logs_tenant_ts ON audit_logs(tenant_id, timestamp DESC);
CREATE INDEX IF NOT EXISTS idx_audit_logs_action ON audit_logs(action);
CREATE INDEX IF NOT EXISTS idx_audit_logs_actor ON audit_logs(actor);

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
);
CREATE INDEX IF NOT EXISTS idx_audit_export_jobs_status ON audit_export_jobs(status, created_at DESC);

CREATE TABLE IF NOT EXISTS audit_export_contents (
    job_id TEXT PRIMARY KEY,
    content TEXT NOT NULL
);
"""


def main() -> int:
    p = argparse.ArgumentParser(description="Initialize Infrastructure PostgreSQL database and auth tables")
    p.add_argument("--host", required=True)
    p.add_argument("--port", type=int, default=5432)
    p.add_argument("--user", required=True)
    p.add_argument("--password", required=True)
    p.add_argument("--admin-db", default="postgres")
    p.add_argument("--database", default="fipai_infrastructure")
    p.add_argument("--sslmode", default="disable")
    args = p.parse_args()

    try:
        with psycopg.connect(
            host=args.host,
            port=args.port,
            dbname=args.admin_db,
            user=args.user,
            password=args.password,
            sslmode=args.sslmode,
            connect_timeout=10,
            autocommit=True,
        ) as conn:
            with conn.cursor() as cur:
                cur.execute("SELECT 1 FROM pg_database WHERE datname = %s", (args.database,))
                exists = cur.fetchone() is not None
                if not exists:
                    cur.execute(f'CREATE DATABASE "{args.database}"')
                    print(f"[init] created database: {args.database}")
                else:
                    print(f"[init] database exists: {args.database}")
    except Exception as exc:
        print(f"[init] failed to create/check database: {exc}", file=sys.stderr)
        return 1

    now = _utc_now()
    try:
        with psycopg.connect(
            host=args.host,
            port=args.port,
            dbname=args.database,
            user=args.user,
            password=args.password,
            sslmode=args.sslmode,
            connect_timeout=10,
            autocommit=True,
        ) as conn:
            with conn.cursor() as cur:
                cur.execute(DDL)
                cur.execute(
                    """
                    INSERT INTO tenants (id, name, created_at)
                    VALUES ('1', 'default', %s)
                    ON CONFLICT (id) DO NOTHING
                    """,
                    (now,),
                )
                cur.execute(
                    """
                    INSERT INTO roles (id, name, created_at)
                    VALUES ('role_admin', 'admin', %s), ('role_developer', 'developer', %s)
                    ON CONFLICT (name) DO NOTHING
                    """,
                    (now, now),
                )
                cur.execute(
                    """
                    INSERT INTO users (id, tenant_id, email, name, password_hash, is_active, created_at)
                    VALUES ('admin', '1', 'admin@fipai.cn', 'Admin', %s, TRUE, %s)
                    ON CONFLICT (tenant_id, email) DO NOTHING
                    """,
                    (_hash_password("admin123456"), now),
                )
                cur.execute(
                    """
                    INSERT INTO user_roles (user_id, role_id, created_at)
                    VALUES ('admin', 'role_admin', %s)
                    ON CONFLICT (user_id, role_id) DO NOTHING
                    """,
                    (now,),
                )
        print("[init] infrastructure auth tables ready")
    except Exception as exc:
        print(f"[init] failed to initialize tables: {exc}", file=sys.stderr)
        return 1

    return 0


if __name__ == "__main__":
    raise SystemExit(main())
