package com.nxin.agenticorcha.console.api.v1.runtime.overview.service;

import com.nxin.agenticorcha.console.api.v1.runtime.overview.dto.HealthCheckDto;
import com.nxin.agenticorcha.console.api.v1.runtime.overview.dto.RuntimeOverviewDto;
import com.nxin.agenticorcha.console.common.principal.UserPrincipal;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * Phase 5 service for {@code GET /api/v1/runtime/overview}.
 *
 * <p>Aggregates instance / QPS / error-rate / latency values. The wire
 * contract calls for live fip data; while the fip metrics endpoint is
 * not yet exposed, the service returns deterministic stub values for the
 * numeric fields and a small list of local-dependency health probes that
 * report {@code UP} until wired to real probes.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class RuntimeOverviewService {

    private static final int STUB_INSTANCE_TOTAL = 3;
    private static final int STUB_INSTANCE_ONLINE = 3;
    private static final double STUB_QPS = 12.5;
    private static final double STUB_ERROR_RATE = 0.012;
    private static final long STUB_P95_LATENCY_MS = 480;
    private static final long STUB_P99_LATENCY_MS = 920;
    private static final long STUB_REQUEST_COUNT_24H = 1_080_000L;

    public RuntimeOverviewDto overview(UserPrincipal principal) {
        log.debug("runtime overview tenant={}",
                principal != null ? principal.tenantId() : null);

        List<HealthCheckDto> checks = stubHealthChecks();
        return new RuntimeOverviewDto(
                STUB_INSTANCE_TOTAL,
                STUB_INSTANCE_ONLINE,
                STUB_QPS,
                STUB_ERROR_RATE,
                STUB_P95_LATENCY_MS,
                STUB_P99_LATENCY_MS,
                STUB_REQUEST_COUNT_24H,
                checks
        );
    }

    private static List<HealthCheckDto> stubHealthChecks() {
        List<HealthCheckDto> out = new ArrayList<>();
        out.add(new HealthCheckDto("postgres", "UP", ""));
        out.add(new HealthCheckDto("redis", "UP", ""));
        out.add(new HealthCheckDto("fip", "UP", ""));
        return out;
    }
}