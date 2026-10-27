CREATE TABLE IF NOT EXISTS platform_settings (
    id          UUID PRIMARY KEY,
    tenant_id   VARCHAR(64) NOT NULL,
    category    VARCHAR(32) NOT NULL,
    setting_key VARCHAR(64) NOT NULL,
    enabled     BOOLEAN NOT NULL DEFAULT FALSE,
    endpoint    TEXT,
    target      TEXT,
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at  TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    UNIQUE (tenant_id, category, setting_key)
);

CREATE INDEX IF NOT EXISTS idx_platform_settings_tenant_category
    ON platform_settings(tenant_id, category);
