package com.nxin.agenticorcha.console.api.v1.runtime.optimize.service;

import com.nxin.agenticorcha.console.api.v1.dashboard.dto.TimeBucket;
import com.nxin.agenticorcha.console.api.v1.runtime.optimize.dto.OptimizationDto;
import com.nxin.agenticorcha.console.common.error.BizException;
import com.nxin.agenticorcha.console.common.error.ErrorCode;
import com.nxin.agenticorcha.console.common.principal.UserPrincipal;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Phase 5 service for {@code GET /api/v1/runtime/optimize}.
 *
 * <p>Phase 5 — fip has no feedback / satisfaction endpoint yet. The
 * service returns deterministic stub values for the numeric fields and a
 * 7-day daily rating trend (PHASE5-PLAN §9 risk register: "Optimize 数据
 * 无 fip 来源 → 暂为空 stub; Phase 6 接 fip 反馈端点").
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class OptimizationService {

    private static final int TIMESERIES_DAYS = 7;
    private static final long STUB_TOTAL_FEEDBACK = 432L;
    private static final double STUB_AVG_RATING = 4.2;
    private static final double STUB_RETRY_RATE = 0.05;
    private static final long STUB_AVG_LATENCY_MS = 620;
    private static final long STUB_P95_LATENCY_MS = 1_120;

    public OptimizationDto optimize(UserPrincipal principal) {
        if (principal == null || principal.tenantId() == null) {
            throw new BizException(ErrorCode.AUTH_FORBIDDEN, "tenant missing");
        }

        Map<String, Double> ratingByAgent = new LinkedHashMap<>();
        ratingByAgent.put("alpha", 4.5);
        ratingByAgent.put("beta", 4.0);
        ratingByAgent.put("gamma", 3.8);

        List<TimeBucket> series = buildDailyTimeseries();
        log.debug("optimize tenant={} feedback={} avgRating={}",
                principal.tenantId(), STUB_TOTAL_FEEDBACK, STUB_AVG_RATING);

        return new OptimizationDto(
                STUB_TOTAL_FEEDBACK,
                STUB_AVG_RATING,
                STUB_RETRY_RATE,
                STUB_AVG_LATENCY_MS,
                STUB_P95_LATENCY_MS,
                ratingByAgent,
                series
        );
    }

    private static List<TimeBucket> buildDailyTimeseries() {
        Instant now = Instant.now();
        List<TimeBucket> out = new ArrayList<>(TIMESERIES_DAYS);
        for (int i = TIMESERIES_DAYS - 1; i >= 0; i--) {
            Instant ts = now.minus(Duration.ofDays(i));
            out.add(new TimeBucket(ts, 0L));
        }
        return out;
    }
}