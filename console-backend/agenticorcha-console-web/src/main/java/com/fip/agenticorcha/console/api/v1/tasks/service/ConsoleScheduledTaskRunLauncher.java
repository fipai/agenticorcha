package com.fip.agenticorcha.console.api.v1.tasks.service;

import com.fip.agenticorcha.console.api.v1.tasks.domain.TaskDefinition;
import com.fip.agenticorcha.console.api.v1.tasks.domain.TaskRun;
import com.fip.agenticorcha.console.api.v1.tasks.domain.TaskStatus;
import com.fip.agenticorcha.console.api.v1.tasks.repo.TaskDefinitionRepository;
import com.fip.agenticorcha.console.api.v1.tasks.repo.TaskRunRepository;
import com.fip.chatbot.schedule.domain.ScheduleTaskDef;
import com.fip.chatbot.schedule.domain.ScheduleTaskInstance;
import com.fip.chatbot.schedule.domain.StructuredAgentExecutionRequest;
import com.fip.chatbot.schedule.service.ScheduledTaskRunLauncher;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.UUID;

/** 定时实例执行前，为新任务创建独立 TaskRun 并返回结构化执行上下文。 */
@Slf4j
@Component
public class ConsoleScheduledTaskRunLauncher implements ScheduledTaskRunLauncher {
    @Resource private TaskDefinitionRepository taskRepository;
    @Resource private TaskRunRepository runRepository;

    @Override
    public StructuredAgentExecutionRequest launch(String taskDefinitionId, String triggerSource,
                                                  ScheduleTaskInstance instance, ScheduleTaskDef definition) {
        UUID taskId;
        try { taskId = UUID.fromString(taskDefinitionId); } catch (IllegalArgumentException ex) { return null; }
        String tenantId = definition == null ? null : definition.getTenantId();
        TaskDefinition task = taskRepository.findByTenantIdAndId(tenantId, taskId).orElse(null);
        if (task == null) return null;
        String idempotency = tenantId + ":" + taskId + ":schedule:" + instance.getTraceId();
        TaskRun run = runRepository.findByTenantIdAndIdempotencyKey(tenantId, idempotency).orElse(null);
        if (run == null) {
            // 上一条还挂在审批门禁上 → 本轮不新建、不执行。
            // 否则每次调度都会堆一条新的待审决策，人要批的清单会越滚越长。
            TaskRun pending = pendingApprovalRun(tenantId, taskId, task);
            if (pending != null) {
                log.info("schedule run skipped: previous run still waiting for approval taskRunId={}",
                        pending.getId());
                return StructuredAgentExecutionRequest.builder()
                        .skipReason("上一条执行仍在等待审批（run " + pending.getId() + "），本轮不再新建执行")
                        .build();
            }
            run = new TaskRun();
            run.setTenantId(tenantId); run.setTaskDefinitionId(taskId);
            // 后台线程没有请求上下文，tenant_uuid 只能从任务定义上带下来。
            run.setTenantUuid(task.getTenantUuid());
            run.setTriggerSource(triggerSource); run.setIdempotencyKey(idempotency);
            run.setStartedAt(Instant.now()); run = runRepository.save(run);
        }
        return StructuredAgentExecutionRequest.builder()
                .taskRunId(run.getId().toString()).tenantId(tenantId).taskName(task.getName())
                .goal(task.getGoal()).agentCode(task.getAgentId()).inputJson(task.getInputSpec())
                .build();
    }

    private TaskRun pendingApprovalRun(String tenantId, UUID taskId, TaskDefinition task) {
        if (!Boolean.TRUE.equals(task.getRequiresApproval())) return null;
        return runRepository
                .findFirstByTenantIdAndTaskDefinitionIdAndStatusOrderByCreatedAtDesc(
                        tenantId, taskId, TaskStatus.WAITING_APPROVAL.name())
                .orElse(null);
    }
}
