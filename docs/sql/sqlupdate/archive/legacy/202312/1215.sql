-- 增加技能id
ALTER TABLE digital_skills ADD COLUMN `detail_id`  BIGINT  DEFAULT  0 COMMENT '技能id' AFTER `human_id`