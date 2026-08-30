-- 新增是否在列表显示字段
ALTER TABLE `digital_human` ADD COLUMN `list_show` TINYINT(1) DEFAULT '1' COMMENT '列表是否显示 1:显示 0:不显示' AFTER logic_data
-- 背景图地址
ALTER TABLE `digital_human` ADD COLUMN `background_url` VARCHAR(255) DEFAULT '' COMMENT '背景图地址' AFTER list_show
-- 关联搜索规则
ALTER TABLE `digital_human` ADD COLUMN `search_rule` INT(11) DEFAULT '0' COMMENT '搜索规则,需提前在search中配置' AFTER background_url