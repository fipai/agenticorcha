#!/usr/bin/env python3
from __future__ import annotations

import argparse
import sys

import psycopg


DDL = """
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
);
CREATE INDEX IF NOT EXISTS idx_agents_tenant_id ON agents(tenant_id);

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
);
CREATE INDEX IF NOT EXISTS idx_workflows_tenant_id ON workflows(tenant_id);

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
);
CREATE INDEX IF NOT EXISTS idx_triggers_tenant_id ON triggers(tenant_id);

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
);

CREATE TABLE IF NOT EXISTS runtime_module_configs (
    id BIGSERIAL PRIMARY KEY,
    tenant_id TEXT NOT NULL,
    module_name TEXT NOT NULL,
    config JSONB NOT NULL DEFAULT '{}'::jsonb,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    UNIQUE(tenant_id, module_name)
);
"""


def main() -> int:
    p = argparse.ArgumentParser(description="Initialize AppBuilder PostgreSQL database and tables")
    p.add_argument("--host", required=True)
    p.add_argument("--port", type=int, default=5432)
    p.add_argument("--user", required=True)
    p.add_argument("--password", required=True)
    p.add_argument("--admin-db", default="postgres")
    p.add_argument("--database", default="fipai_appbuilder")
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
        print("[init] appbuilder tables ready")
    except Exception as exc:
        print(f"[init] failed to initialize tables: {exc}", file=sys.stderr)
        return 1

    return 0


if __name__ == "__main__":
    raise SystemExit(main())
