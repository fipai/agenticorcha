package com.fip.agenticorcha.console.api.v1.tasks.dto;

import java.time.Instant;
import java.util.UUID;

public record TaskStepRunDto(
        UUID id,
        int stepIndex,
        String name,
        String status,
        String inputPayload,
        String outputPayload,
        String errorCode,
        String errorMessage,
        Instant startedAt,
        Instant completedAt) {
}
