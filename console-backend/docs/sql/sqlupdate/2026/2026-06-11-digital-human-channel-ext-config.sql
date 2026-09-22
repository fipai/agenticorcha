-- [2026-06-11] 数字人通道绑定：扩展配置 JSON（便于后续功能扩展，如 {"code":"4565132"}）

ALTER TABLE `digital_human_channel`
  ADD COLUMN `ext_config` VARCHAR(2000) NOT NULL DEFAULT '{}' COMMENT '通道绑定扩展配置 JSON 对象' AFTER `feature_codes`;
