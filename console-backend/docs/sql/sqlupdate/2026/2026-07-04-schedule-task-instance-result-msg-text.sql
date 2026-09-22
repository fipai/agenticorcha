-- [2026-07-04] 定时任务实例 result_msg 扩为 text，避免长异常信息写入失败导致状态无法落 FAILED

ALTER TABLE `schedule_task_instance`
    MODIFY COLUMN `result_msg` text NULL COMMENT '执行结果描述';
