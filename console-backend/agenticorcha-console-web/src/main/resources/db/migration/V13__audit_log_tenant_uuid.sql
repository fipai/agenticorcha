-- 审计日志补跨产品租户键 tenant_uuid。
--
-- audit_logs.tenant_id 存的是 slug（如 "1"），只在 console 库里有意义；
-- 跨产品审计汇总要靠同一个租户标识对齐各产品的表，而那个标识是
-- JWT 里的 tenant_uuid claim（契约层 schemas/jwt-claims.schema.json 的必填项）。
--
-- 用 VARCHAR(64) 而不是 UUID 类型：开发/模拟环境的 tenant_uuid 未必是
-- UUID 形态，真正的 UUID 校验放在提交审批那一刻做
-- （与 task_definitions.tenant_uuid / task_runs.tenant_uuid 保持同一口径）。
--
-- 存量不填：audit_logs 里只有 slug，从 slug 推不出 UUID，
-- 没有依据的键比空键更糟 —— 猜出来的键会把两家公司的审计混到一起。

ALTER TABLE audit_logs ADD COLUMN IF NOT EXISTS tenant_uuid VARCHAR(64);

COMMENT ON COLUMN audit_logs.tenant_uuid IS '跨产品统一租户键（JWT tenant_uuid claim）';
