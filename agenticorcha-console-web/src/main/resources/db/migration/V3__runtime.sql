-- AgenticOrchaConsole Phase 5 — runtime schema
-- Owners: backend-runtime. Adds runtime_logs for the runtime-logs page.
-- Only runtime-logs is self-managed in Phase 5; the other 5 pages aggregate
-- from fip or existing chat-service Services and need no new tables.

CREATE TABLE IF NOT EXISTS runtime_logs (
    id              UUID PRIMARY KEY,
    tenant_id       VARCHAR(64) NOT NULL,
    timestamp       TIMESTAMP WITH TIME ZONE NOT NULL,
    level           VARCHAR(16) NOT NULL,
    agent_id        VARCHAR(64),
    skill_id        VARCHAR(64),
    message         TEXT,
    stack_trace     TEXT,
    context         TEXT
);

CREATE INDEX IF NOT EXISTS idx_runtime_logs_tenant_ts ON runtime_logs(tenant_id, timestamp DESC);
CREATE INDEX IF NOT EXISTS idx_runtime_logs_level ON runtime_logs(level);
CREATE INDEX IF NOT EXISTS idx_runtime_logs_agent ON runtime_logs(agent_id);