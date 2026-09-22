-- [2026-07-13] function_detail：数据集取数方式 dataset_fetch_mode
ALTER TABLE `function_detail`
  ADD COLUMN `dataset_fetch_mode` TINYINT NOT NULL DEFAULT 1
    COMMENT '数据集取数方式：1-原接口(数据集) 2-DataHub'
    AFTER `resource_bind_type`;

-- [2026-07-13] 中文名称唯一：同归属下允许「同名 + 不同取数方式」（英文名称仍靠 -datahub 区分）
ALTER TABLE `function_detail`
  DROP INDEX `uni_owner_name`,
  ADD UNIQUE KEY `uni_owner_name_fetch_mode` (`owner_type`, `owner_id`, `name`, `dataset_fetch_mode`);
