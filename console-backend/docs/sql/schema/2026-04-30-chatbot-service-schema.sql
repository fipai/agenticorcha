/*
SQLyog Ultimate v13.1.1 (64 bit)
MySQL - 8.0.33 : Database - agenticorcha-console-service
*********************************************************************
*/

/*!40101 SET NAMES utf8 */;

/*!40101 SET SQL_MODE=''*/;

/*!40014 SET @OLD_UNIQUE_CHECKS=@@UNIQUE_CHECKS, UNIQUE_CHECKS=0 */;
/*!40014 SET @OLD_FOREIGN_KEY_CHECKS=@@FOREIGN_KEY_CHECKS, FOREIGN_KEY_CHECKS=0 */;
/*!40101 SET @OLD_SQL_MODE=@@SQL_MODE, SQL_MODE='NO_AUTO_VALUE_ON_ZERO' */;
/*!40111 SET @OLD_SQL_NOTES=@@SQL_NOTES, SQL_NOTES=0 */;
CREATE DATABASE /*!32312 IF NOT EXISTS*/`agenticorcha-console-service` /*!40100 DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci */ /*!80016 DEFAULT ENCRYPTION='N' */;

USE `agenticorcha-console-service`;

/*Table structure for table `activation_record` */

DROP TABLE IF EXISTS `activation_record`;

CREATE TABLE `activation_record` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键id',
  `function_id` bigint NOT NULL COMMENT '功能id',
  `enterprise_id` bigint NOT NULL COMMENT '企业id',
  `human_id` bigint NOT NULL COMMENT '数字人id',
  `activation_user_id` bigint NOT NULL COMMENT '开通人id',
  `activation_user_name` varchar(30) DEFAULT '' COMMENT '开通人姓名',
  `order_id` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT '订单id',
  `status` tinyint(1) DEFAULT '1' COMMENT '1:有效 0:删除',
  `create_by` bigint unsigned NOT NULL COMMENT '创建人ID',
  `update_by` bigint unsigned NOT NULL COMMENT '更新人ID',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uni_function_enterpirse_human` (`function_id`,`enterprise_id`,`human_id`),
  KEY `idx_enterprise_id` (`enterprise_id`)
) ENGINE=InnoDB AUTO_INCREMENT=46 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='开通记录表';

/*Table structure for table `associate_human` */

DROP TABLE IF EXISTS `associate_human`;

CREATE TABLE `associate_human` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT COMMENT '主键',
  `business_type` int NOT NULL COMMENT '业务类型 1:技能广场的功能',
  `business_id` bigint NOT NULL COMMENT '业务id 如:功能id',
  `human_id` bigint NOT NULL COMMENT '数字人id, 0:表示所有',
  `update_by` bigint unsigned NOT NULL COMMENT '更新人id',
  `update_time` timestamp NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `status` tinyint(1) DEFAULT '1' COMMENT '1:正常 0:删除',
  PRIMARY KEY (`id`),
  KEY `idx_business_id` (`business_id`)
) ENGINE=InnoDB AUTO_INCREMENT=154 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='业务关联数字人表';

/*Table structure for table `bot_channel` */

DROP TABLE IF EXISTS `bot_channel`;

CREATE TABLE `bot_channel` (
  `bot_id` bigint unsigned NOT NULL AUTO_INCREMENT COMMENT 'ID',
  `name` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '' COMMENT '模型通道名称',
  `enterprise_id` bigint unsigned NOT NULL DEFAULT '0' COMMENT '企业ID',
  `role_type` tinyint(1) DEFAULT '0' COMMENT '数据人角色类型：0-解答型/聊天LLM-2, 1-分析型/场景LLM-1，2-规则型/Rasa',
  `scenario` varchar(50) NOT NULL DEFAULT '' COMMENT '模型场景 pig_farm_assistant-猪场助手',
  `model_name` varchar(40) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '' COMMENT '默认模型名：chatglm2-6b chatllama2-6b gpt-3.5-turbo-0613',
  `temperature` varchar(10) DEFAULT '0' COMMENT '答复倾向：1-更具创造力，0.5-更具平衡性, 0-更具精确性',
  `default_type` tinyint(1) DEFAULT '0' COMMENT '默认类型 0-非默认 1-默认',
  `definition` varchar(200) DEFAULT '' COMMENT '定义',
  `remark` varchar(100) NOT NULL DEFAULT '' COMMENT '描述 100字以内',
  `host` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '' COMMENT 'host-https://10.100.12.25:8080',
  `path` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '' COMMENT 'path-/webhook',
  `app_key` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci DEFAULT '' COMMENT 'dify app-key',
  `response_mode` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci DEFAULT 'streaming' COMMENT 'dify response_mode 流式-streaming 阻塞式-blocking',
  `sort` int NOT NULL DEFAULT '1' COMMENT '排序字段',
  `status` tinyint(1) DEFAULT '1' COMMENT '状态：0-删除,1-正常',
  `create_by` bigint unsigned NOT NULL COMMENT '创建人ID',
  `create_name` varchar(20) NOT NULL DEFAULT '' COMMENT '创建人名称',
  `update_by` bigint unsigned NOT NULL COMMENT '更新人ID',
  `update_name` varchar(20) NOT NULL DEFAULT '' COMMENT '更新人名称',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`bot_id`)
) ENGINE=InnoDB AUTO_INCREMENT=23 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='LLM-Rasa机器人_通道';

/*Table structure for table `business_object` */

DROP TABLE IF EXISTS `business_object`;

CREATE TABLE `business_object` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT COMMENT 'ID',
  `object_id` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT '业务对象id 比如报表的id',
  `object_name` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci DEFAULT NULL COMMENT '业务对象名称',
  `object_type` int NOT NULL DEFAULT '1' COMMENT '业务类型 1:报表',
  `content_dom` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci DEFAULT '' COMMENT '内容节点',
  `analysis_method` varchar(500) DEFAULT '' COMMENT '分析思路',
  `status` tinyint(1) DEFAULT '1' COMMENT '状态：0-删除,1-正常',
  `create_by` bigint unsigned NOT NULL COMMENT '创建人ID',
  `create_name` varchar(20) NOT NULL DEFAULT '' COMMENT '创建人名称',
  `update_by` bigint unsigned NOT NULL COMMENT '更新人ID',
  `update_name` varchar(20) NOT NULL DEFAULT '' COMMENT '更新人名称',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `unk_object_id_type` (`object_id`,`object_type`)
) ENGINE=InnoDB AUTO_INCREMENT=12 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='业务类型对象';

/*Table structure for table `chat_history` */

DROP TABLE IF EXISTS `chat_history`;

CREATE TABLE `chat_history` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `message_round` varchar(200) NOT NULL COMMENT '消息轮次',
  `content` longtext NOT NULL COMMENT '模型聊天记录',
  `role_type` tinyint NOT NULL DEFAULT '1' COMMENT '通道类型：0-解答型, 1-分析型，2-规则型,3-dify,4-kimi',
  `status` tinyint(1) DEFAULT '1' COMMENT '状态：0-删除,1-正常',
  `create_time` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  PRIMARY KEY (`id`),
  KEY `idx_message_round` (`message_round`),
  KEY `idx_create_time` (`create_time`)
) ENGINE=InnoDB AUTO_INCREMENT=3229 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='大模型历史聊天记录';

/*Table structure for table `chat_message_conversation` */

DROP TABLE IF EXISTS `chat_message_conversation`;

CREATE TABLE `chat_message_conversation` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `conversation_id` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT '消息会话/轮次',
  `user_id` bigint unsigned NOT NULL DEFAULT '0' COMMENT '用户ID',
  `human_code` varchar(25) NOT NULL COMMENT '数字人识别码 dh type 202307131200 00001',
  `ex_id` varchar(50) NOT NULL DEFAULT '0' COMMENT '扩展端侧设备ID 例如机器人id',
  `enterprise_id` varchar(50) NOT NULL DEFAULT '0' COMMENT '企业id',
  `title` varchar(100) NOT NULL COMMENT '轮次标题 截取第一个问题前100',
  `role_type` int NOT NULL DEFAULT '1' COMMENT '通道类型：0-解答型, 1-分析型，2-规则型,3-dify,4-kimi 5-report 6-zxh2.0',
  `conversation_type` tinyint NOT NULL DEFAULT '1' COMMENT '会话类型：1-正常会话，2-任务会话',
  `group_id` bigint unsigned NOT NULL DEFAULT '0' COMMENT '会话分组id，0表示未分组',
  `is_pinned` tinyint(1) NOT NULL DEFAULT '0' COMMENT '是否置顶会话：0-否,1-是',
  `session_pin_time` datetime(3) DEFAULT NULL COMMENT '会话置顶时间',
  `unread_count` int NOT NULL DEFAULT '0' COMMENT '用户未读的数字人回复数量',
  `last_read_question_id` varchar(100) NOT NULL DEFAULT '' COMMENT '用户最后已读的问题id',
  `last_read_time` datetime(3) DEFAULT NULL COMMENT '用户最后阅读时间',
  `message_total` int NOT NULL DEFAULT '0' COMMENT '消息总数',
  `user_message_count` int NOT NULL DEFAULT '0' COMMENT '用户消息数量',
  `human_message_count` int NOT NULL DEFAULT '0' COMMENT '数字人消息数量',
  `last_user_message_time` datetime(3) DEFAULT NULL COMMENT '用户最后提问时间',
  `last_human_message_time` datetime(3) DEFAULT NULL COMMENT '数字人最后回复时间',
  `system_id` int NOT NULL DEFAULT '1' COMMENT '系统id',
  `status` tinyint(1) DEFAULT '1' COMMENT '状态：0-删除,1-正常',
  `create_time` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `update_time` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_conversation_id` (`conversation_id`),
  KEY `idx_user_id_human_code_update_time` (`user_id`,`human_code`,`status`,`update_time` DESC),
  KEY `idx_user_human_system_group_sort` (`user_id`,`human_code`,`system_id`,`status`,`group_id`,`is_pinned` DESC,`session_pin_time` DESC,`update_time` DESC,`id` DESC),
  KEY `idx_user_system_group_sort` (`user_id`,`system_id`,`status`,`group_id`,`is_pinned` DESC,`session_pin_time` DESC,`update_time` DESC,`id` DESC),
  KEY `idx_user_type_status_update` (`user_id`,`conversation_type`,`status`,`update_time` DESC)
) ENGINE=InnoDB AUTO_INCREMENT=6840 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='会话表';

/*Table structure for table `chat_message_conversation_group` */

DROP TABLE IF EXISTS `chat_message_conversation_group`;

CREATE TABLE `chat_message_conversation_group` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `user_id` bigint unsigned NOT NULL DEFAULT '0' COMMENT '用户ID',
  `system_id` int NOT NULL DEFAULT '1' COMMENT '系统id',
  `group_name` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT '分组名称',
  `is_pinned` tinyint(1) NOT NULL DEFAULT '0' COMMENT '是否置顶：0-否,1-是',
  `pin_time` datetime(3) DEFAULT NULL COMMENT '置顶时间',
  `status` tinyint(1) DEFAULT '1' COMMENT '状态：0-删除,1-正常',
  `create_time` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `update_time` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_user_system_status` (`user_id`,`system_id`,`status`,`create_time` DESC),
  KEY `idx_user_system_pinned_create` (`user_id`,`system_id`,`status`,`is_pinned` DESC,`create_time` DESC,`id` DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='会话分组表';

/*Table structure for table `chat_message_history` */

DROP TABLE IF EXISTS `chat_message_history`;

CREATE TABLE `chat_message_history` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `user_id` bigint unsigned NOT NULL DEFAULT '0' COMMENT '用户ID',
  `human_code` varchar(25) NOT NULL COMMENT '数字人识别码 dh type 202307131200 00001',
  `role_type` int NOT NULL DEFAULT '1' COMMENT '通道类型：0-解答型, 1-分析型，2-规则型,3-dify,4-kimi 5-report 6-zxh2.0',
  `conversation_id` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT '消息会话/轮次',
  `question_id` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT '问题id',
  `params` text COMMENT '问话请求参数',
  `content` mediumtext NOT NULL COMMENT '聊天记录',
  `position` int DEFAULT '1' COMMENT '序号',
  `token_num` int DEFAULT '0' COMMENT '消耗token数量',
  `has_human_response` tinyint(1) NOT NULL DEFAULT '0' COMMENT '是否包含数字人回复：0-否, 1-是',
  `is_read` tinyint(1) NOT NULL DEFAULT '0' COMMENT '是否已读：0-未读, 1-已读（针对数字人回复）',
  `read_time` datetime(3) DEFAULT NULL COMMENT '阅读时间',
  `message_count` smallint NOT NULL DEFAULT '0' COMMENT '当前记录中的消息总数',
  `last_message_type` varchar(20) DEFAULT 'user' COMMENT '最后一条消息类型：user/human',
  `system_id` int NOT NULL DEFAULT '1' COMMENT '系统id',
  `status` tinyint(1) DEFAULT '1' COMMENT '状态：0-删除,1-正常',
  `create_time` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `update_time` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_conversation_user_status` (`conversation_id`,`user_id`,`status`,`is_read`),
  KEY `idx_conversation_status_id` (`conversation_id`,`status`,`id` DESC),
  KEY `idx_conversation_unread` (`conversation_id`,`status`,`has_human_response`,`is_read`)
) ENGINE=InnoDB AUTO_INCREMENT=11054 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='聊天记录';

/*Table structure for table `chat_message_token` */

DROP TABLE IF EXISTS `chat_message_token`;

CREATE TABLE `chat_message_token` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `user_id` bigint unsigned NOT NULL DEFAULT '0' COMMENT '用户ID',
  `human_code` varchar(25) NOT NULL COMMENT '数字人识别码 dh type 202307131200 00001',
  `role_type` int NOT NULL DEFAULT '1' COMMENT '通道类型：0-解答型, 1-分析型，2-规则型,3-dify,4-kimi 5-report 6-zxh2.0',
  `conversation_id` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT '消息会话/轮次',
  `question_id` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT '问题id',
  `model_name` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '' COMMENT '模型名：chatglm2-6b chatllama2-6b gpt-3.5-turbo-0613',
  `token_num` bigint DEFAULT '0' COMMENT '消耗token数量',
  `system_id` int NOT NULL DEFAULT '1' COMMENT '系统id',
  `status` tinyint(1) DEFAULT '1' COMMENT '状态：0-删除,1-正常',
  `create_time` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `update_time` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_conversation_id` (`conversation_id`),
  KEY `idx_user_id_human_code` (`user_id`,`human_code`),
  KEY `idx_create_time` (`create_time`)
) ENGINE=InnoDB AUTO_INCREMENT=7332 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='对话token消耗表';

/*Table structure for table `chat_stage_detail` */

DROP TABLE IF EXISTS `chat_stage_detail`;

CREATE TABLE `chat_stage_detail` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `list_id` bigint NOT NULL COMMENT 'list id',
  `bo_id` bigint NOT NULL COMMENT '用户id',
  `group_id` bigint DEFAULT '0' COMMENT '集团id',
  `enterprise_id` bigint DEFAULT '0' COMMENT '企业id',
  `factory_id` bigint DEFAULT '0' COMMENT '场id',
  `message_round` varchar(200) NOT NULL COMMENT '轮次',
  `question_id` varchar(50) NOT NULL COMMENT '问题id',
  `conversation_id` varchar(100) DEFAULT '' COMMENT '会话id',
  `human_code` varchar(25) DEFAULT '' COMMENT '数字人识别码',
  `human_name` varchar(25) DEFAULT '' COMMENT '数字人名称',
  `channel_index` int DEFAULT '-1' COMMENT '消息通道  0:解答型 1:分析型 2:规则型 3:Dify 4:Kimi 5:Report 6:猪小慧2.0',
  `content` mediumtext COMMENT '回调内容',
  `content_type` int NOT NULL COMMENT '1:问题 2:思考 3：回答',
  `callback_type` varchar(50) NOT NULL COMMENT '回调类型',
  `callback_timestamp` bigint NOT NULL COMMENT '回调的时间戳',
  `create_time` timestamp NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `status` tinyint(1) DEFAULT '1' COMMENT '状态码',
  PRIMARY KEY (`id`),
  KEY `idx_list_id` (`list_id`)
) ENGINE=InnoDB AUTO_INCREMENT=264618 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='问答明细';

/*Table structure for table `chat_stage_list` */

DROP TABLE IF EXISTS `chat_stage_list`;

CREATE TABLE `chat_stage_list` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `message_round` varchar(200) NOT NULL COMMENT '轮次id',
  `conversation_id` varchar(100) DEFAULT '' COMMENT '会话id',
  `question_id` varchar(50) DEFAULT NULL COMMENT '问题id',
  `human_code` varchar(25) DEFAULT '' COMMENT '数字人识别码',
  `human_name` varchar(20) DEFAULT '' COMMENT '数字人名称',
  `bo_id` bigint NOT NULL COMMENT '人员id',
  `group_id` bigint DEFAULT '0' COMMENT '集团id',
  `enterprise_id` bigint DEFAULT '0' COMMENT '企业id',
  `factory_id` bigint DEFAULT '0' COMMENT '场id',
  `user_name` varchar(25) DEFAULT '' COMMENT '人员名称',
  `user_icon` varchar(100) DEFAULT '' COMMENT '人员icon',
  `title` varchar(100) NOT NULL COMMENT '标题',
  `question_count` int NOT NULL DEFAULT '0' COMMENT '问题数量',
  `start_timestamp` bigint NOT NULL COMMENT '开始时间戳',
  `create_time` timestamp NULL DEFAULT CURRENT_TIMESTAMP COMMENT '开始时间',
  `update_time` timestamp NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `status` tinyint(1) NOT NULL DEFAULT '1',
  PRIMARY KEY (`id`),
  KEY `idx_round_timestamp` (`message_round`,`start_timestamp`)
) ENGINE=InnoDB AUTO_INCREMENT=15359 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='聊天阶段列表';

/*Table structure for table `command` */

DROP TABLE IF EXISTS `command`;

CREATE TABLE `command` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT COMMENT 'ID',
  `group_id` bigint unsigned NOT NULL COMMENT '指令分类ID',
  `name` varchar(20) NOT NULL DEFAULT '' COMMENT '指令名',
  `summary` varchar(2000) NOT NULL DEFAULT '' COMMENT '概要描述 2000字以内',
  `icon_url` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci DEFAULT '' COMMENT '图标地址',
  `command_type` int DEFAULT '1' COMMENT '命令类型 1：常用问题 2：首页',
  `use_num` bigint unsigned DEFAULT '0' COMMENT '使用次数',
  `status` tinyint(1) DEFAULT '1' COMMENT '状态：0-删除,1-正常',
  `create_by` bigint unsigned NOT NULL COMMENT '创建人ID',
  `create_name` varchar(20) NOT NULL DEFAULT '' COMMENT '创建人名称',
  `update_by` bigint unsigned NOT NULL COMMENT '更新人ID',
  `update_name` varchar(20) NOT NULL DEFAULT '' COMMENT '更新人名称',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_group_id` (`group_id`)
) ENGINE=InnoDB AUTO_INCREMENT=103 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='数字人指令';

/*Table structure for table `command_group` */

DROP TABLE IF EXISTS `command_group`;

CREATE TABLE `command_group` (
  `group_id` bigint unsigned NOT NULL AUTO_INCREMENT COMMENT 'ID',
  `name` varchar(20) NOT NULL DEFAULT '' COMMENT '分类名',
  `summary` varchar(100) NOT NULL DEFAULT '' COMMENT '概要描述 100字以内',
  `command_type` int DEFAULT '1' COMMENT '命令类型 1：常用问题 2：首页 3:报表 4:AI大脑',
  `renderer_type` int DEFAULT '0' COMMENT '渲染类型 1:长带图 2：长不带图 3：四宫格',
  `fonts_color` varchar(30) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci DEFAULT '' COMMENT '字体颜色',
  `background_color` varchar(30) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci DEFAULT '' COMMENT '背景颜色',
  `icon_url` varchar(100) DEFAULT '' COMMENT '图标',
  `property_type` int DEFAULT '1' COMMENT '属性 1:常用指令 2:附属数字人 3:常用问题',
  `sort` int DEFAULT '0' COMMENT '排序',
  `status` tinyint(1) DEFAULT '1' COMMENT '状态：0-删除,1-正常',
  `create_by` bigint unsigned NOT NULL COMMENT '创建人ID',
  `update_by` bigint unsigned NOT NULL COMMENT '更新人ID',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`group_id`),
  UNIQUE KEY `uni_name` (`name`)
) ENGINE=InnoDB AUTO_INCREMENT=43 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='指令分类';

/*Table structure for table `digital_expert_mindset` */

DROP TABLE IF EXISTS `digital_expert_mindset`;

CREATE TABLE `digital_expert_mindset` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT COMMENT '主键',
  `human_id` bigint NOT NULL COMMENT '数字人id',
  `mindset_id` bigint NOT NULL DEFAULT '0' COMMENT '专家分析id',
  `create_by` bigint unsigned NOT NULL COMMENT '创建人id',
  `create_time` timestamp NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_by` bigint unsigned NOT NULL COMMENT '更新人id',
  `update_time` timestamp NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `status` tinyint(1) DEFAULT '1' COMMENT '1:正常 0:删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_human_mindset` (`human_id`,`mindset_id`)
) ENGINE=InnoDB AUTO_INCREMENT=23 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='数字人专家分析';

/*Table structure for table `digital_function` */

DROP TABLE IF EXISTS `digital_function`;

CREATE TABLE `digital_function` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT COMMENT '主键',
  `human_id` bigint NOT NULL COMMENT '数字人id',
  `function_code` varchar(50) NOT NULL COMMENT '功能code',
  `remark` varchar(100) DEFAULT '' COMMENT '备注',
  `create_by` bigint unsigned NOT NULL COMMENT '创建人id',
  `create_time` timestamp NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_by` bigint unsigned NOT NULL COMMENT '更新人id',
  `update_time` timestamp NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `status` tinyint(1) DEFAULT '1' COMMENT '1:正常 0:删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uni_human_function` (`human_id`,`function_code`),
  KEY `idx_function_code` (`function_code`)
) ENGINE=InnoDB AUTO_INCREMENT=88 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='数字人功能列表';

/*Table structure for table `digital_human` */

DROP TABLE IF EXISTS `digital_human`;

CREATE TABLE `digital_human` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT COMMENT 'ID',
  `code` varchar(25) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT '数字人识别码 dh type 202307131200 00001',
  `enterprise_id` bigint unsigned NOT NULL DEFAULT '0' COMMENT '企业ID',
  `name` varchar(20) NOT NULL DEFAULT '' COMMENT '数据人角色名-昵称',
  `type` tinyint(1) DEFAULT '0' COMMENT '数据人类型：0-系统, 1-公司，2-个人',
  `role_type` tinyint(1) DEFAULT '0' COMMENT '数据人角色类型：0-解答型, 1-分析型，2-规则型',
  `bot_id` bigint unsigned NOT NULL COMMENT '机器人_通道id',
  `model_name` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '' COMMENT '模型名：chatglm2-6b chatllama2-6b gpt-3.5-turbo-0613',
  `scenario` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '' COMMENT '模型场景： pig_farm_assistant-猪场助手',
  `temperature` varchar(10) DEFAULT '0' COMMENT '答复倾向：1-更具创造力，0.5-更具平衡性, 0-更具精确性',
  `flow_reply` tinyint(1) DEFAULT '0' COMMENT '是否开启流式回复',
  `summary` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '' COMMENT '概要描述 50字以内',
  `portrait_url` varchar(200) NOT NULL DEFAULT '' COMMENT '头像地址',
  `image_type` int NOT NULL DEFAULT '1' COMMENT '3D形象类型 1:3D形象 2:视频文件 3:推流 4:图片',
  `image_url` varchar(200) NOT NULL DEFAULT '' COMMENT '形象地址',
  `picture_url` varchar(200) DEFAULT '' COMMENT '3D形象--图片地址',
  `web_virtual_img_url` varchar(255) DEFAULT '' COMMENT 'web端3D形象地址',
  `app_virtual_img_url` varchar(255) DEFAULT '' COMMENT 'app端3D形象地址',
  `push_img_url` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci DEFAULT '' COMMENT '推流类型形象地址',
  `greetings` varchar(200) NOT NULL DEFAULT '' COMMENT '问候语',
  `definition` varchar(2000) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci DEFAULT '' COMMENT '角色定义（Markdown）',
  `account_id` bigint unsigned NOT NULL DEFAULT '0' COMMENT '公众号ID',
  `account_name` varchar(20) DEFAULT '' COMMENT '公众号name',
  `jid` varchar(50) NOT NULL DEFAULT '' COMMENT '公众号jid',
  `business_type` varchar(10) DEFAULT '' COMMENT '数字人类型',
  `specification_id` bigint DEFAULT '0' COMMENT '数字人规格id',
  `sort` int NOT NULL DEFAULT '1' COMMENT '排序',
  `freeze_reason` varchar(50) NOT NULL DEFAULT '' COMMENT '冻结原因 50字内',
  `freeze_status` int NOT NULL DEFAULT '0' COMMENT '冻结状态：0-未冻结,1-已冻结，2-取消冻结',
  `logic_data` text COMMENT '答复逻辑：json字符串',
  `list_show` tinyint(1) DEFAULT '1' COMMENT '列表是否显示 1:显示 0:不显示',
  `background_url` varchar(255) DEFAULT '' COMMENT '背景图地址',
  `target_url` varchar(512) NOT NULL DEFAULT '' COMMENT 'Target URL（可选，空串表示未配置）',
  `search_rule` int DEFAULT '0' COMMENT '搜索规则,需提前在search中配置',
  `voice` int DEFAULT '0' COMMENT '度小美=0(默认)，度小宇=1，度逍遥（基础）=3，度丫丫=4 度小鹿=5118 现在存的是voiceConfig的主键id',
  `voice_code` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci DEFAULT '' COMMENT 'voice code',
  `app_key` varchar(200) DEFAULT '' COMMENT 'dify app-key',
  `message_link` tinyint(1) DEFAULT '0' COMMENT '消息链路：0-智农通 1-chatbot自有',
  `knowledge_type` int DEFAULT '1' COMMENT '知识库类型 1:自建知识库 2：ragflow',
  `caption_show` tinyint(1) DEFAULT '0' COMMENT 'caption是否展示',
  `system_id` int NOT NULL DEFAULT '1' COMMENT '系统id',
  `status` tinyint(1) DEFAULT '1' COMMENT '状态：0-删除,1-正常',
  `create_by` bigint unsigned NOT NULL COMMENT '创建人ID',
  `create_name` varchar(20) NOT NULL DEFAULT '' COMMENT '创建人名称',
  `update_by` bigint unsigned NOT NULL COMMENT '更新人ID',
  `update_name` varchar(20) NOT NULL DEFAULT '' COMMENT '更新人名称',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `UK_code` (`code`),
  KEY `index_status` (`status`),
  KEY `index_system_id` (`system_id`)
) ENGINE=InnoDB AUTO_INCREMENT=86 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='数字人';

/*Table structure for table `digital_human_affiliate` */

DROP TABLE IF EXISTS `digital_human_affiliate`;

CREATE TABLE `digital_human_affiliate` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT COMMENT 'ID',
  `human_code` varchar(25) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT '数字人识别码 dh type 202307131200 00001',
  `affiliate_code` varchar(25) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT '附属数字人识别码 dh type 202307131200 00001',
  `sort` int DEFAULT '1' COMMENT '排序',
  `create_by` bigint unsigned NOT NULL COMMENT '创建人ID',
  `create_name` varchar(20) NOT NULL DEFAULT '' COMMENT '创建人名称',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_human_code_affiliate_code` (`human_code`,`affiliate_code`)
) ENGINE=InnoDB AUTO_INCREMENT=38 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='数字人附属关系表';

/*Table structure for table `digital_human_command_group` */

DROP TABLE IF EXISTS `digital_human_command_group`;

CREATE TABLE `digital_human_command_group` (
  `id` bigint unsigned NOT NULL COMMENT '数字人ID',
  `group_id` bigint unsigned NOT NULL COMMENT '指令分类ID',
  `command_type` int DEFAULT '1' COMMENT '命令类型 1：常用问题 2：首页',
  `create_by` bigint unsigned NOT NULL COMMENT '创建人ID',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`,`group_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='数字人_指令分类关系表';

/*Table structure for table `digital_human_data` */

DROP TABLE IF EXISTS `digital_human_data`;

CREATE TABLE `digital_human_data` (
  `id` bigint unsigned NOT NULL COMMENT 'ID',
  `chat_num` bigint unsigned NOT NULL COMMENT '聊天数量',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='数字人数据';

/*Table structure for table `digital_human_i18n` */

DROP TABLE IF EXISTS `digital_human_i18n`;

CREATE TABLE `digital_human_i18n` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT COMMENT 'ID',
  `human_id` bigint unsigned NOT NULL COMMENT '数字人ID',
  `language_code` varchar(10) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT '语言代码：支持ISO 639-1语言代码及变体（如：zh、zh-TW、zh-CN、en、en-US等）',
  `name` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci DEFAULT NULL COMMENT '数字人名称（多语言）',
  `greetings` varchar(300) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci DEFAULT NULL COMMENT '问候语（多语言）',
  `summary` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci DEFAULT NULL COMMENT '描述（多语言）',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `UK_human_language` (`human_id`,`language_code`),
  KEY `idx_human_id` (`human_id`),
  KEY `idx_language_code` (`language_code`)
) ENGINE=InnoDB AUTO_INCREMENT=4 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='数字人多语言表';

/*Table structure for table `digital_human_kimi_file` */

DROP TABLE IF EXISTS `digital_human_kimi_file`;

CREATE TABLE `digital_human_kimi_file` (
  `code` varchar(25) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT '数字人识别码 dh type 202307131200 00001',
  `id` varchar(50) NOT NULL COMMENT 'kimi 文件id',
  `filename` varchar(200) DEFAULT '' COMMENT '文件名称',
  `fileinfo` text COMMENT '文件信息',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='数字人kimi文件';

/*Table structure for table `digital_knowledge` */

DROP TABLE IF EXISTS `digital_knowledge`;

CREATE TABLE `digital_knowledge` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT COMMENT '主键',
  `human_id` bigint NOT NULL COMMENT '数字人id',
  `knowledge_id` bigint NOT NULL COMMENT '知识库id',
  `knowledge_name` varchar(40) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT '知识库名称',
  `base_type` int DEFAULT '1' COMMENT '知识库类型 1:自建知识库 2：ragflow',
  `create_by` bigint unsigned NOT NULL COMMENT '创建人id',
  `create_time` timestamp NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_by` bigint unsigned NOT NULL COMMENT '更新人id',
  `update_time` timestamp NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `status` tinyint(1) DEFAULT '1' COMMENT '1:正常 0:删除',
  PRIMARY KEY (`id`)
) ENGINE=InnoDB AUTO_INCREMENT=64 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='数字人绑定的知识库';

/*Table structure for table `digital_skills` */

DROP TABLE IF EXISTS `digital_skills`;

CREATE TABLE `digital_skills` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT COMMENT '主键',
  `human_id` bigint NOT NULL COMMENT '数字人id',
  `detail_id` bigint DEFAULT '0' COMMENT '技能id',
  `strategy_id` varchar(100) NOT NULL COMMENT '技能关联的策略id(例如关联的api策略id)',
  `type` int NOT NULL COMMENT '技能类型 1:metabase接口',
  `strategy_content` varchar(255) NOT NULL COMMENT '策略内容(例如: metabase接口guid)',
  `name` varchar(100) DEFAULT '' COMMENT '名称',
  `description` varchar(255) DEFAULT '' COMMENT '技能描述',
  `remark` varchar(100) DEFAULT '' COMMENT '备注',
  `create_by` bigint unsigned NOT NULL COMMENT '创建人id',
  `create_time` timestamp NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_by` bigint unsigned NOT NULL COMMENT '更新人id',
  `update_time` timestamp NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `status` tinyint(1) DEFAULT '1' COMMENT '1:正常 0:删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_human_detail` (`human_id`,`detail_id`),
  KEY `idx_detail_id` (`detail_id`)
) ENGINE=InnoDB AUTO_INCREMENT=357 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='数字人技能';

/*Table structure for table `expert_mindset_detail` */

DROP TABLE IF EXISTS `expert_mindset_detail`;

CREATE TABLE `expert_mindset_detail` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `mindset_name` varchar(100) NOT NULL COMMENT '名称',
  `summary` varchar(255) DEFAULT '' COMMENT '展示名称',
  `mindset_type` bigint NOT NULL COMMENT '分类',
  `question_characteristic` text NOT NULL COMMENT '问题特征',
  `reply_way` text NOT NULL COMMENT '答复方式',
  `skill_stream` text COMMENT '技能串流',
  `skill_stream_url` varchar(200) DEFAULT NULL COMMENT '工作流地址',
  `creater_bo_id` bigint NOT NULL COMMENT '创建人boId',
  `creater_user_name` varchar(50) DEFAULT '' COMMENT '创建人姓名',
  `update_bo_id` bigint DEFAULT NULL COMMENT '更新人boId',
  `update_user_name` varchar(50) DEFAULT '' COMMENT '更新人姓名',
  `create_time` timestamp NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` timestamp NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `status` tinyint(1) DEFAULT '1' COMMENT '状态',
  PRIMARY KEY (`id`),
  UNIQUE KEY `unk_name` (`mindset_name`)
) ENGINE=InnoDB AUTO_INCREMENT=39 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='专家分析明细';

/*Table structure for table `expert_mindset_type` */

DROP TABLE IF EXISTS `expert_mindset_type`;

CREATE TABLE `expert_mindset_type` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `type_name` varchar(50) NOT NULL COMMENT '分类名称',
  `creater_bo_id` bigint NOT NULL COMMENT '创建人boId',
  `creater_user_name` varchar(50) DEFAULT '' COMMENT '创建人姓名',
  `update_bo_id` bigint DEFAULT NULL COMMENT '更新人boId',
  `update_user_name` varchar(50) DEFAULT '' COMMENT '更新人姓名',
  `create_time` timestamp NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` timestamp NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `status` tinyint(1) DEFAULT '1' COMMENT '状态',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_type_name` (`type_name`)
) ENGINE=InnoDB AUTO_INCREMENT=15 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='专家分析分类';

/*Table structure for table `fdrn_algorithm` */

DROP TABLE IF EXISTS `fdrn_algorithm`;

CREATE TABLE `fdrn_algorithm` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT 'ID',
  `title` varchar(100) NOT NULL COMMENT '算法名称',
  `tag_name` varchar(100) NOT NULL COMMENT '分类标签',
  `introduce` varchar(600) DEFAULT NULL COMMENT '介绍',
  `script_remark` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci DEFAULT NULL COMMENT '脚本内容',
  `script_info` text CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci COMMENT '脚本内容',
  `type` int DEFAULT '0' COMMENT '0：算法库  1：场景模型库',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`)
) ENGINE=InnoDB AUTO_INCREMENT=3 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

/*Table structure for table `fdrn_algorithm_result` */

DROP TABLE IF EXISTS `fdrn_algorithm_result`;

CREATE TABLE `fdrn_algorithm_result` (
  `fdrn_algorithm_id` bigint NOT NULL COMMENT '算法ID',
  `fdrn_algorithm_versions` varchar(100) DEFAULT NULL COMMENT '版本',
  `result` varchar(100) DEFAULT NULL COMMENT '脚本回调结果',
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

/*Table structure for table `file_content` */

DROP TABLE IF EXISTS `file_content`;

CREATE TABLE `file_content` (
  `file_id` bigint unsigned NOT NULL COMMENT '文件ID',
  `content` text NOT NULL COMMENT '内容-文档内容',
  `create_by` bigint unsigned NOT NULL COMMENT '创建人ID',
  `update_by` bigint unsigned NOT NULL COMMENT '更新人ID',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`file_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='知识库-文件内容';

/*Table structure for table `function_category` */

DROP TABLE IF EXISTS `function_category`;

CREATE TABLE `function_category` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT COMMENT '主键',
  `function_id` bigint NOT NULL COMMENT '功能id',
  `category_code` varchar(50) NOT NULL COMMENT '分类code',
  `category_name` varchar(100) DEFAULT '' COMMENT '分类名称',
  `create_by` bigint unsigned NOT NULL COMMENT '创建人id',
  `create_time` timestamp NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_by` bigint unsigned NOT NULL COMMENT '更新人id',
  `update_time` timestamp NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `status` tinyint(1) DEFAULT '1' COMMENT '1:正常 0:删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uni_function_code` (`function_id`,`category_code`)
) ENGINE=InnoDB AUTO_INCREMENT=386 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='功能绑定分类列表';

/*Table structure for table `function_detail` */

DROP TABLE IF EXISTS `function_detail`;

CREATE TABLE `function_detail` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键id',
  `code` varchar(50) NOT NULL COMMENT 'code',
  `name` varchar(50) NOT NULL COMMENT '名称',
  `channel_id` bigint DEFAULT '0' COMMENT '通道id',
  `description` varchar(500) NOT NULL COMMENT '描述',
  `prompt` text COMMENT '提示语',
  `role_definition` varchar(500) DEFAULT '' COMMENT '功能角色定义',
  `instruction` text COMMENT 'Skill操作说明(Markdown)',
  `category_simple_description` varchar(4) DEFAULT '' COMMENT '分类简述',
  `color` varchar(7) DEFAULT '' COMMENT '颜色',
  `handle_name` varchar(10) DEFAULT '' COMMENT '处理名称',
  `human_id` bigint DEFAULT '0' COMMENT '数字人id',
  `data_url` varchar(255) DEFAULT '' COMMENT '获取数据地址',
  `icon` varchar(255) DEFAULT '' COMMENT '图标',
  `is_farm_function` tinyint(1) DEFAULT '0' COMMENT '是否是场级功能',
  `state` int DEFAULT '1' COMMENT '状态 -1:删除 0：下线 1：发布 2:开发中',
  `order` int DEFAULT '0' COMMENT '顺序',
  `create_bo_id` bigint NOT NULL COMMENT '创建者boId',
  `update_bo_id` bigint NOT NULL COMMENT '更新者boId',
  `create_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uni_code` (`code`),
  UNIQUE KEY `uni_name` (`name`)
) ENGINE=InnoDB AUTO_INCREMENT=37 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='数字人功能明细表';

/*Table structure for table `function_external_binding` */

DROP TABLE IF EXISTS `function_external_binding`;

CREATE TABLE `function_external_binding` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT COMMENT '主键',
  `function_id` bigint NOT NULL COMMENT '功能id',
  `binding_type` tinyint NOT NULL COMMENT '绑定类型，1:数据集 2:新权限中心功能id',
  `external_id` varchar(128) NOT NULL COMMENT '外部资源主键（字符串）',
  `sort` int DEFAULT '0' COMMENT '同一功能同类型下排序',
  `remark` varchar(255) DEFAULT '' COMMENT '备注/扩展说明',
  `status` tinyint NOT NULL DEFAULT '1' COMMENT '状态：1 正常 0 已删除（逻辑删）',
  `create_by` bigint unsigned NOT NULL COMMENT '创建人id',
  `create_time` timestamp NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_by` bigint unsigned NOT NULL COMMENT '更新人id',
  `update_time` timestamp NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `idx_func_ext_identity` (`function_id`,`binding_type`,`external_id`),
  KEY `idx_func_binding_type` (`function_id`,`binding_type`)
) ENGINE=InnoDB AUTO_INCREMENT=10 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='功能外部资源绑定';

/*Table structure for table `function_property` */

DROP TABLE IF EXISTS `function_property`;

CREATE TABLE `function_property` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT COMMENT '主键',
  `function_id` bigint NOT NULL COMMENT '功能id',
  `free_use` tinyint(1) DEFAULT '0' COMMENT '是否免费使用',
  `frequent_questions` text COMMENT '常用问题',
  `introduce` text COMMENT '介绍',
  `business_type_code` varchar(30) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci DEFAULT '' COMMENT '技能广场业务分类code',
  `showcase_badge_text` varchar(16) NOT NULL DEFAULT '' COMMENT '技能卡角标展示文案，空串表示不展示',
  `is_recommended` tinyint(1) NOT NULL DEFAULT '0' COMMENT '是否进入推荐技能区：0否 1是',
  `recommend_update_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '推荐位刷新时间；新建默认当前时间，推荐区按此倒序',
  `virtual_num` int NOT NULL DEFAULT '0' COMMENT '虚拟展示订阅数（后台维护，非真实订阅）',
  `greeting` varchar(255) DEFAULT '' COMMENT '问候语',
  `skill_execute_type` tinyint DEFAULT '1' COMMENT '1:顺序执行 2:并行执行',
  `ex` text COMMENT '扩展字段',
  `update_by` bigint unsigned NOT NULL COMMENT '更新人id',
  `update_time` timestamp NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_func_id` (`function_id`)
) ENGINE=InnoDB AUTO_INCREMENT=27 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='功能属性表';

/*Table structure for table `function_relation` */

DROP TABLE IF EXISTS `function_relation`;

CREATE TABLE `function_relation` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT COMMENT '主键',
  `function_id` bigint NOT NULL COMMENT '功能id',
  `relation_id` bigint NOT NULL COMMENT '关联的关系主键id',
  `relation_type` int DEFAULT '1' COMMENT '关联关系类型 1：首页分类 ',
  `create_by` bigint unsigned NOT NULL COMMENT '创建人id',
  `create_time` timestamp NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_by` bigint unsigned NOT NULL COMMENT '更新人id',
  `update_time` timestamp NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uni_function_relation_id` (`function_id`,`relation_id`)
) ENGINE=InnoDB AUTO_INCREMENT=78 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='功能关联关系';

/*Table structure for table `function_skill` */

DROP TABLE IF EXISTS `function_skill`;

CREATE TABLE `function_skill` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT COMMENT '主键',
  `function_id` bigint NOT NULL COMMENT '功能id',
  `skill_id` bigint NOT NULL COMMENT '功能id',
  `sort` int DEFAULT '0' COMMENT '顺序',
  `remark` varchar(100) DEFAULT '' COMMENT '备注',
  `create_by` bigint unsigned NOT NULL COMMENT '创建人id',
  `create_time` timestamp NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_by` bigint unsigned NOT NULL COMMENT '更新人id',
  `update_time` timestamp NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uni_function_skill` (`function_id`,`skill_id`)
) ENGINE=InnoDB AUTO_INCREMENT=183 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='功能绑定的技能列表';

/*Table structure for table `homepage_function` */

DROP TABLE IF EXISTS `homepage_function`;

CREATE TABLE `homepage_function` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键id',
  `code` varchar(50) NOT NULL COMMENT 'code',
  `name` varchar(50) NOT NULL COMMENT '名称',
  `associate_function_code` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '' COMMENT '关联的功能code',
  `greeting` varchar(255) DEFAULT '' COMMENT '问候语',
  `description` varchar(100) NOT NULL COMMENT '描述',
  `icon` varchar(255) DEFAULT '' COMMENT '图标',
  `state` int DEFAULT '1' COMMENT '状态 0：下线 1：发布',
  `is_show` tinyint(1) DEFAULT '1' COMMENT '是否展示 1:展示 0:不展示',
  `order` int DEFAULT '0' COMMENT '顺序',
  `classification_type` int NOT NULL DEFAULT '2' COMMENT '分类类型 1：功能分类的分类 2：功能分类',
  `create_bo_id` bigint NOT NULL COMMENT '创建者boId',
  `update_bo_id` bigint NOT NULL COMMENT '更新者boId',
  `create_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uni_code` (`code`)
) ENGINE=InnoDB AUTO_INCREMENT=43 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='首页功能分类';

/*Table structure for table `homepage_function_binding` */

DROP TABLE IF EXISTS `homepage_function_binding`;

CREATE TABLE `homepage_function_binding` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键id',
  `homepage_function_id` bigint NOT NULL COMMENT '首页功能分类id，关联 homepage_function.id',
  `bind_type` int NOT NULL COMMENT '绑定类型：1=应用市场规格 2=所属分组(homepage_function.id，且 classification_type=1)',
  `bind_value` varchar(64) NOT NULL COMMENT '绑定目标编码（含义由 bind_type 决定）',
  `sort` int NOT NULL DEFAULT '0' COMMENT '同一 homepage_function_id + bind_type 下排序，越小越靠前',
  `create_bo_id` bigint NOT NULL COMMENT '创建者boId',
  `update_bo_id` bigint NOT NULL COMMENT '更新者boId',
  `create_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uni_hpf_bind_type_value` (`homepage_function_id`,`bind_type`,`bind_value`),
  KEY `idx_hpf_id_bind_type` (`homepage_function_id`,`bind_type`)
) ENGINE=InnoDB AUTO_INCREMENT=2 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='首页功能分类扩展绑定（多类型、多值）';

/*Table structure for table `human_appearance` */

DROP TABLE IF EXISTS `human_appearance`;

CREATE TABLE `human_appearance` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT COMMENT 'ID',
  `human_id` bigint NOT NULL COMMENT '数字人ID',
  `question_fonts_color` varchar(30) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci DEFAULT '' COMMENT '问题字体颜色',
  `question_background_color` varchar(30) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci DEFAULT '' COMMENT '问题背景颜色',
  `reply_fonts_color` varchar(30) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci DEFAULT '' COMMENT '回复字体颜色',
  `reply_background_color` varchar(30) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci DEFAULT '' COMMENT '回复背景颜色',
  `theme` varchar(30) DEFAULT '' COMMENT '主题色',
  `common_question_background` varchar(30) DEFAULT '' COMMENT '常用问题背景色',
  `common_question_border` varchar(30) DEFAULT '' COMMENT '常用问题边框色',
  `image_type` int NOT NULL DEFAULT '1' COMMENT '3D形象类型 1:3D形象 2:视频文件 3:推流',
  `client_type` int NOT NULL DEFAULT '1' COMMENT '客户端类型 1:web 2:app',
  `status` tinyint(1) DEFAULT '1' COMMENT '状态：0-删除,1-正常',
  `create_by` bigint unsigned NOT NULL COMMENT '创建人ID',
  `update_by` bigint unsigned NOT NULL COMMENT '更新人ID',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_human` (`human_id`)
) ENGINE=InnoDB AUTO_INCREMENT=403 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='数字人外形设置';

/*Table structure for table `knowledge_base` */

DROP TABLE IF EXISTS `knowledge_base`;

CREATE TABLE `knowledge_base` (
  `knowledge_id` bigint unsigned NOT NULL AUTO_INCREMENT COMMENT 'ID',
  `knowledge_name` varchar(40) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '' COMMENT '知识库名称（唯一 并且全是英文）',
  `knowledge_title` varchar(40) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '' COMMENT '知识库标题',
  `business_id` varchar(64) COLLATE utf8mb4_general_ci DEFAULT '' COMMENT '创建知识库三方返回的id',
  `base_type` int DEFAULT '1' COMMENT '知识库类型 1:自建知识库 2：ragflow',
  `encode_title_only` int NOT NULL DEFAULT '1' COMMENT '知识库编码方式 0:title和content 1:title',
  `form_code` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '' COMMENT '知识表标识',
  `form_type` int NOT NULL DEFAULT '0' COMMENT '文件格式 1:xls 2:xlsx 3:csv',
  `create_name` varchar(40) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '' COMMENT '创建人名称',
  `create_by` bigint unsigned NOT NULL COMMENT '创建人ID',
  `update_name` varchar(40) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci DEFAULT '' COMMENT '更新人名称',
  `update_by` bigint unsigned NOT NULL COMMENT '更新人ID',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `status` tinyint(1) NOT NULL DEFAULT '1' COMMENT '状态1:正常 0:删除',
  `belong_type` tinyint NOT NULL DEFAULT '0' COMMENT '归属类型：0-农信知识库 1-肉牛知识库 2-肉牛规则库',
  PRIMARY KEY (`knowledge_id`),
  UNIQUE KEY `uk_name_status` (`knowledge_name`,`status`)
) ENGINE=InnoDB AUTO_INCREMENT=55 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='知识库';

/*Table structure for table `knowledge_base_file` */

DROP TABLE IF EXISTS `knowledge_base_file`;

CREATE TABLE `knowledge_base_file` (
  `file_id` bigint unsigned NOT NULL AUTO_INCREMENT COMMENT '文件ID',
  `knowledge_id` bigint unsigned NOT NULL COMMENT '知识库ID',
  `title` varchar(200) NOT NULL DEFAULT '' COMMENT '标题/文档名/网址',
  `type` tinyint(1) DEFAULT '0' COMMENT '文件类型：0-编写文档, 1-上传文档，2-输入网址',
  `file_url` varchar(200) NOT NULL DEFAULT '' COMMENT '资源地址/网址',
  `status` tinyint(1) DEFAULT '1' COMMENT '状态：0-删除,1-正常',
  `create_by` bigint unsigned NOT NULL COMMENT '创建人ID',
  `update_by` bigint unsigned NOT NULL COMMENT '更新人ID',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`file_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='知识库-文件';

/*Table structure for table `label_category` */

DROP TABLE IF EXISTS `label_category`;

CREATE TABLE `label_category` (
  `category_id` bigint unsigned NOT NULL AUTO_INCREMENT COMMENT 'ID-分类/类别 一级分类 二级类别',
  `parent_id` bigint unsigned NOT NULL DEFAULT '0' COMMENT '父ID-分类id',
  `system_id` varchar(10) NOT NULL DEFAULT 'chatbot-01' COMMENT '系统id：默认-聊天机器人chatbot-01',
  `name` varchar(20) NOT NULL DEFAULT '' COMMENT '分类/类别',
  `status` tinyint(1) DEFAULT '1' COMMENT '状态：0-删除,1-正常',
  `create_by` bigint unsigned NOT NULL COMMENT '创建人ID',
  `update_by` bigint unsigned NOT NULL COMMENT '更新人ID',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`category_id`),
  KEY `idx_system_id` (`system_id`)
) ENGINE=InnoDB AUTO_INCREMENT=23 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='标签类别';

/*Table structure for table `label_feedback` */

DROP TABLE IF EXISTS `label_feedback`;

CREATE TABLE `label_feedback` (
  `label_id` bigint unsigned NOT NULL AUTO_INCREMENT COMMENT '标签ID',
  `category_id` bigint unsigned NOT NULL COMMENT '类别id',
  `name` varchar(40) NOT NULL DEFAULT '' COMMENT '标签名',
  `status` tinyint(1) DEFAULT '1' COMMENT '状态：0-删除,1-正常',
  `create_by` bigint unsigned NOT NULL COMMENT '创建人ID',
  `update_by` bigint unsigned NOT NULL COMMENT '更新人ID',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`label_id`),
  KEY `idx_category_id` (`category_id`)
) ENGINE=InnoDB AUTO_INCREMENT=229 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='反馈标签';

/*Table structure for table `object_command` */

DROP TABLE IF EXISTS `object_command`;

CREATE TABLE `object_command` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT COMMENT 'ID',
  `business_id` bigint unsigned NOT NULL COMMENT 'business_object主键id',
  `command_id` bigint NOT NULL COMMENT '指令id',
  `status` tinyint(1) DEFAULT '1' COMMENT '状态：0-删除,1-正常',
  `create_by` bigint unsigned NOT NULL COMMENT '创建人ID',
  `create_name` varchar(20) NOT NULL DEFAULT '' COMMENT '创建人名称',
  `update_by` bigint unsigned NOT NULL COMMENT '更新人ID',
  `update_name` varchar(20) NOT NULL DEFAULT '' COMMENT '更新人名称',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_business_id` (`business_id`)
) ENGINE=InnoDB AUTO_INCREMENT=6 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='业务对象的常用指令';

/*Table structure for table `platform_info` */

DROP TABLE IF EXISTS `platform_info`;

CREATE TABLE `platform_info` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '平台ID',
  `name` varchar(50) NOT NULL COMMENT '平台名称',
  `platform_code` varchar(50) NOT NULL COMMENT 'code标识',
  `status` tinyint(1) DEFAULT '1' COMMENT '状态:1-正常 0-停用',
  `create_by` varchar(20) NOT NULL DEFAULT '' COMMENT '创建者',
  `update_by` varchar(20) NOT NULL DEFAULT '' COMMENT '更新者',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `remark` varchar(100) DEFAULT '' COMMENT '备注',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uni_code` (`platform_code`)
) ENGINE=InnoDB AUTO_INCREMENT=4 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='平台信息表';

/*Table structure for table `record` */

DROP TABLE IF EXISTS `record`;

CREATE TABLE `record` (
  `id` bigint DEFAULT NULL,
  `field1` bigint DEFAULT NULL,
  `field2` varchar(50) DEFAULT NULL,
  `field3` varchar(50) DEFAULT NULL,
  `field4` varchar(50) DEFAULT NULL,
  `field5` int DEFAULT NULL,
  `field6` int DEFAULT NULL,
  `field7` int DEFAULT NULL,
  `field8` int DEFAULT NULL,
  `name` varchar(50) DEFAULT NULL,
  `empty_field1` varchar(50) DEFAULT NULL,
  `empty_field2` varchar(50) DEFAULT NULL,
  `username` varchar(50) DEFAULT NULL,
  `nickname` varchar(50) DEFAULT NULL,
  `phone` varchar(20) DEFAULT NULL,
  `gender` varchar(10) DEFAULT NULL,
  `date_field` date DEFAULT NULL,
  `datetime_field1` datetime DEFAULT NULL,
  `datetime_field2` datetime DEFAULT NULL,
  `datetime_field3` datetime DEFAULT NULL,
  `datetime_field4` datetime DEFAULT NULL,
  `field9` int DEFAULT NULL,
  `content` text,
  `field10` int DEFAULT NULL,
  `field11` int DEFAULT NULL,
  `field12` decimal(10,2) DEFAULT NULL,
  `field13` decimal(10,2) DEFAULT NULL,
  `field14` decimal(10,2) DEFAULT NULL,
  `field15` int DEFAULT NULL,
  `field16` int DEFAULT NULL,
  `field17` decimal(10,2) DEFAULT NULL,
  `empty_field3` varchar(50) DEFAULT NULL,
  `empty_field4` varchar(50) DEFAULT NULL,
  `empty_field5` varchar(50) DEFAULT NULL,
  `field18` bigint DEFAULT NULL,
  `field19` bigint DEFAULT NULL,
  `datetime_field5` datetime DEFAULT NULL,
  `datetime_field6` datetime DEFAULT NULL,
  `field20` int DEFAULT NULL,
  `field21` int DEFAULT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

/*Table structure for table `schedule_company_sync_outbox` */

DROP TABLE IF EXISTS `schedule_company_sync_outbox`;

CREATE TABLE `schedule_company_sync_outbox` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `task_instance_id` bigint NOT NULL,
  `op_type` varchar(32) NOT NULL COMMENT 'CREATE/IN_PROGRESS/TERMINAL',
  `idempotency_key` varchar(128) NOT NULL,
  `status_seq` bigint DEFAULT NULL,
  `payload_json` text,
  `status` tinyint NOT NULL DEFAULT '0' COMMENT '0待处理 1成功 2失败',
  `retry_count` int NOT NULL DEFAULT '0',
  `last_error` varchar(512) DEFAULT NULL,
  `created_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `updated_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_idem` (`idempotency_key`),
  KEY `idx_instance` (`task_instance_id`),
  KEY `idx_status` (`status`)
) ENGINE=InnoDB AUTO_INCREMENT=264 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='公司任务同步 Outbox';

/*Table structure for table `schedule_task_def` */

DROP TABLE IF EXISTS `schedule_task_def`;

CREATE TABLE `schedule_task_def` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `task_code` varchar(64) NOT NULL COMMENT '唯一编码',
  `task_name` varchar(128) NOT NULL,
  `task_desc_md` text COMMENT 'Markdown 描述',
  `execute_mode` varchar(16) NOT NULL DEFAULT 'AGENT' COMMENT 'AGENT/BIZ_API 预留',
  `task_source` varchar(32) DEFAULT NULL COMMENT 'AGENT_CREATED/MANUAL_CREATED',
  `digital_human_code` varchar(64) DEFAULT NULL,
  `task_type` varchar(32) DEFAULT NULL COMMENT '业务分类，非路由权威',
  `system_id` int NOT NULL DEFAULT '1' COMMENT '业务系统ID（与会话system_id一致）',
  `cron_expr` varchar(64) DEFAULT NULL,
  `once_trigger_time` datetime DEFAULT NULL,
  `payload_json` text,
  `executor_user_id` bigint NOT NULL,
  `skill_id` varchar(50) DEFAULT NULL COMMENT 'function_detail.code',
  `push_type` tinyint NOT NULL DEFAULT '1' COMMENT '1聊天 2邮件',
  `email_to` varchar(1024) DEFAULT NULL,
  `route_strategy` varchar(32) DEFAULT NULL,
  `retry_max` int DEFAULT '3',
  `retry_backoff` varchar(64) DEFAULT NULL,
  `status` tinyint NOT NULL DEFAULT '1' COMMENT '0禁用 1启用',
  `is_deleted` tinyint NOT NULL DEFAULT '0',
  `deleted_by` bigint DEFAULT NULL,
  `deleted_time` datetime DEFAULT NULL,
  `tenant_id` varchar(64) DEFAULT NULL,
  `created_by` bigint DEFAULT NULL,
  `created_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `updated_by` bigint DEFAULT NULL,
  `updated_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_task_code` (`task_code`),
  KEY `idx_executor` (`executor_user_id`),
  KEY `idx_tenant` (`tenant_id`)
) ENGINE=InnoDB AUTO_INCREMENT=20 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='定时任务定义';

/*Table structure for table `schedule_task_instance` */

DROP TABLE IF EXISTS `schedule_task_instance`;

CREATE TABLE `schedule_task_instance` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `task_def_id` bigint NOT NULL,
  `plan_trigger_time` datetime NOT NULL,
  `actual_trigger_time` datetime DEFAULT NULL,
  `status` tinyint NOT NULL DEFAULT '0' COMMENT '0INIT 1READY 2RUNNING 3SUCCESS 4FAILED 5CANCELLED',
  `retry_count` int NOT NULL DEFAULT '0',
  `worker_id` varchar(64) DEFAULT NULL,
  `executor_user_id` bigint DEFAULT NULL,
  `skill_id` varchar(50) DEFAULT NULL,
  `push_type` tinyint DEFAULT NULL,
  `email_to` varchar(1024) DEFAULT NULL,
  `payload_json` text,
  `execute_mode` varchar(16) DEFAULT NULL,
  `task_source` varchar(32) DEFAULT NULL,
  `digital_human_code` varchar(64) DEFAULT NULL,
  `system_id` int NOT NULL DEFAULT '1' COMMENT '业务系统ID快照',
  `result_code` varchar(32) DEFAULT NULL,
  `result_msg` text,
  `cost_ms` bigint DEFAULT NULL,
  `trace_id` varchar(64) DEFAULT NULL,
  `company_work_task_id` varchar(64) DEFAULT NULL,
  `company_sync_status` tinyint DEFAULT '0',
  `company_sync_msg` varchar(512) DEFAULT NULL,
  `company_status_seq` bigint DEFAULT '0',
  `result_conversation_id` varchar(64) DEFAULT NULL,
  `created_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `updated_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_def` (`task_def_id`),
  KEY `idx_plan` (`plan_trigger_time`),
  KEY `idx_status` (`status`),
  KEY `idx_exec_user` (`executor_user_id`)
) ENGINE=InnoDB AUTO_INCREMENT=134 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='定时任务实例';

/*Table structure for table `script_info` */

DROP TABLE IF EXISTS `script_info`;

CREATE TABLE `script_info` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `type` int NOT NULL COMMENT '3:Python脚本 4:Sql脚本',
  `script_id` varchar(50) DEFAULT '' COMMENT '脚本id',
  `ds_id` bigint DEFAULT '0' COMMENT '数据集id',
  `name` varchar(100) NOT NULL COMMENT '脚本名称',
  `description` varchar(255) NOT NULL COMMENT '脚本描述',
  `dependency` text CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci COMMENT '依赖具体内容',
  `content` text CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci COMMENT '脚本内容',
  `readme_id` bigint DEFAULT '0' COMMENT '说明文档id',
  `execution_type` int DEFAULT '0' COMMENT '执行类型 1:调用时执行 2：定时执行',
  `task_id` varchar(20) DEFAULT '' COMMENT '定时任务id',
  `task_type` tinyint DEFAULT '0' COMMENT '定时任务类型 1：海豚',
  `task_detail` text COMMENT '任务明细',
  `execution_id` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci DEFAULT '' COMMENT '执行结果id',
  `execution_result` text CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci COMMENT '执行结果明细',
  `create_by` bigint NOT NULL COMMENT '创建人',
  `create_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_by` bigint NOT NULL COMMENT '更新人',
  `update_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `status` tinyint(1) DEFAULT '1' COMMENT '状态 1:正常 0:删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `unk_name` (`name`)
) ENGINE=InnoDB AUTO_INCREMENT=36 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='脚本属性表';

/*Table structure for table `sensitive_word_check_result` */

DROP TABLE IF EXISTS `sensitive_word_check_result`;

CREATE TABLE `sensitive_word_check_result` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT COMMENT 'ID',
  `question_id` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci DEFAULT NULL COMMENT '问题ID',
  `conversation_id` varchar(100) DEFAULT '' COMMENT '会话ID',
  `user_id` bigint unsigned NOT NULL COMMENT '用户ID',
  `enterprise_id` bigint unsigned DEFAULT '0' COMMENT '企业ID',
  `digital_human_code` varchar(25) DEFAULT '' COMMENT '数字人编码',
  `question_content` text NOT NULL COMMENT '问题内容',
  `req_url` varchar(255) DEFAULT NULL COMMENT '请求地址',
  `check_result` tinyint NOT NULL COMMENT '识别结果：1-通过，2-疑似，3-拒绝',
  `matched_words` text COMMENT '匹配到的敏感词（JSON数组）',
  `matched_count` int NOT NULL DEFAULT '0' COMMENT '匹配到的敏感词数量',
  `ip_address` varchar(50) DEFAULT '' COMMENT '用户IP地址',
  `create_time` timestamp NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  KEY `idx_user_id` (`user_id`),
  KEY `idx_create_time` (`create_time`)
) ENGINE=InnoDB AUTO_INCREMENT=2164 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='敏感词识别结果记录表';

/*Table structure for table `skill_classify_attribute` */

DROP TABLE IF EXISTS `skill_classify_attribute`;

CREATE TABLE `skill_classify_attribute` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `detail_id` bigint NOT NULL COMMENT '技能id',
  `level` int NOT NULL DEFAULT '1' COMMENT '分类等级 默认：1',
  `classify_name` varchar(30) NOT NULL COMMENT '分类名称',
  `create_by` bigint NOT NULL COMMENT '创建人',
  `create_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_by` bigint NOT NULL COMMENT '更新人',
  `update_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `status` tinyint(1) DEFAULT '1',
  PRIMARY KEY (`id`)
) ENGINE=InnoDB AUTO_INCREMENT=326 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='技能分类属性';

/*Table structure for table `skill_detail` */

DROP TABLE IF EXISTS `skill_detail`;

CREATE TABLE `skill_detail` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `type` int NOT NULL COMMENT '技能类型 1:metabase接口 2:新增api 3:Python脚本 4:Sql脚本',
  `name` varchar(100) NOT NULL COMMENT '名称',
  `skill_type` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci DEFAULT 'data_query_skill' COMMENT '技能类型',
  `summary` varchar(255) DEFAULT '' COMMENT '技能展示名称',
  `strategy_id` varchar(100) DEFAULT '' COMMENT '技能关联的策略id(例如关联的api策略id)',
  `strategy_content` varchar(255) DEFAULT '' COMMENT '策略内容(例如: metabase接口guid)',
  `description` varchar(255) NOT NULL COMMENT '描述',
  `caption` varchar(1000) DEFAULT '' COMMENT 'caption',
  `domain` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci DEFAULT '' COMMENT '数据来源(分类) 例如：行业数据库',
  `url` varchar(1000) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci DEFAULT NULL COMMENT '接口路径',
  `url_test` varchar(1000) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci DEFAULT NULL COMMENT '测试环境接口路径',
  `method` int DEFAULT '1' COMMENT '请求方式 默认1：POST 2:GET',
  `content_type` int DEFAULT '1' COMMENT '1:application/json 2:x-www-form-urlencode',
  `in_parameters` text CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci COMMENT '请求参数 json',
  `in_parameters_analysis` text COMMENT '请求参数解析结果',
  `out_parameters` text CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci COMMENT '输出参数 json',
  `analyze_output_example` text COMMENT '分析输出样例(大模型)',
  `tags` varchar(100) DEFAULT '' COMMENT '标签,多个使用逗号分割',
  `sort` int DEFAULT '0' COMMENT '排序',
  `is_async` int NOT NULL DEFAULT '0' COMMENT '是否是异步技能 0-否 1-是',
  `status` tinyint(1) DEFAULT '1' COMMENT '状态 1:正常 0:删除',
  `create_by` bigint NOT NULL COMMENT '创建人',
  `create_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_by` bigint NOT NULL COMMENT '更新人',
  `update_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_name` (`name`)
) ENGINE=InnoDB AUTO_INCREMENT=5193 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='技能详情表';

/*Table structure for table `skill_property` */

DROP TABLE IF EXISTS `skill_property`;

CREATE TABLE `skill_property` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT COMMENT '主键',
  `skill_id` bigint NOT NULL COMMENT '技能id',
  `frequent_questions` text COMMENT '常用问题',
  `introduce` text COMMENT '介绍',
  `icon` varchar(255) DEFAULT '' COMMENT '图像',
  `show_in_square` tinyint(1) DEFAULT '0' COMMENT '是否展示在技能广场',
  `business_type_code` varchar(30) DEFAULT '' COMMENT '功能管理业务分类code',
  `permission_description` varchar(255) DEFAULT '' COMMENT '权限描述',
  `virtual_num` int DEFAULT '0' COMMENT '虚拟使用量',
  `dify_token` text COMMENT 'dify token 用户workflow',
  `ex` text COMMENT '扩展字段',
  `update_by` bigint unsigned NOT NULL COMMENT '更新人id',
  `update_time` timestamp NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_skill_id` (`skill_id`)
) ENGINE=InnoDB AUTO_INCREMENT=28 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='技能属性表';

/*Table structure for table `skill_relation` */

DROP TABLE IF EXISTS `skill_relation`;

CREATE TABLE `skill_relation` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT COMMENT '主键',
  `skill_id` bigint NOT NULL COMMENT '技能id',
  `relation_id` bigint NOT NULL COMMENT '关联的关系主键id',
  `relation_type` int DEFAULT '1' COMMENT '关联关系类型 1：首页分类 ',
  `create_by` bigint unsigned NOT NULL COMMENT '创建人id',
  `create_time` timestamp NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_by` bigint unsigned NOT NULL COMMENT '更新人id',
  `update_time` timestamp NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uni_skill_code` (`skill_id`,`relation_id`)
) ENGINE=InnoDB AUTO_INCREMENT=42 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='技能关联关系';

/*Table structure for table `specification_info` */

DROP TABLE IF EXISTS `specification_info`;

CREATE TABLE `specification_info` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT COMMENT 'ID',
  `name` varchar(20) NOT NULL DEFAULT '' COMMENT '名称',
  `description` varchar(100) DEFAULT '' COMMENT '描述 100字以内',
  `icon_url` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci DEFAULT '' COMMENT '图标地址',
  `status` tinyint(1) DEFAULT '1' COMMENT '状态：0-删除,1-正常',
  `create_by` bigint unsigned NOT NULL COMMENT '创建人ID',
  `create_name` varchar(20) NOT NULL DEFAULT '' COMMENT '创建人名称',
  `update_by` bigint unsigned NOT NULL COMMENT '更新人ID',
  `update_name` varchar(20) NOT NULL DEFAULT '' COMMENT '更新人名称',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uni_name` (`name`)
) ENGINE=InnoDB AUTO_INCREMENT=55 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='数字人规格/版本';

/*Table structure for table `sys_dict_data` */

DROP TABLE IF EXISTS `sys_dict_data`;

CREATE TABLE `sys_dict_data` (
  `dict_code` bigint NOT NULL AUTO_INCREMENT COMMENT '字典编码',
  `dict_sort` int NOT NULL DEFAULT '0' COMMENT '字典排序',
  `dict_label` varchar(100) NOT NULL DEFAULT '' COMMENT '字典标签',
  `dict_value` varchar(100) NOT NULL DEFAULT '' COMMENT '字典键值',
  `dict_type` varchar(100) NOT NULL DEFAULT '' COMMENT '字典类型',
  `css_class` varchar(100) NOT NULL DEFAULT '' COMMENT '样式属性（其他样式扩展）',
  `list_class` varchar(100) NOT NULL DEFAULT '' COMMENT '表格回显样式',
  `is_default` char(1) NOT NULL DEFAULT 'N' COMMENT '是否默认（Y是 N否）',
  `status` tinyint(1) DEFAULT '1' COMMENT '状态:1-正常 0-停用',
  `create_by` varchar(20) NOT NULL DEFAULT '' COMMENT '创建者',
  `update_by` varchar(20) NOT NULL DEFAULT '' COMMENT '更新者',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `remark` varchar(100) NOT NULL DEFAULT '' COMMENT '备注',
  PRIMARY KEY (`dict_code`)
) ENGINE=InnoDB AUTO_INCREMENT=68 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='字典数据表';

/*Table structure for table `sys_dict_type` */

DROP TABLE IF EXISTS `sys_dict_type`;

CREATE TABLE `sys_dict_type` (
  `dict_id` bigint NOT NULL AUTO_INCREMENT COMMENT '字典主键',
  `dict_name` varchar(100) NOT NULL DEFAULT '' COMMENT '字典名称',
  `dict_type` varchar(100) NOT NULL DEFAULT '' COMMENT '字典类型',
  `status` tinyint(1) DEFAULT '1' COMMENT '状态:1-正常 0-停用',
  `create_by` varchar(20) NOT NULL DEFAULT '' COMMENT '创建者',
  `update_by` varchar(20) NOT NULL DEFAULT '' COMMENT '更新者',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `remark` varchar(100) DEFAULT '' COMMENT '备注',
  PRIMARY KEY (`dict_id`),
  UNIQUE KEY `UK_dict_type` (`dict_type`)
) ENGINE=InnoDB AUTO_INCREMENT=14 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='字典类型表';

/*Table structure for table `sys_menu` */

DROP TABLE IF EXISTS `sys_menu`;

CREATE TABLE `sys_menu` (
  `id` int NOT NULL AUTO_INCREMENT COMMENT '菜单ID',
  `title` varchar(50) NOT NULL COMMENT '菜单名称',
  `platform_id` bigint NOT NULL DEFAULT '1' COMMENT '平台ID',
  `forward` int DEFAULT '1' COMMENT '菜单去向 0-前台 1-后台',
  `parent_id` int DEFAULT '0' COMMENT '父级菜单ID 0:一级',
  `icon` varchar(200) DEFAULT '' COMMENT '菜单图标',
  `path` varchar(200) DEFAULT '' COMMENT '菜单路径',
  `component` varchar(200) DEFAULT '' COMMENT '渲染视图路径',
  `permission` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci DEFAULT '' COMMENT '授权(如：user:create)',
  `query` varchar(255) DEFAULT '' COMMENT '路由参数 例如{"id": 1, "name": "ry"}',
  `hidden` tinyint(1) DEFAULT '0' COMMENT '是否显示当前菜单 0:显示，1:隐藏',
  `no_cache` tinyint(1) DEFAULT '0' COMMENT '是否缓存（0缓存 1不缓存）',
  `is_open` int DEFAULT '1' COMMENT '菜单限制 0-个人 1-公开：需授权使用',
  `type` int DEFAULT '1' COMMENT '菜单类型 1:目录 2:菜单 3:按钮',
  `sort` int DEFAULT '1' COMMENT '排序',
  `is_link` int DEFAULT '0' COMMENT '是否外链：0-原页面 1-跳出外链 2-内嵌iframe',
  `link_url` varchar(200) DEFAULT '' COMMENT '外链url',
  `qlw_menu_id` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci DEFAULT NULL COMMENT 'qlw 菜单ID',
  `pc_code` varchar(50) DEFAULT '' COMMENT '权限中心code：菜单id-操作码',
  `status` tinyint(1) DEFAULT '1' COMMENT '状态:1-正常 0-停用',
  `create_by` varchar(20) NOT NULL DEFAULT '' COMMENT '创建者',
  `update_by` varchar(20) NOT NULL DEFAULT '' COMMENT '更新者',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `remark` varchar(100) DEFAULT '' COMMENT '备注',
  PRIMARY KEY (`id`),
  KEY `idx_platform_id` (`platform_id`)
) ENGINE=InnoDB AUTO_INCREMENT=242 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='菜单权限表';

/*Table structure for table `upload_file_info` */

DROP TABLE IF EXISTS `upload_file_info`;

CREATE TABLE `upload_file_info` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `file_name` varchar(50) NOT NULL DEFAULT '' COMMENT '文件名称',
  `file_size` varchar(10) DEFAULT '' COMMENT '文件大小',
  `bo_id` bigint NOT NULL COMMENT '上传者',
  `type` varchar(10) DEFAULT '' COMMENT '文件类型',
  `business_type` int DEFAULT '0' COMMENT '业务类型 1：敏感词',
  `encryption_type` int DEFAULT '0' COMMENT '文件加密类型 0：不加密 1:AES',
  `file_url` varchar(255) NOT NULL DEFAULT '' COMMENT '文件地址',
  `preview_url` varchar(255) DEFAULT '' COMMENT '预览图',
  `width` int DEFAULT '-1' COMMENT '宽度 像素',
  `height` int DEFAULT '-1' COMMENT '高度 像素',
  `status` tinyint(1) DEFAULT '1',
  `create_time` timestamp NULL DEFAULT CURRENT_TIMESTAMP COMMENT '上传时间',
  `update_time` timestamp NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`)
) ENGINE=InnoDB AUTO_INCREMENT=43 DEFAULT CHARSET=utf8mb3 COMMENT='上传文件';

/*Table structure for table `user_card_config` */

DROP TABLE IF EXISTS `user_card_config`;

CREATE TABLE `user_card_config` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL COMMENT '人员id',
  `business_id` bigint NOT NULL COMMENT '指令分类id',
  `human_id` bigint NOT NULL COMMENT '数字人id',
  `human_code` varchar(25) NOT NULL COMMENT '数字人code',
  `user_selected` tinyint(1) DEFAULT '1' COMMENT '0:未选中 1:已选中',
  `sort` int DEFAULT '0' COMMENT '排序小的在最前面',
  `create_time` timestamp NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` timestamp NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `status` tinyint(1) DEFAULT '1' COMMENT '是否有效',
  PRIMARY KEY (`id`),
  KEY `idx_user_human` (`user_id`,`human_code`)
) ENGINE=InnoDB AUTO_INCREMENT=284 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户卡片设置表';

/*Table structure for table `user_feedback` */

DROP TABLE IF EXISTS `user_feedback`;

CREATE TABLE `user_feedback` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `human_id` bigint NOT NULL COMMENT '数字员工id',
  `human_name` varchar(20) NOT NULL COMMENT '数字员工名称',
  `account_id` bigint DEFAULT '0' COMMENT '公众号id',
  `account_name` varchar(20) DEFAULT '' COMMENT '公众号名称',
  `role_type` tinyint NOT NULL COMMENT '数据人角色类型：0-解答型, 1-分析型，2-规则型',
  `role_type_name` varchar(20) NOT NULL COMMENT '数据人角色名称',
  `model_name` varchar(40) NOT NULL COMMENT '模型名称',
  `question_id` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci DEFAULT '' COMMENT '问题id',
  `question_content` varchar(255) NOT NULL COMMENT '问题内容',
  `answer_id` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci DEFAULT '' COMMENT '回答id',
  `answer_content` text NOT NULL COMMENT '回答内容',
  `first_category_id` bigint DEFAULT '0' COMMENT '分类id',
  `first_category_name` varchar(20) DEFAULT '' COMMENT '分类名称',
  `second_category_id` bigint DEFAULT '0' COMMENT '类别id',
  `second_category_name` varchar(20) DEFAULT '' COMMENT '类别名称',
  `label_id` varchar(50) DEFAULT '' COMMENT '标签id',
  `label_name` varchar(255) DEFAULT '' COMMENT '标签名称',
  `other_feedback` varchar(500) DEFAULT '' COMMENT '其他反馈',
  `create_by` bigint NOT NULL COMMENT '创建人id',
  `create_name` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci DEFAULT '' COMMENT '创建人姓名',
  `create_time` timestamp NULL DEFAULT CURRENT_TIMESTAMP,
  `status` tinyint(1) NOT NULL DEFAULT '1',
  PRIMARY KEY (`id`)
) ENGINE=InnoDB AUTO_INCREMENT=432 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户问题反馈记录';

/*Table structure for table `user_openclaw_binding` */

DROP TABLE IF EXISTS `user_openclaw_binding`;

CREATE TABLE `user_openclaw_binding` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT COMMENT '主键',
  `system_id` int NOT NULL COMMENT '系统ID',
  `user_id` bigint unsigned NOT NULL COMMENT '用户ID(业务用户ID)',
  `base_url` varchar(255) DEFAULT NULL COMMENT '用户专属OpenClaw地址',
  `api_key_enc` varchar(1024) DEFAULT NULL COMMENT 'API_KEY密文',
  `api_key_digest` varchar(64) DEFAULT NULL COMMENT 'API_KEY摘要(审计/轮换)',
  `k8s_state` tinyint NOT NULL DEFAULT '0' COMMENT '0未创建 1创建中 2可用 3恢复中 4异常',
  `last_time` datetime(3) DEFAULT NULL COMMENT '最后连接时间',
  `status` tinyint NOT NULL DEFAULT '1' COMMENT '0删除 1正常',
  `create_time` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `update_time` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_system_user` (`system_id`,`user_id`),
  KEY `idx_k8s_state` (`k8s_state`),
  KEY `idx_update_time` (`update_time`)
) ENGINE=InnoDB AUTO_INCREMENT=6 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户OpenClaw绑定配置';

/*Table structure for table `voice_config` */

DROP TABLE IF EXISTS `voice_config`;

CREATE TABLE `voice_config` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT COMMENT '主键id',
  `voice_type` int NOT NULL DEFAULT '1' COMMENT '数据类型：1-百度, 2-微软，3-阿里云',
  `voice_name` varchar(50) NOT NULL COMMENT '度小美(百度) 云溪(微软) 国栋(阿里云)',
  `app_config` varchar(200) NOT NULL COMMENT 'app_config',
  `status` tinyint(1) DEFAULT '1' COMMENT '状态：0-删除,1-正常',
  `create_by` bigint NOT NULL COMMENT '创建者',
  `create_time` timestamp NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_by` bigint NOT NULL COMMENT '更新者',
  `update_time` timestamp NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`)
) ENGINE=InnoDB AUTO_INCREMENT=19 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='音频设置表';

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;
