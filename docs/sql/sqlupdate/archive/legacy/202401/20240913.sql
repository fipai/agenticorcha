-- 日志增加通道名称
ALTER TABLE chat_stage_detail ADD COLUMN `channel_index` int(11)  NULL default  -1 COMMENT '消息通道  0:解答型 1:分析型 2:规则型 3:Dify 4:Kimi 5:Report 6:猪小慧2.0' AFTER `question_id`;
-- 增加voice_code字段
ALTER TABLE  digital_human ADD COLUMN `voice_code` varchar(50)  NULL default  '' COMMENT 'voice code' AFTER `voice`;

-- 日志增加conversation_id字段
ALTER TABLE chat_stage_detail ADD COLUMN `conversation_id` varchar(50)  NULL default  '' COMMENT '会话Id' AFTER `question_id`;


-- 日志详情增加数字人code和name字段
ALTER TABLE chat_stage_detail ADD COLUMN `human_code` varchar(25)  NULL default  '' COMMENT '数字人识别码' AFTER `conversation_id`;
ALTER TABLE chat_stage_detail ADD COLUMN `human_name` varchar(25)  NULL default  '' COMMENT '数字人名称' AFTER `human_code`;

-- 日志列表增加用户姓名和icon
ALTER TABLE chat_stage_list ADD COLUMN `user_name` varchar(25)  NULL default  '' COMMENT '人员名称' AFTER `bo_id`;
ALTER TABLE chat_stage_list ADD COLUMN `user_icon` varchar(100)  NULL default  '' COMMENT '人员icon' AFTER `user_name`;