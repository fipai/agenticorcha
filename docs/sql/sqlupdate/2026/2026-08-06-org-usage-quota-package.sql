-- 2026-08-06 多配额包：org_usage_quota_package + org_usage_quota_config.package_id
-- 设计：docs/sdd/privatization/design/2026-08-06-multi-quota-package-design.md
-- 说明：
--   1) 配额包可同作用域并存多条，不再对 (scope_type, scope_id) 做唯一约束
--   2) scheme 创建后不可改；改方案须关旧包 + 新建包
--   3) 配置行仅挂 TOTAL；package_id 关联包；activation_id 保留兼容旧链路
--   4) 存量迁移见文末注释（按需执行）
--   5) 新建库：package_id 已写入 2026-08-06-privatization-open-quota-config.sql 完整建表；
--      本文件 ALTER 段仅供已建旧表补列（可重复执行）

-- [2026-08-06] 配额包主表
CREATE TABLE IF NOT EXISTS `org_usage_quota_package` (
  `id`                      BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  `product_activation_id`   BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '关联产品开通；购买可为空(0)',
  `scope_type`              VARCHAR(16)  NOT NULL COMMENT 'GROUP / ENTERPRISE',
  `scope_id`                VARCHAR(64)  NOT NULL COMMENT '集团ID或企业ID',
  `scope_name`              VARCHAR(128) NOT NULL DEFAULT '' COMMENT '名称快照',
  `parent_group_id`         VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '企业开通时冗余所属集团',
  `scheme`                  VARCHAR(16)  NOT NULL COMMENT 'REQUEST / TOKEN；创建后不可改',
  `priority`                INT          NOT NULL DEFAULT 100 COMMENT '数值越小优先级越高',
  `status`                  TINYINT      NOT NULL DEFAULT 1 COMMENT '1有效 0已关闭',
  `valid_until`             DATETIME     NULL COMMENT 'NULL=永久；非空=截止时刻（含当日）',
  `source`                  VARCHAR(16)  NOT NULL DEFAULT 'PLATFORM' COMMENT 'PLATFORM / PURCHASE / TRIAL',
  `external_order_no`       VARCHAR(128) NOT NULL DEFAULT '' COMMENT '购买单号或平台授额单号',
  `remark`                  VARCHAR(255) NOT NULL DEFAULT '' COMMENT '备注',
  `activated_by`            BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '开通操作人',
  `activated_by_name`       VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '开通人姓名快照',
  `activated_at`            DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '开通时间',
  `create_by`               BIGINT UNSIGNED NOT NULL DEFAULT 0,
  `update_by`               BIGINT UNSIGNED NOT NULL DEFAULT 0,
  `create_time`             DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time`             DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_scope_status_priority` (`scope_type`, `scope_id`, `status`, `priority`),
  KEY `idx_product_activation` (`product_activation_id`),
  KEY `idx_valid_until` (`valid_until`),
  KEY `idx_source_external_order` (`source`, `external_order_no`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='集团/企业用量配额包（多包并存）';

-- 说明：购买幂等 (source, external_order_no) 由应用层在 external_order_no 非空时校验；
-- 空单号（平台授额）不做库级 UNIQUE，避免多条 PLATFORM 空串互斥。

-- [2026-08-06] 旧表补 package_id（新建库已在完整建表中含此列，此处幂等跳过）
SET @col_exists := (
  SELECT COUNT(1) FROM information_schema.columns
  WHERE table_schema = DATABASE() AND table_name = 'org_usage_quota_config' AND column_name = 'package_id'
);
SET @sql := IF(
  @col_exists = 0,
  'ALTER TABLE `org_usage_quota_config` ADD COLUMN `package_id` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT ''关联 org_usage_quota_package.id；0=未迁移旧行'' AFTER `activation_id`',
  'SELECT 1'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @idx_exists := (
  SELECT COUNT(1) FROM information_schema.statistics
  WHERE table_schema = DATABASE() AND table_name = 'org_usage_quota_config' AND index_name = 'idx_package_id'
);
SET @sql := IF(
  @idx_exists = 0,
  'ALTER TABLE `org_usage_quota_config` ADD KEY `idx_package_id` (`package_id`)',
  'SELECT 1'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ---------------------------------------------------------------------------
-- 可选迁移（best-effort，按需取消注释后执行）：
-- 存量 org_usage_activation → 配额包；TOTAL 行挂到 package_id。
-- 若同一 activation 同时有 REQUEST_COUNT 与 TOKEN_TOTAL 的 TOTAL 行，拆成两包。
-- ---------------------------------------------------------------------------
/*
-- 1) REQUEST 包（有 REQUEST_COUNT + TOTAL）
INSERT INTO org_usage_quota_package (
  product_activation_id, scope_type, scope_id, scope_name, parent_group_id,
  scheme, priority, status, valid_until, source, external_order_no, remark,
  activated_by, activated_by_name, activated_at, create_by, update_by, create_time, update_time
)
SELECT
  a.product_activation_id, a.scope_type, a.scope_id, a.scope_name, a.parent_group_id,
  'REQUEST', 100, a.status, NULL, 'PLATFORM',
  IF(a.external_order_no = '', CONCAT('MIG-REQ-', a.id), CONCAT(a.external_order_no, '-REQ')),
  CONCAT('migrated from activation ', a.id),
  a.activated_by, a.activated_by_name, a.activated_at, a.create_by, a.update_by, a.create_time, a.update_time
FROM org_usage_activation a
WHERE EXISTS (
  SELECT 1 FROM org_usage_quota_config c
  WHERE c.activation_id = a.id AND c.metric_type = 'REQUEST_COUNT' AND c.window_kind = 'TOTAL'
)
AND NOT EXISTS (
  SELECT 1 FROM org_usage_quota_package p
  WHERE p.scope_type = a.scope_type AND p.scope_id = a.scope_id AND p.scheme = 'REQUEST'
    AND p.remark LIKE CONCAT('migrated from activation ', a.id, '%')
);

-- 2) TOKEN 包（有 TOKEN_TOTAL + TOTAL）
INSERT INTO org_usage_quota_package (
  product_activation_id, scope_type, scope_id, scope_name, parent_group_id,
  scheme, priority, status, valid_until, source, external_order_no, remark,
  activated_by, activated_by_name, activated_at, create_by, update_by, create_time, update_time
)
SELECT
  a.product_activation_id, a.scope_type, a.scope_id, a.scope_name, a.parent_group_id,
  'TOKEN', 110, a.status, NULL, 'PLATFORM',
  IF(a.external_order_no = '', CONCAT('MIG-TOK-', a.id), CONCAT(a.external_order_no, '-TOK')),
  CONCAT('migrated from activation ', a.id),
  a.activated_by, a.activated_by_name, a.activated_at, a.create_by, a.update_by, a.create_time, a.update_time
FROM org_usage_activation a
WHERE EXISTS (
  SELECT 1 FROM org_usage_quota_config c
  WHERE c.activation_id = a.id AND c.metric_type = 'TOKEN_TOTAL' AND c.window_kind = 'TOTAL'
)
AND NOT EXISTS (
  SELECT 1 FROM org_usage_quota_package p
  WHERE p.scope_type = a.scope_type AND p.scope_id = a.scope_id AND p.scheme = 'TOKEN'
    AND p.remark LIKE CONCAT('migrated from activation ', a.id, '%')
);

-- 3) 回填 package_id（REQUEST）
UPDATE org_usage_quota_config c
INNER JOIN org_usage_activation a ON a.id = c.activation_id
INNER JOIN org_usage_quota_package p
  ON p.scope_type = a.scope_type AND p.scope_id = a.scope_id AND p.scheme = 'REQUEST'
 AND p.remark LIKE CONCAT('migrated from activation ', a.id, '%')
SET c.package_id = p.id
WHERE c.metric_type = 'REQUEST_COUNT' AND c.window_kind = 'TOTAL' AND c.package_id = 0;

-- 4) 回填 package_id（TOKEN）
UPDATE org_usage_quota_config c
INNER JOIN org_usage_activation a ON a.id = c.activation_id
INNER JOIN org_usage_quota_package p
  ON p.scope_type = a.scope_type AND p.scope_id = a.scope_id AND p.scheme = 'TOKEN'
 AND p.remark LIKE CONCAT('migrated from activation ', a.id, '%')
SET c.package_id = p.id
WHERE c.metric_type = 'TOKEN_TOTAL' AND c.window_kind = 'TOTAL' AND c.package_id = 0;

-- 5) 迁移完成后可加唯一键（确认 package_id>0 且无重复后再执行）
-- ALTER TABLE org_usage_quota_config
--   ADD UNIQUE KEY `uk_package_metric_window` (`package_id`, `metric_type`, `window_kind`);
*/

