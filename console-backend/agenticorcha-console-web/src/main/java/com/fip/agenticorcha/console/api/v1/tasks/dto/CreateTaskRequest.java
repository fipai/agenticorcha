package com.fip.agenticorcha.console.api.v1.tasks.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;

import java.util.List;

public record CreateTaskRequest(
        @NotBlank String name,
        @NotBlank String goal,
        @NotBlank String taskType,
        @NotBlank String agentId,
        String triggerType,
        String triggerSpec,
        String inputSpec,
        String executionPolicy,
        @NotEmpty List<@Valid DeliverableSpecRequest> deliverableSpecs) {
}
