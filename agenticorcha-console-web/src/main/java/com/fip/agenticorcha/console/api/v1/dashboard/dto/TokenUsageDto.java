package com.nxin.agenticorcha.console.api.v1.dashboard.dto;

import java.util.List;
import java.util.Map;

/**
 * Aggregated token usage returned by {@code GET /api/v1/dashboard/token}.
 *
 * <p>Phase 5 — fip token-metrics endpoint is not yet available, so the service
 * returns deterministic stub buckets with zero values and a small set of known
 * agent / vendor keys so the frontend renders correctly.
 */
public record TokenUsageDto(
        long totalTokens,
        long promptTokens,
        long completionTokens,
        Map<String, Long> byAgent,
        Map<String, Long> byVendor,
        List<TimeBucket> timeseries
) {
}