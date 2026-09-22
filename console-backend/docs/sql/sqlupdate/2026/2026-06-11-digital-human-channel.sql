-- [2026-06-11] 数字人-通道多对多绑定（无绑定级 remark，备注使用 bot_channel.remark）
CREATE TABLE IF NOT EXISTS `digital_human_channel` (
  `id`           BIGINT   NOT NULL AUTO_INCREMENT COMMENT '主键',
  `human_id`     BIGINT   NOT NULL COMMENT '数字人 id，关联 digital_human.id',
  `bot_id`       BIGINT   NOT NULL COMMENT '通道 id，关联 bot_channel.bot_id',
  `default_type` TINYINT  NOT NULL DEFAULT 0 COMMENT '是否该数字人默认通道：0-否 1-是',
  `sort`         INT      NOT NULL DEFAULT 0 COMMENT '排序，越小越靠前',
  `status`       TINYINT  NOT NULL DEFAULT 1 COMMENT '1-正常 0-删除',
  `create_by`    BIGINT   NOT NULL DEFAULT 0,
  `create_time`  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_by`    BIGINT   NOT NULL DEFAULT 0,
  `update_time`  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_human_bot` (`human_id`, `bot_id`),
  KEY `idx_human_default` (`human_id`, `default_type`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='数字人绑定通道';

-- [2026-06-11] 单通道 → 数字人默认绑定
INSERT INTO digital_human_channel (human_id, bot_id, default_type, sort, status, create_by, update_by)
SELECT id, bot_id, 1, 0, 1, IFNULL(create_by, 0), IFNULL(update_by, 0)
FROM digital_human
WHERE bot_id IS NOT NULL AND bot_id > 0 AND status = 1
ON DUPLICATE KEY UPDATE default_type = 1, `status` = 1;
