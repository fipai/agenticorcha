-- [2026-06-11] 数字人通道绑定：每绑定可配置启用的对话功能（多选，逗号分隔 code）

ALTER TABLE `digital_human_channel`
  ADD COLUMN `feature_codes` VARCHAR(256) NOT NULL DEFAULT '' COMMENT '启用功能 code 列表，逗号分隔：lwss,gljn,gljn_claw,qysj,glzs,cyzl,wjsc_nxin,wjsc_claw' AFTER `app_key`;
