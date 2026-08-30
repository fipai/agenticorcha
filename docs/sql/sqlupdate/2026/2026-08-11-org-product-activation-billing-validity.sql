-- 2026-08-11 org_product_activation 增加免费/付费、开通天数、有效期、开通人
-- 设计：docs/sdd/privatization/design/2026-08-11-org-product-activation-billing-validity.md
-- 说明：
--   1) 已建旧表用本脚本幂等补列
--   2) 新建库直接用 2026-08-06-privatization-open-quota-config.sql 完整建表（已含本批字段），无需再跑本脚本

-- [2026-08-11] is_free
SET @col_exists := (
  SELECT COUNT(1) FROM information_schema.columns
  WHERE table_schema = DATABASE() AND table_name = 'org_product_activation' AND column_name = 'is_free'
);
SET @sql := IF(
  @col_exists = 0,
  'ALTER TABLE `org_product_activation` ADD COLUMN `is_free` TINYINT NOT NULL DEFAULT 1 COMMENT ''1免费 0付费/计期'' AFTER `external_order_no`',
  'SELECT 1'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- [2026-08-11] trial_day
SET @col_exists := (
  SELECT COUNT(1) FROM information_schema.columns
  WHERE table_schema = DATABASE() AND table_name = 'org_product_activation' AND column_name = 'trial_day'
);
SET @sql := IF(
  @col_exists = 0,
  'ALTER TABLE `org_product_activation` ADD COLUMN `trial_day` INT NOT NULL DEFAULT 0 COMMENT ''开通天数快照；免费为0'' AFTER `is_free`',
  'SELECT 1'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- [2026-08-11] valid_until
SET @col_exists := (
  SELECT COUNT(1) FROM information_schema.columns
  WHERE table_schema = DATABASE() AND table_name = 'org_product_activation' AND column_name = 'valid_until'
);
SET @sql := IF(
  @col_exists = 0,
  'ALTER TABLE `org_product_activation` ADD COLUMN `valid_until` DATETIME NULL COMMENT ''NULL=永久；非空=截止时刻（含当日）'' AFTER `trial_day`',
  'SELECT 1'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- [2026-08-11] customer_id
SET @col_exists := (
  SELECT COUNT(1) FROM information_schema.columns
  WHERE table_schema = DATABASE() AND table_name = 'org_product_activation' AND column_name = 'customer_id'
);
SET @sql := IF(
  @col_exists = 0,
  'ALTER TABLE `org_product_activation` ADD COLUMN `customer_id` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT ''开通人用户中心ID（应用市场customerId）'' AFTER `valid_until`',
  'SELECT 1'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- [2026-08-11] idx_valid_until
SET @idx_exists := (
  SELECT COUNT(1) FROM information_schema.statistics
  WHERE table_schema = DATABASE() AND table_name = 'org_product_activation' AND index_name = 'idx_valid_until'
);
SET @sql := IF(
  @idx_exists = 0,
  'ALTER TABLE `org_product_activation` ADD KEY `idx_valid_until` (`valid_until`)',
  'SELECT 1'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- [2026-08-11] idx_is_free
SET @idx_exists := (
  SELECT COUNT(1) FROM information_schema.statistics
  WHERE table_schema = DATABASE() AND table_name = 'org_product_activation' AND index_name = 'idx_is_free'
);
SET @sql := IF(
  @idx_exists = 0,
  'ALTER TABLE `org_product_activation` ADD KEY `idx_is_free` (`is_free`)',
  'SELECT 1'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;
