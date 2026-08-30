-- [2026-06-18] 定时任务：多执行人、错位执行、dataset-token 执行时换票

CREATE TABLE IF NOT EXISTS `schedule_task_executor`
(
    `id`           bigint   NOT NULL AUTO_INCREMENT COMMENT '主键',
    `task_def_id`  bigint   NOT NULL COMMENT '任务定义 ID',
    `user_id`      bigint   NOT NULL COMMENT '执行人用户 ID',
    `sort_order`   int      NOT NULL DEFAULT 0 COMMENT '排序；ROUND_ROBIN 指针基准',
    `status`       tinyint  NOT NULL DEFAULT 1 COMMENT '1 启用 0 禁用',
    `created_time` datetime NULL     DEFAULT CURRENT_TIMESTAMP,
    `updated_time` datetime NULL     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_def_user` (`task_def_id`, `user_id`),
    KEY `idx_user` (`user_id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='定时任务执行人';

ALTER TABLE `schedule_task_def`
    ADD COLUMN `executor_route_strategy` varchar(32) NOT NULL DEFAULT 'ALL'
        COMMENT '执行人路由：ALL/ROUND_ROBIN/RANDOM' AFTER `route_strategy`,
    ADD COLUMN `executor_stagger_seconds` int NOT NULL DEFAULT 30
        COMMENT '错位间隔秒数；0=同一时刻触发（仅 ALL 有效）' AFTER `executor_route_strategy`;

ALTER TABLE `schedule_task_instance`
    ADD COLUMN `stagger_index` int NOT NULL DEFAULT 0
        COMMENT '本批次内错位序号（0 起）' AFTER `executor_user_id`;

-- 历史执行人迁移
INSERT INTO schedule_task_executor (task_def_id, user_id, sort_order, status)
SELECT id, executor_user_id, 0, 1
FROM schedule_task_def
WHERE executor_user_id IS NOT NULL
  AND is_deleted = 0
  AND NOT EXISTS (SELECT 1
                  FROM schedule_task_executor e
                  WHERE e.task_def_id = schedule_task_def.id
                    AND e.user_id = schedule_task_def.executor_user_id);

UPDATE schedule_task_def SET executor_route_strategy = 'ALL' WHERE executor_route_strategy IS NULL OR executor_route_strategy = '';
UPDATE schedule_task_def SET executor_stagger_seconds = 30 WHERE executor_stagger_seconds IS NULL;
