-- AgenticOrcha P0 task center domain.
CREATE TABLE IF NOT EXISTS task_definitions (
    id                  UUID PRIMARY KEY,
    tenant_id           VARCHAR(64) NOT NULL,
    name                VARCHAR(128) NOT NULL,
    goal                TEXT NOT NULL,
    task_type           VARCHAR(32) NOT NULL,
    trigger_type        VARCHAR(32) NOT NULL DEFAULT 'MANUAL',
    status              VARCHAR(32) NOT NULL DEFAULT 'DRAFT',
    agent_id            VARCHAR(64) NOT NULL,
    input_spec          TEXT,
    deliverable_specs   TEXT NOT NULL,
    execution_policy    TEXT,
    created_by          VARCHAR(64),
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_task_definitions_tenant_status
    ON task_definitions(tenant_id, status);
CREATE INDEX IF NOT EXISTS idx_task_definitions_tenant_created
    ON task_definitions(tenant_id, created_at DESC);

CREATE TABLE IF NOT EXISTS task_runs (
    id                  UUID PRIMARY KEY,
    tenant_id           VARCHAR(64) NOT NULL,
    task_definition_id  UUID NOT NULL REFERENCES task_definitions(id),
    status              VARCHAR(32) NOT NULL,
    idempotency_key     VARCHAR(256) NOT NULL,
    trigger_source      VARCHAR(64) NOT NULL,
    agent_version       VARCHAR(128),
    started_at          TIMESTAMPTZ,
    completed_at        TIMESTAMPTZ,
    error_code          VARCHAR(64),
    error_message       TEXT,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE(tenant_id, idempotency_key)
);

CREATE INDEX IF NOT EXISTS idx_task_runs_tenant_status
    ON task_runs(tenant_id, status);
CREATE INDEX IF NOT EXISTS idx_task_runs_task_created
    ON task_runs(task_definition_id, created_at DESC);

CREATE TABLE IF NOT EXISTS task_step_runs (
    id                  UUID PRIMARY KEY,
    tenant_id           VARCHAR(64) NOT NULL,
    task_run_id         UUID NOT NULL REFERENCES task_runs(id) ON DELETE CASCADE,
    step_index          INTEGER NOT NULL,
    name                VARCHAR(128) NOT NULL,
    status              VARCHAR(32) NOT NULL,
    input_payload       TEXT,
    output_payload      TEXT,
    error_code          VARCHAR(64),
    error_message       TEXT,
    started_at          TIMESTAMPTZ,
    completed_at        TIMESTAMPTZ,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE(task_run_id, step_index)
);

CREATE INDEX IF NOT EXISTS idx_task_step_runs_run_order
    ON task_step_runs(task_run_id, step_index);

CREATE TABLE IF NOT EXISTS deliverable_specs (
    id                  UUID PRIMARY KEY,
    tenant_id           VARCHAR(64) NOT NULL,
    task_definition_id  UUID NOT NULL REFERENCES task_definitions(id) ON DELETE CASCADE,
    type                VARCHAR(32) NOT NULL,
    name                VARCHAR(128) NOT NULL,
    required            BOOLEAN NOT NULL DEFAULT TRUE,
    format              VARCHAR(64),
    quality_rules       TEXT,
    destinations        TEXT,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_deliverable_specs_task
    ON deliverable_specs(task_definition_id);

CREATE TABLE IF NOT EXISTS business_deliverables (
    id                  UUID PRIMARY KEY,
    tenant_id           VARCHAR(64) NOT NULL,
    task_run_id         UUID NOT NULL REFERENCES task_runs(id) ON DELETE CASCADE,
    spec_id             UUID REFERENCES deliverable_specs(id),
    type                VARCHAR(32) NOT NULL,
    name                VARCHAR(128) NOT NULL,
    version             VARCHAR(64),
    status              VARCHAR(32) NOT NULL,
    quality_status      VARCHAR(32),
    artifact_id         VARCHAR(128),
    resource_uri        TEXT,
    metadata            TEXT,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_business_deliverables_run
    ON business_deliverables(task_run_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_business_deliverables_tenant_type
    ON business_deliverables(tenant_id, type);
