-- =============================================================================
-- [2026-06-11] 数字人多通道绑定 — 生产环境合并脚本（一次性执行）
--
-- 合并自：
--   2026-06-11-digital-human-channel.sql
--   2026-06-11-digital-human-channel-config.sql（不含 scenario，已废弃绑定级场景）
--   2026-06-11-digital-human-channel-features.sql
--   2026-06-11-digital-human-channel-ext-config.sql
--
-- 说明：
--   1. 面向生产首次上线：建表即为最终结构，无需再执行分段 ALTER / DROP scenario。
--   2. 若测试库已执行过分段脚本（含 scenario 列），请勿重复执行本脚本建表段；
--      仅需核对列是否与下文「最终表结构」一致，缺列再单独 ALTER。
--   3. 执行前建议备份 digital_human、bot_channel；低峰执行。
--   4. scenario 仅在 bot_channel 维护，digital_human_channel 无 scenario 列。
--
-- 功能 code 白名单：lwss, gljn, gljn_claw, qysj, glzs, cyzl, wjsc_nxin, wjsc_claw
-- ext_config 示例：{"code":"4565132"}
-- =============================================================================

-- -----------------------------------------------------------------------------
-- 1. 建表（最终结构）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `digital_human_channel` (
  `id`            BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  `human_id`      BIGINT        NOT NULL COMMENT '数字人 id，关联 digital_human.id',
  `bot_id`        BIGINT        NOT NULL COMMENT '通道 id，关联 bot_channel.bot_id',
  `default_type`  TINYINT       NOT NULL DEFAULT 0 COMMENT '是否该数字人默认通道：0-否 1-是',
  `sort`          INT           NOT NULL DEFAULT 0 COMMENT '排序，越小越靠前',
  `model_name`    VARCHAR(128)  NOT NULL DEFAULT '' COMMENT '数字人该通道模型名覆盖',
  `app_key`       VARCHAR(256)  NOT NULL DEFAULT '' COMMENT '数字人该通道 AppKey 覆盖',
  `feature_codes` VARCHAR(256)  NOT NULL DEFAULT '' COMMENT '启用功能 code 列表，逗号分隔',
  `ext_config`    VARCHAR(2000) NOT NULL DEFAULT '{}' COMMENT '通道绑定扩展配置 JSON 对象',
  `status`        TINYINT       NOT NULL DEFAULT 1 COMMENT '1-正常 0-删除',
  `create_by`     BIGINT        NOT NULL DEFAULT 0,
  `create_time`   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_by`     BIGINT        NOT NULL DEFAULT 0,
  `update_time`   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_human_bot` (`human_id`, `bot_id`),
  KEY `idx_human_default` (`human_id`, `default_type`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='数字人绑定通道';

-- -----------------------------------------------------------------------------
-- 2. 历史数据：digital_human.bot_id → 默认绑定行
-- -----------------------------------------------------------------------------
INSERT INTO `digital_human_channel` (
  `human_id`, `bot_id`, `default_type`, `sort`, `status`, `create_by`, `update_by`
)
SELECT
  dh.`id`,
  dh.`bot_id`,
  1,
  0,
  1,
  IFNULL(dh.`create_by`, 0),
  IFNULL(dh.`update_by`, 0)
FROM `digital_human` dh
WHERE dh.`bot_id` IS NOT NULL
  AND dh.`bot_id` > 0
  AND dh.`status` = 1
ON DUPLICATE KEY UPDATE
  `default_type` = 1,
  `status`       = 1,
  `update_by`    = VALUES(`update_by`),
  `update_time`  = CURRENT_TIMESTAMP;

-- -----------------------------------------------------------------------------
-- 3. 回填绑定级 model_name / app_key（默认通道优先 digital_human，否则 bot_channel 模板）
-- -----------------------------------------------------------------------------
UPDATE `digital_human_channel` dhc
INNER JOIN `bot_channel` bc ON bc.`bot_id` = dhc.`bot_id` AND bc.`status` = 1
INNER JOIN `digital_human` dh ON dh.`id` = dhc.`human_id`
SET
  dhc.`model_name` = IF(
    dhc.`default_type` = 1 AND dh.`model_name` IS NOT NULL AND TRIM(dh.`model_name`) <> '',
    TRIM(dh.`model_name`),
    IFNULL(TRIM(bc.`model_name`), '')
  ),
  dhc.`app_key` = IF(
    dhc.`default_type` = 1 AND dh.`app_key` IS NOT NULL AND TRIM(dh.`app_key`) <> '',
    TRIM(dh.`app_key`),
    IFNULL(TRIM(bc.`app_key`), '')
  )
WHERE dhc.`status` = 1;

-- -----------------------------------------------------------------------------
-- 4.（可选）通道备注为空排查 — 绑定前须在「模型通道」页完善 bot_channel.remark
--    仅查询，不自动填假数据
-- -----------------------------------------------------------------------------
-- SELECT bc.bot_id, bc.name, dh.id AS human_id, bc.remark
-- FROM bot_channel bc
-- INNER JOIN digital_human_channel dhc ON dhc.bot_id = bc.bot_id AND dhc.status = 1
-- INNER JOIN digital_human dh ON dh.id = dhc.human_id AND dh.status = 1
-- WHERE bc.status = 1 AND (bc.remark IS NULL OR TRIM(bc.remark) = '');
