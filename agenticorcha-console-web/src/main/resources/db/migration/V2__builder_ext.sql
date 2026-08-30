-- AgenticOrchaConsole Phase 4 — builder-ext schema
-- Owners: backend-builder-data. Adds console_components + console_workflows
-- for the self-managed components / workflows pages.
-- Other Phase 4 pages (datasets / knowledge / triggers / scheduler) proxy
-- fip or chat-service scheduler and do not need new tables.

CREATE TABLE IF NOT EXISTS console_components (
    id              UUID PRIMARY KEY,
    tenant_id       VARCHAR(64) NOT NULL,
    name            VARCHAR(128) NOT NULL,
    type            VARCHAR(32) NOT NULL,
    category        VARCHAR(64),
    content         TEXT,
    description     TEXT,
    tags            TEXT,
    published       BOOLEAN NOT NULL DEFAULT FALSE,
    author          VARCHAR(64),
    created_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_console_components_tenant ON console_components(tenant_id);
CREATE INDEX IF NOT EXISTS idx_console_components_type ON console_components(type);

CREATE TABLE IF NOT EXISTS console_workflows (
    id              UUID PRIMARY KEY,
    tenant_id       VARCHAR(64) NOT NULL,
    name            VARCHAR(128) NOT NULL,
    description     TEXT,
    nodes           TEXT NOT NULL,
    edges           TEXT NOT NULL,
    entry_node_id   VARCHAR(64),
    published       BOOLEAN NOT NULL DEFAULT FALSE,
    created_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_console_workflows_tenant ON console_workflows(tenant_id);