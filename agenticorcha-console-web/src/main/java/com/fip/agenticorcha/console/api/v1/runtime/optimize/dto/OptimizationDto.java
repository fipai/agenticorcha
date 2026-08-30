package com.nxin.agenticorcha.console.api.v1.runtime.optimize.dto;

import com.nxin.agenticorcha.console.api.v1.dashboard.dto.TimeBucket;

import java.util.List;
import java.util.Map;

/**
 * Effect-optimization data returned by
 * {@code GET /api/v1/runtime/optimize}.
 *
 * <p>Phase 5 — feedback / satisfaction metrics are not yet exposed by fip,
 * so the controller returns deterministic stub values. {@code avgRating}
 * is in [0, 5]; {@code retryRate} in [0, 1].
 */
public record OptimizationDto(
        long totalFeedback,
        double avgRating,
        double retryRate,
        long avgLatencyMs,
        long p95LatencyMs,
        Map<String, Double> ratingByAgent,
        List<TimeBucket> timeseries
) {
}