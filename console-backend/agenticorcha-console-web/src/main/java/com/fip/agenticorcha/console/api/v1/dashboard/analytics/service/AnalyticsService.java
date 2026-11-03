package com.fip.agenticorcha.console.api.v1.dashboard.analytics.service;

import com.fip.agenticorcha.console.api.v1.dashboard.dto.AnalyticsDto;
import com.fip.agenticorcha.console.common.error.BizException;
import com.fip.agenticorcha.console.common.error.ErrorCode;
import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * {@code GET /api/v1/dashboard/analytics} 的服务层。
 *
 * <p>数据源是 {@link FipAnalyticsClient}（unified gateway 的活跃度聚合）。
 * 这里只做「快照 → DTO」的搬运，不加工数值。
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
                snap.timeseries(),
                snap.dataSource()
        );
    }
}
