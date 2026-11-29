-- V14: 回填 audit_logs.tenant_uuid（V13 只加了列，存量行还空着）。
--
-- ── 依据链（每一环都是代码/数据库事实，不是推测）────────────────────────
-- 1) console 写审计时，tenant_id 与 tenant_uuid 取自同一个 principal：
--      row.setTenantId(principal.tenantId());
--      row.setTenantUuid(principal.tenantUuid());
--    （console-web/.../audit/service/AuditWriter.java:54-55）
-- 2) principal 的这两个字段来自同一个 JWT 的两个 claim
--    （console-web/.../common/principal/UserPrincipal.java:70-83 fromJwt）
-- 3) Account 签发时两个 claim 取自同一行 membership：
--      tenant_id   = membership.tenant_id
--      tenant_uuid = str(membership.tenant.tenant_uuid)
--    （07Account/accounts/jwt.py:257-258 build_tenant_claims）
-- ⇒ 由 AuditWriter 写出的行，tenant_id 与 tenant_uuid 必然同源；
--   同一行 membership ⇒ 同一个租户行 ⇒ 同一个 uuid。
--
-- ── 映射真值（Account 库 tenants_tenant，2026-11-15 读出）──────────────
--   id | slug           | name    | tenant_uuid
--    1 | fipai-platform | FIP.AI  | 6daf1ce0-7007-407a-8531-2d977daa02fd
--   20 | yunlan-retail  | 云岚零售 | a26709be-c8b2-4e46-980d-4bfb50aebc52
--
-- ── 一处更正（V13 的措辞把两种形态混为一谈）──────────────────────────
-- V13 的注释写「audit_logs.tenant_id 存的是 slug（如 "1"）」—— 不准确。
-- tenant_id 存的是 JWT 的 tenant_id claim，即 tenants_tenant.id 的十进制字符串；
-- id=1 那家租户的 slug 是 fipai-platform，不是 "1"。
-- 两种形态在库里长得一样时不能靠肉眼分，所以本迁移只认 id 形态，
-- 并且只覆盖下面这张显式映射表里列出的 id。
--
-- ── 没有依据的行保持 NULL ───────────────────────────────────────────
-- 没有依据的键比空键更糟 —— 猜出来的键会把两家公司的审计混到一起。
-- 映射表里没有的 tenant_id 一律不动，只报 NOTICE 让人看见。

WITH mapping(tenant_id, tenant_uuid) AS (
    VALUES ('1', '6daf1ce0-7007-407a-8531-2d977daa02fd')
)
UPDATE audit_logs a
   SET tenant_uuid = m.tenant_uuid
  FROM mapping m
 WHERE a.tenant_uuid IS NULL
   AND a.tenant_id = m.tenant_id;

DO $$
DECLARE
    v_backfilled integer;
    v_unmapped   integer;
BEGIN
    SELECT count(*) INTO v_backfilled
      FROM audit_logs
     WHERE tenant_uuid IS NOT NULL;

    SELECT count(*) INTO v_unmapped
      FROM audit_logs
     WHERE tenant_uuid IS NULL
       AND tenant_id IS NOT NULL
       AND tenant_id NOT IN ('1');

    RAISE NOTICE 'V14: audit_logs 中带 tenant_uuid 的行数 = %（映射表外的空键行数 = %）',
                    v_backfilled, v_unmapped;

    IF v_unmapped > 0 THEN
        RAISE NOTICE 'V14: 有 % 行 tenant_uuid 为空且 tenant_id 不在已知映射表内 —— 保持为空（没有依据就不填）', v_unmapped;
    END IF;
END $$;
