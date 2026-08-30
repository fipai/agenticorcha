-- 指令使用次数
ALTER TABLE command ADD COLUMN `use_num` BIGINT UNSIGNED  DEFAULT 0 COMMENT '使用次数' AFTER `icon_url`