-- function_detail 增加字段 prompt
alter table  function_detail ADD COLUMN  `prompt` TEXT  COMMENT '提示语' After  description;
