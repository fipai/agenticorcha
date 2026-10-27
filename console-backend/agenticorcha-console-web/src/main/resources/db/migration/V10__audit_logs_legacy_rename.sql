-- V1 建的是 legacy audit_logs(有 created_at,没有 timestamp)。
-- V4 建的是 JPA 实体期望的 UUID + timestamp 形态。
-- 存量库里 legacy 表还在,CREATE TABLE IF NOT EXISTS audit_logs 会直接跳过,
-- 于是 JPA 期望的 timestamp 列不存在 —— 审计接口一查就报 column "timestamp" does not exist。
--
-- 注意:这段逻辑原先被塞进 V4__platform.sql,改了已应用的迁移文件会让 Flyway
-- 校验和不匹配(线上 jar 里 V4 的 checksum 对不上,容器直接起不来)。
-- 所以放这里,V4 保持与线上已应用版本逐字节一致。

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
