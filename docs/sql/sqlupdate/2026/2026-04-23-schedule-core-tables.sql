-- 定时任务：定义、实例、公司同步 Outbox（与 doc/2026-04-15 定时任务方案 对齐）
-- 执行前请根据环境选择库名

CREATE TABLE IF NOT EXISTS `schedule_task_def`
(
    `id`                 bigint        NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `task_code`          varchar(64)   NOT NULL COMMENT '唯一编码',
    `task_name`          varchar(128)  NOT NULL COMMENT '任务名称',
    `task_desc_md`       text          NULL COMMENT 'Markdown 描述',
    `execute_mode`       varchar(16)   NOT NULL DEFAULT 'AGENT' COMMENT 'AGENT/BIZ_API 预留',
    `task_source`        varchar(32)   NULL COMMENT 'AGENT_CREATED/MANUAL_CREATED',
    `digital_human_code` varchar(64)   NULL COMMENT '数字人编码',
    `task_type`          varchar(32)   NULL COMMENT '业务分类，非路由权威',
    `system_id`          int           NOT NULL DEFAULT 1 COMMENT '业务系统ID（与会话system_id一致）',
    `cron_expr`          varchar(64)   NULL COMMENT 'Cron表达式',
    `once_trigger_time`  datetime      NULL COMMENT '单次触发时间',
    `payload_json`       text          NULL COMMENT '任务执行上下文JSON',
    `executor_user_id`   bigint        NOT NULL COMMENT '执行人用户ID',
    `skill_id`           varchar(50)   NULL COMMENT 'function_detail.code',
    `push_type`          tinyint       NOT NULL DEFAULT 1 COMMENT '1聊天 2邮件',
    `email_to`           varchar(1024) NULL COMMENT '邮件接收人（逗号分隔）',
    `route_strategy`     varchar(32)   NULL COMMENT '路由策略（预留）',
    `retry_max`          int           NULL     DEFAULT 3 COMMENT '最大重试次数',
    `retry_backoff`      varchar(64)   NULL COMMENT '重试退避策略，如5s,30s,120s',
    `status`             tinyint       NOT NULL DEFAULT 1 COMMENT '0禁用 1启用',
    `is_deleted`         tinyint       NOT NULL DEFAULT 0 COMMENT '逻辑删除标记：0未删除 1已删除',
    `deleted_by`         bigint        NULL COMMENT '删除人用户ID',
    `deleted_time`       datetime      NULL COMMENT '删除时间',
    `tenant_id`          varchar(64)   NULL COMMENT '租户ID',
    `created_by`         bigint        NULL COMMENT '创建人用户ID',
    `created_time`       datetime      NULL     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `updated_by`         bigint        NULL COMMENT '更新人用户ID',
    `updated_time`       datetime      NULL     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_task_code` (`task_code`),
    KEY `idx_executor` (`executor_user_id`),
    KEY `idx_tenant` (`tenant_id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='定时任务定义';

CREATE TABLE IF NOT EXISTS `schedule_task_instance`
(
    `id`                     bigint        NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `task_def_id`            bigint        NOT NULL COMMENT '任务定义ID',
    `plan_trigger_time`      datetime      NOT NULL COMMENT '计划触发时间',
    `actual_trigger_time`    datetime      NULL COMMENT '实际触发时间',
    `status`                 tinyint       NOT NULL DEFAULT 0 COMMENT '0INIT 1READY 2RUNNING 3SUCCESS 4FAILED 5CANCELLED',
    `retry_count`            int           NOT NULL DEFAULT 0 COMMENT '当前实例已重试次数',
    `worker_id`              varchar(64)   NULL COMMENT '执行节点标识',
    `executor_user_id`       bigint        NULL COMMENT '执行人用户ID快照',
    `skill_id`               varchar(50)   NULL COMMENT '技能编码快照',
    `push_type`              tinyint       NULL COMMENT '推送类型快照：1聊天 2邮件',
    `email_to`               varchar(1024) NULL COMMENT '邮件接收人快照',
    `payload_json`           text          NULL COMMENT '执行上下文快照JSON',
    `execute_mode`           varchar(16)   NULL COMMENT '执行模式快照',
    `task_source`            varchar(32)   NULL COMMENT '任务来源快照',
    `digital_human_code`     varchar(64)   NULL COMMENT '数字人编码快照',
    `system_id`              int           NOT NULL DEFAULT 1 COMMENT '业务系统ID快照',
    `result_code`            varchar(32)   NULL COMMENT '执行结果码',
    `result_msg`             varchar(1024) NULL COMMENT '执行结果描述',
    `cost_ms`                bigint        NULL COMMENT '执行耗时（毫秒）',
    `trace_id`               varchar(64)   NULL COMMENT '链路追踪ID（执行questionId）',
    `company_work_task_id`   varchar(64)   NULL COMMENT '公司工作任务ID',
    `company_sync_status`    tinyint       NULL     DEFAULT 0 COMMENT '公司同步状态：0未同步 1同步中 2已同步 3同步失败',
    `company_sync_msg`       varchar(512)  NULL COMMENT '公司同步结果消息',
    `company_status_seq`     bigint        NULL     DEFAULT 0 COMMENT '公司同步状态序列号',
    `result_conversation_id` varchar(64)   NULL COMMENT '任务结果会话ID',
    `created_time`           datetime      NULL     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `updated_time`           datetime      NULL     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `idx_def` (`task_def_id`),
    KEY `idx_plan` (`plan_trigger_time`),
    KEY `idx_status` (`status`),
    KEY idx_exec_user_system (executor_user_id, system_id),
    KEY `idx_exec_user` (`executor_user_id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='定时任务实例';

CREATE TABLE IF NOT EXISTS `schedule_company_sync_outbox`
(
    `id`               bigint       NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `task_instance_id` bigint       NOT NULL COMMENT '任务实例ID',
    `op_type`          varchar(32)  NOT NULL COMMENT 'CREATE/IN_PROGRESS/TERMINAL',
    `idempotency_key`  varchar(128) NOT NULL COMMENT '幂等键',
    `status_seq`       bigint       NULL COMMENT '状态序列号（防乱序）',
    `payload_json`     text         NULL COMMENT '同步请求体快照JSON',
    `status`           tinyint      NOT NULL DEFAULT 0 COMMENT '0待处理 1成功 2失败',
    `retry_count`      int          NOT NULL DEFAULT 0 COMMENT '重试次数',
    `last_error`       varchar(512) NULL COMMENT '最近一次错误信息',
    `created_time`     datetime     NULL     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `updated_time`     datetime     NULL     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_idem` (`idempotency_key`),
    KEY `idx_instance` (`task_instance_id`),
    KEY `idx_status` (`status`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='公司任务同步 Outbox';


-- 会话分组
CREATE TABLE IF NOT EXISTS `chat_message_conversation_group`
(
    `id`          BIGINT UNSIGNED                                               NOT NULL AUTO_INCREMENT,
    `user_id`     BIGINT UNSIGNED                                               NOT NULL DEFAULT '0' COMMENT '用户ID',
    `system_id`   INT                                                           NOT NULL DEFAULT '1' COMMENT '系统id',
    `group_name`  VARCHAR(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT '分组名称',
    `is_pinned`   TINYINT(1)                                                    NOT NULL DEFAULT '0' COMMENT '是否置顶：0-否,1-是',
    `pin_time`    DATETIME(3)                                                            DEFAULT NULL COMMENT '置顶时间',
    `status`      TINYINT(1)                                                             DEFAULT '1' COMMENT '状态：0-删除,1-正常',
    `create_time` DATETIME(3)                                                   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    `update_time` DATETIME(3)                                                   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `idx_user_system_status` (`user_id`, `system_id`, `status`, `create_time` DESC),
    KEY `idx_user_system_pinned_create` (`user_id`, `system_id`, `status`, `is_pinned` DESC, `create_time` DESC, `id`
                                         DESC)
) ENGINE = INNODB
  CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci COMMENT '会话分组表';

-- 扩展会话分组置顶类型
ALTER TABLE `chat_message_conversation`
    ADD COLUMN `conversation_type` TINYINT         NOT NULL DEFAULT 1 COMMENT '会话类型：1-正常会话，2-任务会话' AFTER `role_type`,
    ADD COLUMN `group_id`          BIGINT UNSIGNED NOT NULL DEFAULT '0' COMMENT '会话分组id，0表示未分组' AFTER `conversation_type`,
    ADD COLUMN `is_pinned`         TINYINT(1)      NOT NULL DEFAULT '0' COMMENT '是否置顶会话：0-否,1-是' AFTER `group_id`,
    ADD COLUMN `session_pin_time`  DATETIME(3) DEFAULT NULL COMMENT '会话置顶时间' AFTER `is_pinned`;
CREATE INDEX `idx_user_human_system_group_sort` ON `chat_message_conversation` (`user_id`, `human_code`, `system_id`,
                                                                                `status`, `group_id`, `is_pinned` DESC,
                                                                                `session_pin_time` DESC, `update_time`
                                                                                DESC, `id` DESC);
ALTER TABLE chat_message_conversation
    ADD KEY idx_user_type_status_update (user_id, conversation_type, status, update_time DESC);

