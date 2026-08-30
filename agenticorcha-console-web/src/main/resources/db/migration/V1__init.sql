-- AgenticOrchaConsole Phase 1 — minimal skeleton schema
-- Owners: backend-scaffold (T-1.8). Subsequent domains (builder/runtime/platform) add V2__*.sql.

CREATE TABLE IF NOT EXISTS tenants (
    id          UUID         PRIMARY KEY,
    name        TEXT         NOT NULL,
    status      TEXT         NOT NULL,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS users (
    id          UUID         PRIMARY KEY,
    tenant_id   UUID         REFERENCES tenants(id),
    username    TEXT         NOT NULL UNIQUE,
    email       TEXT,
    status      TEXT         NOT NULL DEFAULT 'ACTIVE',
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_users_tenant ON users(tenant_id);

CREATE TABLE IF NOT EXISTS audit_logs (
    id              BIGSERIAL    PRIMARY KEY,
    tenant_id       UUID,
    user_id         UUID,
    action          TEXT         NOT NULL,
    resource_type   TEXT,
    resource_id     TEXT,
    details         JSONB,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_audit_tenant_created ON audit_logs(tenant_id, created_at DESC);
