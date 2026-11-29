package com.fip.agenticorcha.console.api.v1.tasks.agent;

/**
 * agent 执行失败的台内事件。
 *
 * <p>与成功通道（{@code StructuredTaskReplyEvent}）**刻意分开** ——
 * 复用成功事件会让 {@code TaskReplyEventListener} 把一条失败当成正常回复，
 * 把 run 标成 SUCCEEDED。失败必须走自己的一条通道。
 *
 * @param taskRunId    任务 run id（字符串形态，与 core 侧 DTO 一致）
 * @param tenantId     租户 slug
 * @param errorCode    机器可读的错误分类，会原样写进 {@code task_runs.error_code}
 * @param errorMessage 人能读的说明
 */
public record AgentExecutionFailureEvent(
        String taskRunId,
        String tenantId,
        String errorCode,
        String errorMessage) {
}
