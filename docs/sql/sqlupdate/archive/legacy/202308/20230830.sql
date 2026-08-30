-- 更改数据类型
ALTER TABLE sys_dict_type MODIFY COLUMN `status` TINYINT(1) DEFAULT '1' COMMENT '状态:1-正常 0-停用';
ALTER TABLE sys_dict_data MODIFY COLUMN `status` TINYINT(1) DEFAULT '1' COMMENT '状态:1-正常 0-停用';