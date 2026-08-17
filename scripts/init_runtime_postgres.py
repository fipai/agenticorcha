#!/usr/bin/env python3
from __future__ import annotations

import argparse
import sys

import psycopg


def main() -> int:
    p = argparse.ArgumentParser(description='Initialize RuntimeEngine PostgreSQL database and tables')
    p.add_argument('--host', required=True)
    p.add_argument('--port', type=int, default=5432)
    p.add_argument('--user', required=True)
    p.add_argument('--password', required=True)
    p.add_argument('--admin-db', default='postgres', help='admin database used to create target db')
    p.add_argument('--database', default='fipai_runtime', help='target runtime database')
    p.add_argument('--sslmode', default='require')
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
                cur.execute('SELECT 1 FROM pg_database WHERE datname = %s', (args.database,))
                exists = cur.fetchone() is not None
                if not exists:
                    cur.execute(f'CREATE DATABASE "{args.database}"')
                    print(f'[init] created database: {args.database}')
                else:
                    print(f'[init] database exists: {args.database}')
    except Exception as exc:
        print(f'[init] failed to create/check database: {exc}', file=sys.stderr)
        return 1

    ddl = """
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
                cur.execute(ddl)
        print('[init] runtime tables ready')
    except Exception as exc:
        print(f'[init] failed to initialize tables: {exc}', file=sys.stderr)
        return 1

    return 0


if __name__ == '__main__':
    raise SystemExit(main())
