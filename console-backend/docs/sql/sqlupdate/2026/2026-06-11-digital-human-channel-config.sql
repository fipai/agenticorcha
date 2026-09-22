-- [2026-06-11] 数字人通道绑定：每绑定独立 model_name / app_key / scenario（对齐原详情页通道配置）

ALTER TABLE `digital_human_channel`
  ADD COLUMN `model_name` VARCHAR(128) NOT NULL DEFAULT '' COMMENT '数字人该通道模型名覆盖' AFTER `sort`,
  ADD COLUMN `app_key`    VARCHAR(256) NOT NULL DEFAULT '' COMMENT '数字人该通道 AppKey 覆盖' AFTER `model_name`,
  ADD COLUMN `scenario`   VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '数字人该通道模型场景覆盖' AFTER `app_key`;

-- 默认绑定：优先沿用 digital_human 已配置值，否则取 bot_channel 模板
UPDATE digital_human_channel dhc
INNER JOIN bot_channel bc ON bc.bot_id = dhc.bot_id
INNER JOIN digital_human dh ON dh.id = dhc.human_id
SET dhc.model_name = IF(dhc.default_type = 1 AND dh.model_name IS NOT NULL AND dh.model_name <> '', dh.model_name, IFNULL(bc.model_name, '')),
    dhc.app_key    = IF(dhc.default_type = 1 AND dh.app_key IS NOT NULL AND dh.app_key <> '', dh.app_key, IFNULL(bc.app_key, '')),
    dhc.scenario   = IF(dhc.default_type = 1 AND dh.scenario IS NOT NULL AND dh.scenario <> '', dh.scenario, IFNULL(bc.scenario, ''))
WHERE dhc.`status` = 1;
