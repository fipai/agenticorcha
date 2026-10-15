package com.fip.agenticorcha.console.api.v1.runtime.overview.dto;

import java.util.List;

/**
 * Runtime health snapshot returned by
 * {@code GET /api/v1/runtime/overview}.
 *
 * <p>Phase 5 — values are aggregated from local health probes (DB, redis,
 * fip) and stub counts when the source is unavailable. Latencies are in
 * milliseconds; rates are in [0, 1].
 */
public record RuntimeOverviewDto(
        int instanceTotal,
        int instanceOnline,
        double qps,
        double errorRate,
        long p95LatencyMs,
        long p99LatencyMs,
        long requestCount24h,
        List<HealthCheckDto> checks,
        int running,
        int queued,
        int completedToday,
        double successRate
) {
}
