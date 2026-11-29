package com.fip.agenticorcha.console.api.v1.tasks.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record TaskDto(
        UUID id,
        String name,
        String goal,
        String taskType,
        String triggerType,
        String triggerSpec,
        Long scheduleTaskDefId,
        String status,
        String agentId,
        Instant createdAt,
        Instant updatedAt,
        List<TaskRunDto> recentRuns,
        List<BusinessDeliverableDto> deliverables,
        boolean requiresApproval) {
}
