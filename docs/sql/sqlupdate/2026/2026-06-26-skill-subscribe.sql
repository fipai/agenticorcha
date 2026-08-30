-- [2026-06-26] 技能订阅主表 + 用户维度汇总表
-- 设计文档：docs/sdd/archive/agent-workflow/superpowers/specs/2026-06-26-function-subscribe-design.md

CREATE TABLE `skill_subscribe` (
  `id`              BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `skill_id`     BIGINT       NOT NULL COMMENT '技能 skill_detail.id',
  `user_id`         BIGINT       NOT NULL COMMENT '用户 boId',
  `enterprise_id`   BIGINT       NOT NULL DEFAULT 0 COMMENT '企业 id；无上下文时为 0',
  `group_id`        BIGINT       NOT NULL DEFAULT 0 COMMENT '集团 id；无上下文时为 0',
  `status`          TINYINT      NOT NULL DEFAULT 1 COMMENT '1有效 0已取消',
  `create_by`       BIGINT       DEFAULT NULL COMMENT '操作人 boId',
  `create_time`     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_by`       BIGINT       DEFAULT NULL COMMENT '更新人 boId',
  `update_time`     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_fn_user_ent_group` (`skill_id`, `user_id`, `enterprise_id`, `group_id`),
  KEY `idx_user_fn` (`user_id`, `skill_id`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='技能订阅（与权限中心无关；一行=技能+用户+企业+集团上下文）';

CREATE TABLE `skill_subscribe_stat` (
  `id`                  BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `skill_id`         BIGINT       NOT NULL COMMENT '技能 skill_detail.id',
  `user_dedup_count`    INT          NOT NULL DEFAULT 0 COMMENT '真实订阅用户数(去重)',
  `subscribe_row_count` INT          NOT NULL DEFAULT 0 COMMENT '真实订阅行数(不去重)',
  `update_time`         DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_skill_id` (`skill_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='技能订阅数汇总(仅用户维度)';
