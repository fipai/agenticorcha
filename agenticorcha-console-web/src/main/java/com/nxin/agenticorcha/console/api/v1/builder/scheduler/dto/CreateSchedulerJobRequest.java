package com.nxin.agenticorcha.console.api.v1.builder.scheduler.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * Request body for {@code POST /api/v1/scheduler/jobs}.
 */
public record CreateSchedulerJobRequest(
        @NotBlank String name,
        @NotBlank String cron,
        String targetType,
        String targetId
) {
}