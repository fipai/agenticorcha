CREATE INDEX IF NOT EXISTS idx_business_deliverables_tenant_status_created
    ON business_deliverables(tenant_id, status, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_business_deliverables_tenant_name
    ON business_deliverables(tenant_id, name);
