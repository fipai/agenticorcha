
-- [2026-07-16] skill_detail 增加全局唯一 code（Tool Proxy toolCode）
-- 关联设计：docs/sdd/action/design/2026-07-16-tool-auth-in-parameters-from-token-and-skill-code-design.md

ALTER TABLE `skill_detail`
  ADD COLUMN `code` VARCHAR(64) NOT NULL DEFAULT '' COMMENT '工具唯一编码（Proxy toolCode）' AFTER `name`;

-- 历史回填：默认 tool_{id}
UPDATE `skill_detail`
SET `code` = CONCAT('tool_', `id`)
WHERE `code` = '' OR `code` IS NULL;

-- 试点 goodsSearch#5191
UPDATE `skill_detail`
SET `code` = 'goods_search'
WHERE `id` = 5191;

-- 唯一索引（须在回填完成后执行）
ALTER TABLE `skill_detail`
  ADD UNIQUE KEY `uk_skill_detail_code` (`code`);
