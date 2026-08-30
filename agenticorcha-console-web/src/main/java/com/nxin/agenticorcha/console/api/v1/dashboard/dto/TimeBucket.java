package com.nxin.agenticorcha.console.api.v1.dashboard.dto;

import java.time.Instant;

/**
 * Single time-windowed bucket used by token-usage and optimization timeseries.
 *
 * <p>Wire contract shared by {@link TokenUsageDto} and
 * {@code OptimizationDto}. UTC {@link Instant}, ISO 8601 serialized.
 */
public record TimeBucket(
        Instant timestamp,
        long tokens
) {
}