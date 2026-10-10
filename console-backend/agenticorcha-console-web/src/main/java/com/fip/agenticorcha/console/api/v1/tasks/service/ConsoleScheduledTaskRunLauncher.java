package com.fip.agenticorcha.console.api.v1.tasks.service;

import com.fip.agenticorcha.console.api.v1.tasks.domain.TaskDefinition;
import com.fip.agenticorcha.console.api.v1.tasks.domain.TaskRun;
import com.fip.agenticorcha.console.api.v1.tasks.repo.TaskDefinitionRepository;
import com.fip.agenticorcha.console.api.v1.tasks.repo.TaskRunRepository;
import com.fip.chatbot.schedule.domain.ScheduleTaskDef;
import com.fip.chatbot.schedule.domain.ScheduleTaskInstance;
import com.fip.chatbot.schedule.domain.StructuredAgentExecutionRequest;
import com.fip.chatbot.schedule.service.ScheduledTaskRunLauncher;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.UUID;

/** 定时实例执行前，为新任务创建独立 TaskRun 并返回结构化执行上下文。 */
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
        TaskRun run = runRepository.findByTenantIdAndIdempotencyKey(tenantId, idempotency).orElseGet(() -> {
            TaskRun created = new TaskRun();
            created.setTenantId(tenantId); created.setTaskDefinitionId(taskId);
            created.setTriggerSource(triggerSource); created.setIdempotencyKey(idempotency);
            created.setStartedAt(Instant.now()); return runRepository.save(created);
        });
        return StructuredAgentExecutionRequest.builder()
                .taskRunId(run.getId().toString()).tenantId(tenantId).taskName(task.getName())
                .goal(task.getGoal()).agentCode(task.getAgentId()).inputJson(task.getInputSpec())
                .build();
    }
}
