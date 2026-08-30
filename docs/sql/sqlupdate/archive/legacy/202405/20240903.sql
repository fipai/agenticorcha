-- digital_human 增加字段 3D形象类型
alter table  digital_human ADD COLUMN  `image_type` INT NOT NULL DEFAULT 1 COMMENT '3D形象类型 1:3D形象 2:视频文件 3:推流' After  portrait_url;
-- digital_human 增加字段 web端3D形象地址
alter table  digital_human ADD COLUMN  `web_virtual_img_url` VARCHAR(255)  NULL DEFAULT '' COMMENT 'web端3D形象地址' After  image_url;
-- digital_human 增加字段 app端3D形象地址
alter table  digital_human ADD COLUMN  `app_virtual_img_url` VARCHAR(255)  NULL DEFAULT '' COMMENT 'app端3D形象地址' After  web_virtual_img_url;
-- digital_human 增加字段 推流类型形象地址
alter table  digital_human ADD COLUMN  `push_img_url` VARCHAR(255)  NULL DEFAULT '' COMMENT '推流类型形象地址' After  app_virtual_img_url;
-- 更改已经填过形象地址的形象类型为 视频文件类型
UPDATE`digital_human` SET image_type = 2 WHERE image_url IS NOT NULL AND image_url != ''
