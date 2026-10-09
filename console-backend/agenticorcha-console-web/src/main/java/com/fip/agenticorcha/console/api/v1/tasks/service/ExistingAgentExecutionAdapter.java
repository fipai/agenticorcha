package com.fip.agenticorcha.console.api.v1.tasks.service;

import com.fip.agenticorcha.console.api.v1.tasks.domain.TaskDefinition;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * P0 adapter boundary. The existing gateway integration is wired in the next
 * execution slice; keeping this boundary now prevents task APIs from coupling
 * to the legacy synchronous conversation implementation.
 */
@Component
public class ExistingAgentExecutionAdapter implements TaskExecutionPort {
    @Override
    public ExecutionResult execute(TaskDefinition task, UUID runId) {
        return ExecutionResult.accepted();
    }
}
