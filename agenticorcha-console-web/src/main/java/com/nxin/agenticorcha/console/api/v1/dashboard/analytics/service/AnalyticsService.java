package com.nxin.agenticorcha.console.api.v1.dashboard.analytics.service;

import com.nxin.agenticorcha.console.api.v1.dashboard.dto.AnalyticsDto;
import com.nxin.agenticorcha.console.common.error.BizException;
import com.nxin.agenticorcha.console.common.error.ErrorCode;
import com.nxin.agenticorcha.console.common.principal.UserPrincipal;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * Phase 6 service for {@code GET /api/v1/dashboard/analytics}.
 *
 * <p>Pulls from {@link FipAnalyticsClient} (which falls back to
 * {@link StubFipAnalyticsClient} when fip analytics is not exposed).
 * The translation from fip's snake_case envelope happens in this
 * service, not the controller — see PHASE6-PLAN §3.1 + §5 design point.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AnalyticsService {

    private final FipAnalyticsClient fipAnalyticsClient;

    public AnalyticsDto analytics(UserPrincipal principal) {
        if (principal == null || principal.tenantId() == null) {
            throw new BizException(ErrorCode.AUTH_FORBIDDEN, "tenant missing");
        }
        FipAnalyticsClient.AnalyticsSnapshot snap = fipAnalyticsClient.snapshot(principal);
        return new AnalyticsDto(
                snap.dau(),
                snap.retentionRate7d(),
                snap.conversionRate(),
                snap.totalInvocations(),
                snap.timeseries()
        );
    }
}
