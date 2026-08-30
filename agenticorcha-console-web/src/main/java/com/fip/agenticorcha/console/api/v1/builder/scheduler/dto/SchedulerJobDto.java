package com.nxin.agenticorcha.console.api.v1.builder.scheduler.dto;

import java.time.Instant;

/**
 * Wire contract for {@code /api/v1/scheduler/jobs*} — see PHASE4-PLAN §3.6.
 */
public record SchedulerJobDto(
        String id,
        String name,
        String cron,
        String targetType,
        String targetId,
        String status,
        Instant lastRunAt,
        Instant nextRunAt
) {
}