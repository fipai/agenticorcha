-- 增加分类
ALTER TABLE digital_human ADD COLUMN `business_type` varchar(10)  NULL default  '' COMMENT '数字人类型' AFTER `jid`;
-- 增加规格
ALTER TABLE digital_human ADD COLUMN `specification_id` BIGINT  NULL default  '0' COMMENT '数字人规格id' AFTER `business_type`;


-- 规格表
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
) ENGINE=InnoDB AUTO_INCREMENT=1 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='数字人规格/版本'


-- digital_human增加app_key字段
ALTER TABLE digital_human ADD COLUMN `app_key` varchar(200)  NULL default  '' COMMENT 'dify app-key' AFTER `voice`;



-- 2024/07/24 13:09:27
-- 增加分类名称字段
ALTER TABLE function_detail ADD COLUMN `category_simple_description` VARCHAR(4)  NULL default  '' COMMENT '分类简述' AFTER `description`;
-- 增加背景色字段
ALTER TABLE function_detail ADD COLUMN `color` VARCHAR(7)  NULL DEFAULT  '' COMMENT '颜色' AFTER `category_simple_description`;
-- 增加处理名称字段
ALTER TABLE function_detail ADD COLUMN `handle_name` VARCHAR(10)  NULL DEFAULT  '' COMMENT '处理名称' AFTER `color`;
-- 增加数字人id字段
ALTER TABLE function_detail ADD COLUMN `human_id` BIGINT(20) NULL DEFAULT  0 COMMENT '数字人id' AFTER `handle_name`;
-- 增加data url 字段
ALTER TABLE function_detail ADD COLUMN `data_url` VARCHAR(255) NULL DEFAULT  '' COMMENT '获取数据地址' AFTER `human_id`;
-- 增加icon字段
ALTER TABLE function_detail ADD COLUMN `icon` VARCHAR(255) NULL DEFAULT  '' COMMENT '图标' AFTER `data_url`;

-- 更改channel_id字段可以为空
ALTER TABLE function_detail MODIFY channel_id BIGINT NULL DEFAULT 0 COMMENT '通道id';
-- 增加是否是场级功能字段
ALTER TABLE function_detail ADD COLUMN `is_farm_function` TINYINT(1)  NULL DEFAULT  0 COMMENT '是否是场级功能' AFTER `icon`;


-- 功能分类表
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
) ENGINE=InnoDB AUTO_INCREMENT=1 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='功能绑定分类列表'