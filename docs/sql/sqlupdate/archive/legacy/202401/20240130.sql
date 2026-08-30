-- 增加排序 解析结果
ALTER TABLE skill_detail ADD COLUMN  sort INT(11)  NULL DEFAULT 0  COMMENT '排序' AFTER `analyze_output_example`


-- 20240320
 -- 增加索引
ALTER TABLE chat_stage_list  ADD INDEX idx_round_timestamp (message_round, start_timestamp);
ALTER TABLE chat_stage_detail  ADD INDEX idx_list_id (list_id);

-- 20240327
ALTER TABLE chat_stage_list ADD COLUMN human_name VARCHAR(20) DEFAULT '' COMMENT '数字人名称' AFTER question_id;
ALTER TABLE chat_stage_list ADD COLUMN human_code VARCHAR(25) DEFAULT '' COMMENT '数字人识别码' AFTER question_id;

-- 2024 04 23
-- 新增字段skill_type
ALTER TABLE `skill_detail` ADD COLUMN skill_type VARCHAR(50) DEFAULT '' COMMENT '技能类型' AFTER `name`;

