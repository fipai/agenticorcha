package com.fip.agenticorcha.console.api.v1.runtime.logs.dto;

import java.time.Instant;

/**
 * Query parameters for {@code GET /api/v1/runtime/logs}.
 *
 * <p>Time-window bounds {@code from} / {@code to} are mandatory (1-based) —
 * defaults applied by the controller when not provided. {@code level} and
 * {@code agentId} are optional exact-match filters.
 */
public record LogQueryRequest(
        Instant from,
        Instant to,
        String level,
        String agentId,
        String skillId,
        Integer page,
        Integer pageSize
) {
}