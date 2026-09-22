
-- 新增知识库类型
ALTER TABLE knowledge_base ADD COLUMN `base_type` int(1)  NULL DEFAULT  1 COMMENT '知识库类型 1:自建知识库 2：ragflow' AFTER `knowledge_title`;
-- 新增知识库类型
ALTER TABLE digital_knowledge ADD COLUMN `base_type` INT(1)  NULL DEFAULT  1 COMMENT '知识库类型 1:自建知识库 2：ragflow' AFTER `knowledge_name`;
-- 新增创建知识库返回的id
ALTER TABLE knowledge_base ADD COLUMN `business_id` varchar(64)  NULL DEFAULT  '' COMMENT '创建知识库三方返回的id' AFTER `knowledge_title`;
-- 新增知识库类型
ALTER TABLE digital_human ADD COLUMN `knowledge_type` int(1)  NULL DEFAULT  1 COMMENT '知识库类型 1:自建知识库 2：ragflow' AFTER `message_link`;


-- time: 2024-12-13 14:08:00
-- 常用问题背景色
alter table human_appearance ADD COLUMN  `common_question_background` varchar(30)  NULL DEFAULT '' COMMENT '常用问题背景色' After  theme;
-- 常用问题边框色
alter table human_appearance ADD COLUMN  `common_question_border` varchar(30)  NULL DEFAULT '' COMMENT '常用问题边框色' After  common_question_background;


-- 2025/02/24 09:52:32
-- 常用命令类型
    alter table command ADD COLUMN  `command_type` int(11)  NULL DEFAULT '1' COMMENT '业务分类 1：常用问题 2：首页' After  icon_url;
    alter table digital_human_command_group ADD COLUMN  `command_type` int(11)  NULL DEFAULT '1' COMMENT '业务分类 1：常用问题 2：首页' After  group_id;
    alter table command_group ADD COLUMN  `command_type` int(11)  NULL DEFAULT '1' COMMENT '业务分类 1：常用问题 2：首页' After  summary;
-- 渲染方式
alter table command_group ADD COLUMN  `renderer_type` int(11)  NULL DEFAULT '0' COMMENT '渲染类型 1:长带图 2：长不带图 3：四宫格' After  command_type;
-- icon 更改为可以为空
ALTER TABLE command  MODIFY COLUMN icon_url varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT '' COMMENT '图标地址';


-- icon 更改为可以为空
ALTER TABLE command  MODIFY COLUMN icon_url varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT '' COMMENT '图标地址';




-- time: 2025/02/24 15:55:00
alter table chat_stage_list ADD COLUMN  `group_id`  BIGINT(20)  NULL DEFAULT 0 COMMENT '集团id' After  bo_id;
alter table chat_stage_list ADD COLUMN  `enterprise_id`  BIGINT(20)  NULL DEFAULT 0 COMMENT '企业id' After  group_id;
alter table chat_stage_list ADD COLUMN  `factory_id`  BIGINT(20)  NULL DEFAULT 0 COMMENT '场id' After  enterprise_id;

alter table chat_stage_detail ADD COLUMN  `group_id`  BIGINT(20)  NULL DEFAULT 0 COMMENT '集团id' After  bo_id;
alter table chat_stage_detail ADD COLUMN  `enterprise_id`  BIGINT(20)  NULL DEFAULT 0 COMMENT '企业id' After  group_id;
alter table chat_stage_detail ADD COLUMN  `factory_id`  BIGINT(20)  NULL DEFAULT 0 COMMENT '场id' After  enterprise_id;
-- 修改长度
ALTER TABLE chat_stage_list    MODIFY COLUMN conversation_id VARCHAR(100) default '' COMMENT '会话id';
ALTER TABLE chat_stage_detail    MODIFY COLUMN conversation_id VARCHAR(100) default '' COMMENT '会话id';


-- 增加caption是否展示字段
ALTER TABLE `digital_human` ADD COLUMN `caption_show` TINYINT(1) DEFAULT '0' COMMENT 'caption是否展示' AFTER knowledge_type


ALTER TABLE chat_message_history    MODIFY COLUMN conversation_id VARCHAR(100) default '' COMMENT '会话id';


-- 增加技能展示名称  2025/04/21 16:24:30
ALTER TABLE `agenticorcha-console-service`.`skill_detail` ADD COLUMN `summary` VARCHAR(255) DEFAULT '' NULL COMMENT '技能展示名称' AFTER `skill_type`;
-- 专家分析增加展示名称  2025/04/21 17:53:16
ALTER TABLE `agenticorcha-console-service`.`expert_mindset_detail` ADD COLUMN `summary` VARCHAR(255) DEFAULT '' NULL COMMENT '展示名称' AFTER `mindset_name`;


-- 指令分类增加字体颜色和背景颜色 2025/05/07 14:49:49
ALTER TABLE `command_group` ADD COLUMN `fonts_color` VARCHAR(30) DEFAULT '' NULL COMMENT '字体颜色' AFTER `renderer_type`, ADD COLUMN `background_color` VARCHAR(30) DEFAULT '' NULL COMMENT '背景颜色' AFTER `fonts_color`;
-- 指令分类增加 icon_url 排序 属性说明 2025/05/08 13:23:27
ALTER TABLE `command_group` ADD COLUMN `icon_url` VARCHAR(100) DEFAULT '' NULL COMMENT '图标' AFTER `background_color`, ADD COLUMN `property_type` INT(11) DEFAULT 1 NULL COMMENT '属性 1:常用指令 2:附属数字人' AFTER `icon_url`, ADD COLUMN `sort` INT(11) DEFAULT 0 NULL COMMENT '排序' AFTER `property_type`;


-- 报表增加内容节点
ALTER TABLE `business_object` CHANGE `content_dom` `content_dom` VARCHAR(100) CHARSET utf8mb4 COLLATE utf8mb4_0900_ai_ci DEFAULT '' NULL COMMENT '内容节点' AFTER `object_type`;



-- 技能明细增加标签
ALTER TABLE `skill_detail` ADD COLUMN `tags` VARCHAR(100) DEFAULT '' NULL COMMENT '标签,多个使用逗号分割' AFTER `analyze_output_example`;

-- 技能明细表调整（not null）
 ALTER TABLE `skill_detail` CHANGE `domain` `domain` VARCHAR(20) CHARSET utf8mb4 COLLATE utf8mb4_0900_ai_ci DEFAULT '' NULL COMMENT '数据来源(分类) 例如：行业数据库',
     CHANGE `url` `url` VARCHAR(255) CHARSET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL COMMENT '接口路径',
     CHANGE `url_test` `url_test` VARCHAR(255) CHARSET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL COMMENT '测试环境接口路径',
     CHANGE `method` `method` INT DEFAULT 1 NULL COMMENT '请求方式 默认1：POST 2:GET',
     CHANGE `content_type` `content_type` INT DEFAULT 1 NULL COMMENT '1:application/json 2:x-www-form-urlencode';

ALTER TABLE `skill_detail` CHANGE `in_parameters` `in_parameters` TEXT CHARSET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL COMMENT '请求参数 json',
    CHANGE `out_parameters` `out_parameters` TEXT CHARSET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL COMMENT '输出参数 json';

-- 技能增加业务分类
ALTER TABLE `agenticorcha-console-service`.`skill_detail` ADD COLUMN `business_type_code` VARCHAR(30) DEFAULT '' NULL COMMENT '业务分类code' AFTER `tags`;


-- 功能增加业务分类索引 2025/12/06 15:23:36
ALTER TABLE `agenticorcha-console-service`.`digital_function` ADD INDEX `idx_function_code` (`function_code`);
ALTER TABLE `agenticorcha-console-service`.`digital_skills` ADD INDEX `idx_detail_id` (`detail_id`);

-- 修改url长度限制
ALTER TABLE `skill_detail` CHANGE `url` `url` VARCHAR(1000) CHARSET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL COMMENT '接口路径', CHANGE `url_test` `url_test` VARCHAR(1000) CHARSET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL COMMENT '测试环境接口路径';

-- 功能增加角色定义 2025/12/06 15:23:36
ALTER TABLE `agenticorcha-console-service`.`function_detail` ADD COLUMN `role_definition` VARCHAR(500) DEFAULT '' NULL COMMENT '功能角色定义' AFTER `prompt`;


-- 技能增加caption 2025/12/12 09:12:52
ALTER TABLE `agenticorcha-console-service`.`skill_detail` ADD COLUMN `caption` VARCHAR(1000) DEFAULT '' NULL COMMENT 'caption' AFTER `description`; 