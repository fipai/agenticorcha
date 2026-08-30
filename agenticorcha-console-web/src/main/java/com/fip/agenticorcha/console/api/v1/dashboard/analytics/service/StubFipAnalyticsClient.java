package com.nxin.agenticorcha.console.api.v1.dashboard.analytics.service;

import com.nxin.agenticorcha.console.api.v1.dashboard.dto.TimeBucket;
import com.nxin.agenticorcha.console.common.principal.UserPrincipal;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Phase 6 — Stub for the fip analytics endpoint
 * ({@code /api/v1/metrics/analytics}). fip does not yet expose DAU /
 * retention / conversion / invocation aggregates, so this stub returns
 * deterministic placeholder data so the wire contract is observable
 * end-to-end. The "ignored" attribute prevents Spring from self-matching
 * the conditional during bean registration (same trap documented in
 * Phase 4 §6.1 + Phase 5 §6.1 for {@code StubSchedulerJobGateway} /
 * {@code StubGatewayChannelProvider}).
 *
 * <p>When fip exposes the analytics endpoint, the
 * {@link com.nxin.agenticorcha.console.integration.fip.FipUnifiedRestTemplate}-backed
 * client should replace this stub; the {@link AnalyticsService}
 * abstraction already depends on this via constructor injection.
 */
@Component
@ConditionalOnMissingBean(
        value = FipAnalyticsClient.class,
        ignored = StubFipAnalyticsClient.class)
@Slf4j
public class StubFipAnalyticsClient implements FipAnalyticsClient {

    private static final int TIMESERIES_DAYS = 30;
    private static final long STUB_DAU = 1_250L;
    private static final double STUB_RETENTION_7D = 0.42;
    private static final double STUB_CONVERSION = 0.083;
    private static final long STUB_TOTAL_INVOCATIONS = 92_345L;

    @Value("${agenticorcha.fip.analytics-base-url:http://localhost:8081}")
    private String baseUrl;

    @Override
    public AnalyticsSnapshot snapshot(UserPrincipal principal) {
        log.debug("StubFipAnalyticsClient snapshot tenant={} baseUrl={} (fip analytics not wired yet)",
                principal != null ? principal.tenantId() : null, baseUrl);
        return new AnalyticsSnapshot(
                STUB_DAU,
                STUB_RETENTION_7D,
                STUB_CONVERSION,
                STUB_TOTAL_INVOCATIONS,
                buildDailyTimeseries()
        );
    }

    private static List<TimeBucket> buildDailyTimeseries() {
        Instant now = Instant.now();
        List<TimeBucket> out = new ArrayList<>(TIMESERIES_DAYS);
        for (int i = TIMESERIES_DAYS - 1; i >= 0; i--) {
            Instant ts = now.minus(Duration.ofDays(i));
            // Sinusoidal stub: each day oscillates around the average
            // invocation count so the chart has a visible shape.
            long tokens = 2_500L + (long) (500L * Math.sin(i / 3.0));
            out.add(new TimeBucket(ts, tokens));
        }
        return out;
    }
}
