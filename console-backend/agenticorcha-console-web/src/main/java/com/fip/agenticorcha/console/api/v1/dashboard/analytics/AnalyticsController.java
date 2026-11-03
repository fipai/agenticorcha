package com.fip.agenticorcha.console.api.v1.dashboard.analytics;

import com.fip.agenticorcha.console.api.v1.dashboard.analytics.service.AnalyticsService;
import com.fip.agenticorcha.console.api.v1.dashboard.dto.AnalyticsDto;
import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Phase 6 dashboard-analytics surface.
 *
 * <p>Single endpoint that aggregates DAU / 7-day retention / conversion
 * rate / total invocations / 30-day daily timeseries. Sources come from
 * {@code FipAnalyticsClient} (currently
 * {@code StubFipAnalyticsClient} until fip exposes its analytics
 * endpoint).
 */
@RestController
@RequestMapping("/api/v1/dashboard")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('viewer','member','admin','owner')")
public class AnalyticsController {

    private final AnalyticsService analyticsService;

    @GetMapping("/analytics")
    public AnalyticsDto analytics(@AuthenticationPrincipal UserPrincipal principal) {
        return analyticsService.analytics(principal);
    }
}
