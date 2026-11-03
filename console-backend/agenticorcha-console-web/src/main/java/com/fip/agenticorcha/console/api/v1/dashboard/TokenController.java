package com.fip.agenticorcha.console.api.v1.dashboard;

import com.fip.agenticorcha.console.api.v1.dashboard.dto.TokenUsageDto;
import com.fip.agenticorcha.console.api.v1.dashboard.service.TokenService;
import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Phase 5 dashboard-token surface. Aggregated token usage (by agent /
 time / vendor). Stub values until fip exposes the metrics endpoint.
 */
@RestController
@RequestMapping("/api/v1/dashboard")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('viewer','member','admin','owner')")
public class TokenController {

    private final TokenService tokenService;

    @GetMapping("/token")
    public TokenUsageDto tokenUsage(@AuthenticationPrincipal UserPrincipal principal) {
        return tokenService.tokenUsage(principal);
    }
}