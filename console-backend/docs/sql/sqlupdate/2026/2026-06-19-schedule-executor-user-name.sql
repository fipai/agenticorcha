-- [2026-06-19] 定时任务执行人姓名快照（与 executorUserIds 顺序一致回显）

ALTER TABLE `schedule_task_def`
    ADD COLUMN `executor_user_name` varchar(128) NOT NULL DEFAULT ''
        COMMENT '主执行人姓名快照' AFTER `executor_user_id`;

ALTER TABLE `schedule_task_executor`
    ADD COLUMN `user_name` varchar(128) NOT NULL DEFAULT ''
        COMMENT '执行人姓名快照' AFTER `user_id`;
