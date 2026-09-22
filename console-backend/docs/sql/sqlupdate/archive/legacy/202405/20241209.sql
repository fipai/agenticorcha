-- 新增数字人开启流式配置开关
alter table  digital_human ADD COLUMN  `flow_reply` tinyint(1)  NULL DEFAULT '0' COMMENT '是否开启流式回复' After  temperature;
-- 工作流地址
alter table  expert_mindset_detail ADD COLUMN  `skill_stream_url` varchar(100)  NULL DEFAULT '' COMMENT '工作流地址' After  skill_stream;

-- 3D形象（图片类型）
alter table  digital_human ADD COLUMN  `picture_url` varchar(200)  NULL DEFAULT '' COMMENT '3D形象--图片地址' After  image_url;


-- 主题色
alter table  human_appearance ADD COLUMN  `theme` varchar(30)  NULL DEFAULT '' COMMENT '主题色' After  reply_background_color;
-- 更新字段长度
ALTER TABLE expert_mindset_detail MODIFY skill_stream_url VARCHAR(200) comment '工作流地址';