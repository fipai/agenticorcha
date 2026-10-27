-- AgenticOrchaConsole Phase 6 — platform schema
-- Owners: backend-platform. Adds 4 tables for the remaining 7 pages of the 27-page
-- migration: runtime-versions, platform-users, platform-tenants, platform-permissions
-- (roles), and platform-audit (audit_logs).
--
-- Notes (mirrors Phase 4 §6.2 + Phase 5 §6.2 design point):
--   * roles / permissions / before / after stored as TEXT (JSON-serialized string).
--     Wire contract does not need array-in-array queries; JSONB↔String deferred
--     to keep alignment with chat-service `core` JPA dependency graph.
--   * Soft-delete on platform_tenants: 30-day retention window is enforced at
--     service layer (tenant is hidden from list/get but kept for audit + restore).

CREATE TABLE IF NOT EXISTS platform_users (
    id              UUID PRIMARY KEY,
    tenant_id       VARCHAR(64) NOT NULL,
    username        VARCHAR(64) NOT NULL,
    email           VARCHAR(128),
    roles           TEXT,
    status          VARCHAR(16) NOT NULL,
    password_hash   VARCHAR(256),
    last_login_at   TIMESTAMP WITH TIME ZONE,
    created_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    UNIQUE(tenant_id, username)
);

CREATE INDEX IF NOT EXISTS idx_platform_users_tenant ON platform_users(tenant_id);
CREATE INDEX IF NOT EXISTS idx_platform_users_status ON platform_users(status);

CREATE TABLE IF NOT EXISTS platform_tenants (
    id                  UUID PRIMARY KEY,
    name                VARCHAR(128) NOT NULL,
    subscription_tier   VARCHAR(32),
    agent_limit         INTEGER NOT NULL DEFAULT 10,
    token_quota         BIGINT NOT NULL DEFAULT 1000000,
    token_used          BIGINT NOT NULL DEFAULT 0,
    deleted             BOOLEAN NOT NULL DEFAULT FALSE,
    deleted_at          TIMESTAMP WITH TIME ZONE,
    created_at          TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_platform_tenants_deleted ON platform_tenants(deleted);

CREATE TABLE IF NOT EXISTS platform_roles (
    id              UUID PRIMARY KEY,
    tenant_id       VARCHAR(64),
    name            VARCHAR(64) NOT NULL,
    permissions     TEXT,
    created_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_platform_roles_tenant ON platform_roles(tenant_id);

-- V1 created a legacy audit_logs shape. Preserve it before creating the V4
-- UUID-based audit model expected by the JPA entity.
DO $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = current_schema()
          AND table_name = 'audit_logs'
          AND column_name = 'created_at'
    ) AND NOT EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = current_schema()
          AND table_name = 'audit_logs'
          AND column_name = 'timestamp'
    ) THEN
        ALTER TABLE audit_logs RENAME TO audit_logs_legacy;
    END IF;
END $$;

CREATE TABLE IF NOT EXISTS audit_logs (
    id              UUID PRIMARY KEY,
    timestamp       TIMESTAMP WITH TIME ZONE NOT NULL,
    actor_id        VARCHAR(64) NOT NULL,
    actor_name      VARCHAR(128),
    action          VARCHAR(64) NOT NULL,
    resource        VARCHAR(64),
    resource_id     VARCHAR(64),
    tenant_id       VARCHAR(64),
    before_state    TEXT,
    after_state     TEXT,
    ip_address      VARCHAR(64),
    user_agent      VARCHAR(256)
);

CREATE INDEX IF NOT EXISTS idx_audit_logs_ts ON audit_logs("timestamp" DESC);
CREATE INDEX IF NOT EXISTS idx_audit_logs_actor ON audit_logs(actor_id);
CREATE INDEX IF NOT EXISTS idx_audit_logs_resource ON audit_logs(resource, resource_id);
CREATE INDEX IF NOT EXISTS idx_audit_logs_tenant ON audit_logs(tenant_id);

-- Phase 6 runtime-versions table (fix for missing CREATE — JPA entity
-- RuntimeVersion expects runtime_versions but no prior SQL created it).
CREATE TABLE IF NOT EXISTS runtime_versions (
    id              UUID PRIMARY KEY,
    agent_id        VARCHAR(64) NOT NULL,
    version         VARCHAR(64) NOT NULL,
    compatibility   VARCHAR(16) NOT NULL,
    active          BOOLEAN NOT NULL DEFAULT TRUE,
    released_at     TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    author          VARCHAR(64)
);
CREATE INDEX IF NOT EXISTS idx_runtime_versions_agent ON runtime_versions(agent_id);
CREATE INDEX IF NOT EXISTS idx_runtime_versions_active ON runtime_versions(active);
