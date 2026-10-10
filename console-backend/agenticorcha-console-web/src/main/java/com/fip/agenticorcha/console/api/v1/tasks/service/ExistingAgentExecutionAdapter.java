package com.fip.agenticorcha.console.api.v1.tasks.service;

import com.fip.agenticorcha.console.api.v1.tasks.domain.TaskDefinition;
import com.fip.chatbot.schedule.domain.StructuredAgentExecutionRequest;
import com.fip.chatbot.schedule.domain.StructuredAgentExecutionResult;
import com.fip.chatbot.schedule.service.StructuredTaskExecutionService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * P0 adapter boundary. The existing gateway integration is wired in the next
 * execution slice; keeping this boundary now prevents task APIs from coupling
 * to the legacy synchronous conversation implementation.
 */
@Component
public class ExistingAgentExecutionAdapter implements TaskExecutionPort {
    @Autowired(required = false)
    private StructuredTaskExecutionService executionService;

    @Override
    public ExecutionResult execute(TaskDefinition task, UUID runId) {
        if (executionService == null) {
            return new ExecutionResult("FAILED", "EXECUTION_UNAVAILABLE",
                    "旧 Agent 执行器未接入当前控制台进程");
        }
        StructuredAgentExecutionResult result = executionService.execute(
                StructuredAgentExecutionRequest.builder()
                        .taskRunId(runId.toString())
                        .tenantId(task.getTenantId())
                        .taskName(task.getName())
                        .goal(task.getGoal())
                        .agentCode(task.getAgentId())
                        .inputJson(task.getInputSpec())
                        .executorUserId(parseUserId(task.getCreatedBy()))
                        .build());
        if (!result.isAccepted()) {
            return new ExecutionResult("FAILED", result.getErrorCode(), result.getErrorMessage());
        }
        return ExecutionResult.accepted();
    }

    private static Long parseUserId(String raw) {
        try { return raw == null ? 0L : Long.parseLong(raw); }
        catch (NumberFormatException ignored) { return 0L; }
    }
}
