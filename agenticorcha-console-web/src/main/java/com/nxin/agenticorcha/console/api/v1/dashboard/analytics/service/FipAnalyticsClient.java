package com.nxin.agenticorcha.console.api.v1.dashboard.analytics.service;

import com.nxin.agenticorcha.console.api.v1.dashboard.dto.TimeBucket;
import com.nxin.agenticorcha.console.common.principal.UserPrincipal;

import java.util.List;

/**
 * Phase 6 — Interface for fetching aggregated analytics data from fip.
 *
 * <p>The {@link StubFipAnalyticsClient} provides deterministic data
 * until fip exposes its {@code /api/v1/metrics/analytics} endpoint.
 * Active when no other {@code FipAnalyticsClient} bean is on the
 * classpath (the {@code ignored=StubFipAnalyticsClient.class} prevents
 * the conditional from self-matching during bean registration).
 */
public interface FipAnalyticsClient {

    /**
     * Snapshot of the platform's headline analytics: daily active users,
     * 7-day retention, conversion rate, total invocations, and a 30-day
     * daily invocations timeseries.
     */
    AnalyticsSnapshot snapshot(UserPrincipal principal);

    /**
     * Plain snapshot holder. Using a record keeps the interface free of
     * DTO dependencies — the {@link AnalyticsService} translates this
     * to {@link com.nxin.agenticorcha.console.api.v1.dashboard.dto.AnalyticsDto}.
     */
    record AnalyticsSnapshot(
            long dau,
            double retentionRate7d,
            double conversionRate,
            long totalInvocations,
            List<TimeBucket> timeseries
    ) {
    }
}
