-- 2026-08-17 function_detail.owner_type 增加企业级=3
-- 设计：docs/sdd/enterprise/design/2026-08-17-enterprise-skill-create-loop-design.md
ALTER TABLE `function_detail`
  MODIFY COLUMN `owner_type` TINYINT DEFAULT 1
    COMMENT '数据归属：1系统 2个人 3企业';
