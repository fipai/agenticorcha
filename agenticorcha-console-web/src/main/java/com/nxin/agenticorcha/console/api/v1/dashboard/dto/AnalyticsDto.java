package com.nxin.agenticorcha.console.api.v1.dashboard.dto;

import java.util.List;

/**
 * Wire contract for {@code GET /api/v1/dashboard/analytics} — see
 * PHASE6-PLAN §3.1. The {@code timeseries} field reuses the Phase 2/5
 * {@link TimeBucket} (re-tokenized as a daily invocations count).
 */
public record AnalyticsDto(
        long dau,
        double retentionRate7d,
        double conversionRate,
        long totalInvocations,
        List<TimeBucket> timeseries
) {
}
