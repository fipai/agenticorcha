-- 2026-08-12 技能/工具/指令企业·集团归属（企业端自维护）
-- 设计：docs/sdd/enterprise/design/2026-08-12-enterprise-gap-decisions.md A-03
-- 约定：0 = 平台历史/未归属；企业端 list 默认只查当前 enterprise_id
-- 归属集团列统一用 group_org_id（command / command_group 的 group_id 仍是分类主键）

-- [2026-08-12] function_detail
SET @db := DATABASE();
SET @exists := (
  SELECT COUNT(1) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = @db AND TABLE_NAME = 'function_detail' AND COLUMN_NAME = 'enterprise_id'
);
SET @sql := IF(@exists = 0,
  'ALTER TABLE `function_detail`
     ADD COLUMN `enterprise_id` BIGINT NOT NULL DEFAULT 0 COMMENT ''归属企业ID，0=平台/未归属'' AFTER `id`,
     ADD COLUMN `group_org_id` BIGINT NOT NULL DEFAULT 0 COMMENT ''归属集团ID，0=未归属'' AFTER `enterprise_id`,
     ADD KEY `idx_fd_enterprise_id` (`enterprise_id`)',
  'SELECT ''skip function_detail enterprise_id'' AS info');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 若早期脚本已加 group_id（归属集团），重命名为 group_org_id
SET @has_gid := (
  SELECT COUNT(1) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = @db AND TABLE_NAME = 'function_detail' AND COLUMN_NAME = 'group_id'
);
SET @has_goid := (
  SELECT COUNT(1) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = @db AND TABLE_NAME = 'function_detail' AND COLUMN_NAME = 'group_org_id'
);
SET @sql := IF(@has_gid > 0 AND @has_goid = 0,
  'ALTER TABLE `function_detail` CHANGE COLUMN `group_id` `group_org_id` BIGINT NOT NULL DEFAULT 0 COMMENT ''归属集团ID，0=未归属''',
  'SELECT ''skip function_detail group_id rename'' AS info');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @has_goid := (
  SELECT COUNT(1) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = @db AND TABLE_NAME = 'function_detail' AND COLUMN_NAME = 'group_org_id'
);
SET @sql := IF(@has_goid = 0,
  'ALTER TABLE `function_detail`
     ADD COLUMN `group_org_id` BIGINT NOT NULL DEFAULT 0 COMMENT ''归属集团ID，0=未归属'' AFTER `enterprise_id`',
  'SELECT ''skip function_detail group_org_id'' AS info');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- [2026-08-12] skill_detail
SET @exists := (
  SELECT COUNT(1) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = @db AND TABLE_NAME = 'skill_detail' AND COLUMN_NAME = 'enterprise_id'
);
SET @sql := IF(@exists = 0,
  'ALTER TABLE `skill_detail`
     ADD COLUMN `enterprise_id` BIGINT NOT NULL DEFAULT 0 COMMENT ''归属企业ID，0=平台/未归属'' AFTER `id`,
     ADD COLUMN `group_org_id` BIGINT NOT NULL DEFAULT 0 COMMENT ''归属集团ID，0=未归属'' AFTER `enterprise_id`,
     ADD KEY `idx_sd_enterprise_id` (`enterprise_id`)',
  'SELECT ''skip skill_detail enterprise_id'' AS info');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @has_gid := (
  SELECT COUNT(1) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = @db AND TABLE_NAME = 'skill_detail' AND COLUMN_NAME = 'group_id'
);
SET @has_goid := (
  SELECT COUNT(1) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = @db AND TABLE_NAME = 'skill_detail' AND COLUMN_NAME = 'group_org_id'
);
SET @sql := IF(@has_gid > 0 AND @has_goid = 0,
  'ALTER TABLE `skill_detail` CHANGE COLUMN `group_id` `group_org_id` BIGINT NOT NULL DEFAULT 0 COMMENT ''归属集团ID，0=未归属''',
  'SELECT ''skip skill_detail group_id rename'' AS info');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @has_goid := (
  SELECT COUNT(1) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = @db AND TABLE_NAME = 'skill_detail' AND COLUMN_NAME = 'group_org_id'
);
SET @sql := IF(@has_goid = 0,
  'ALTER TABLE `skill_detail`
     ADD COLUMN `group_org_id` BIGINT NOT NULL DEFAULT 0 COMMENT ''归属集团ID，0=未归属'' AFTER `enterprise_id`',
  'SELECT ''skip skill_detail group_org_id'' AS info');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- [2026-08-12] command（归属集团 = group_org_id，避免与分类 group_id 冲突）
SET @exists := (
  SELECT COUNT(1) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = @db AND TABLE_NAME = 'command' AND COLUMN_NAME = 'enterprise_id'
);
SET @sql := IF(@exists = 0,
  'ALTER TABLE `command`
     ADD COLUMN `enterprise_id` BIGINT NOT NULL DEFAULT 0 COMMENT ''归属企业ID，0=平台/未归属'' AFTER `id`,
     ADD COLUMN `group_org_id` BIGINT NOT NULL DEFAULT 0 COMMENT ''归属集团ID，0=未归属'' AFTER `enterprise_id`,
     ADD KEY `idx_cmd_enterprise_id` (`enterprise_id`)',
  'SELECT ''skip command enterprise_id'' AS info');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- [2026-08-12] command_group
SET @exists := (
  SELECT COUNT(1) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = @db AND TABLE_NAME = 'command_group' AND COLUMN_NAME = 'enterprise_id'
);
SET @sql := IF(@exists = 0,
  'ALTER TABLE `command_group`
     ADD COLUMN `enterprise_id` BIGINT NOT NULL DEFAULT 0 COMMENT ''归属企业ID，0=平台/未归属'' AFTER `group_id`,
     ADD COLUMN `group_org_id` BIGINT NOT NULL DEFAULT 0 COMMENT ''归属集团ID，0=未归属'' AFTER `enterprise_id`,
     ADD KEY `idx_cg_enterprise_id` (`enterprise_id`)',
  'SELECT ''skip command_group enterprise_id'' AS info');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;
