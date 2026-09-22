-- [2026-06-09] function_detail 归属 owner_type/owner_id、英文名称 english_name；function_property.process_desc
-- 设计：docs/sdd/digital/design/2026-06-09-function-detail-owner-english-name-design.md
-- 上线顺序：1 function_detail 加列 → 2 回填 → 3 校验（下方 SELECT）→ 4 改索引 → 5 function_property 加列

-- ---------------------------------------------------------------------------
-- 改索引前校验（有结果则勿继续，先人工处理重复数据）
-- ---------------------------------------------------------------------------
-- SELECT owner_type, owner_id, name, COUNT(*) AS cnt
-- FROM function_detail
-- GROUP BY owner_type, owner_id, name
-- HAVING cnt > 1;
--
-- SELECT owner_type, owner_id, english_name, COUNT(*) AS cnt
-- FROM function_detail
-- GROUP BY owner_type, owner_id, english_name
-- HAVING cnt > 1;

-- [2026-06-09] function_detail：加列（在线 DDL，建议低峰；大表请 DBA 评估 ALGORITHM/LOCK）
ALTER TABLE `function_detail`
  ADD COLUMN `english_name` VARCHAR(100) NOT NULL DEFAULT '' COMMENT '英文名称（归属内唯一；用户填写）' AFTER `code`,
  ADD COLUMN `owner_type` TINYINT NOT NULL DEFAULT 1 COMMENT '数据归属类型：1-系统级 2-用户级' AFTER `resource_bind_type`,
  ADD COLUMN `owner_id` VARCHAR(64) NOT NULL DEFAULT '0' COMMENT '归属主体ID：系统级为0，用户级为boId' AFTER `owner_type`;

-- [2026-06-09] function_detail：存量迁移（code 不改，english_name 承接历史业务编码）
UPDATE `function_detail`
  SET `owner_type` = 1,
      `owner_id` = '0',
      `english_name` = `code`;

-- [2026-06-09] function_detail：改 name/english_name 唯一索引（uni_code 保持不变）
ALTER TABLE `function_detail`
  DROP INDEX `uni_name`;

ALTER TABLE `function_detail`
  ADD UNIQUE KEY `uni_owner_english_name` (`owner_type`, `owner_id`, `english_name`),
  ADD UNIQUE KEY `uni_owner_name` (`owner_type`, `owner_id`, `name`),
  ADD INDEX `idx_owner_type_id` (`owner_type`, `owner_id`);

-- [2026-06-09] function_property：技能标准流程 process_desc（Markdown 正文）
ALTER TABLE `function_property`
  ADD COLUMN `process_desc` TEXT NULL COMMENT '技能标准流程描述（初期为 Markdown 正文）' AFTER `introduce`;


-- [2026-06-09] function_detail：技能定义版本 version_type（1 兼容版 / 2 标准版）
ALTER TABLE `function_detail`
    ADD COLUMN `version_type` TINYINT NOT NULL DEFAULT 1
        COMMENT '技能定义版本：1-老版本 2-新版(标准版)'
        AFTER `name`;

