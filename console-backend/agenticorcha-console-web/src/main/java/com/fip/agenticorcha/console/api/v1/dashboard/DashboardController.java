package com.fip.agenticorcha.console.api.v1.dashboard;

import com.fip.agenticorcha.console.api.v1.dashboard.dto.DashboardOverviewDto;
import com.fip.agenticorcha.console.api.v1.dashboard.service.DashboardService;
import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Phase 2 dashboard surface. Single overview endpoint.
 *
 * <p>Replaces the Phase 1 {@code StubsController#listUsers} pattern: returns
 * a real DTO via Spring's default Jackson serialization.
 */
@RestController
@RequestMapping("/api/v1/dashboard")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('viewer','member','admin','owner')")
public class DashboardController {

    private final DashboardService dashboardService;

    @GetMapping("/overview")
    public DashboardOverviewDto overview(
            @AuthenticationPrincipal UserPrincipal principal) {
        return dashboardService.overview(principal);
    }
}