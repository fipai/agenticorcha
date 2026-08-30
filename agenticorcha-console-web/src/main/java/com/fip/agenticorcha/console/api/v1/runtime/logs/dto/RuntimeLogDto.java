package com.fip.agenticorcha.console.api.v1.runtime.logs.dto;

import java.time.Instant;
import java.util.Map;

/**
 * Wire contract for runtime-log entries.
 *
 * <p>Returned by {@code GET /api/v1/runtime/logs} and
 * {@code GET /api/v1/runtime/logs/{id}}. {@code context} is a free-form
 * key/value bag (requestId, traceId, userId, …).
 */
public record RuntimeLogDto(
        String id,
        Instant timestamp,
        String level,
        String agentId,
        String skillId,
        String tenantId,
        String message,
        String stackTrace,
        Map<String, Object> context
) {
}