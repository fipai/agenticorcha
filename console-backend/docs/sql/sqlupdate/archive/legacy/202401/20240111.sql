-- 增加in_parameters 解析结果
ALTER TABLE skill_detail ADD COLUMN `in_parameters_analysis` text  NULL COMMENT '请求参数解析结果' AFTER `in_parameters`