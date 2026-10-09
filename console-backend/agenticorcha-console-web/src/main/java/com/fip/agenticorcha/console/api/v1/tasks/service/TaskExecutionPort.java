package com.fip.agenticorcha.console.api.v1.tasks.service;

import com.fip.agenticorcha.console.api.v1.tasks.domain.TaskDefinition;

import java.util.UUID;

public interface TaskExecutionPort {
    ExecutionResult execute(TaskDefinition task, UUID runId);

    record ExecutionResult(String status, String errorCode, String errorMessage) {
        public static ExecutionResult accepted() {
            return new ExecutionResult("PENDING", null, null);
        }
    }
}
