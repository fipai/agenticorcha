package com.fip.agenticorcha.console.api.v1.tasks.dto;

import java.time.Instant;
import java.util.UUID;

public record TaskRunDto(
        UUID id,
        UUID taskDefinitionId,
        String status,
        String triggerSource,
        Instant startedAt,
        Instant completedAt,
        String errorCode,
        String errorMessage,
        String reviewedBy,
        Instant reviewedAt,
        String reviewReason,
        Long approvalDecisionId,
        UUID approvalCaseId,
        Instant approvalSubmittedAt) {
}
