-- [2026-06-11] 数字人通道绑定：移除 scenario（场景改由 bot_channel 模板维护，不在绑定层与数字人基础信息维护）

ALTER TABLE `digital_human_channel`
  DROP COLUMN `scenario`;
