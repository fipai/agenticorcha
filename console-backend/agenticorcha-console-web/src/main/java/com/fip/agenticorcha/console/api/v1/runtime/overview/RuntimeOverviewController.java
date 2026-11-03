package com.fip.agenticorcha.console.api.v1.runtime.overview;

import com.fip.agenticorcha.console.api.v1.runtime.overview.dto.RuntimeOverviewDto;
import com.fip.agenticorcha.console.api.v1.runtime.overview.service.RuntimeOverviewService;
import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Phase 5 runtime-overview surface.
 */
@RestController
@RequestMapping("/api/v1/runtime/overview")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('viewer','member','admin','owner')")
public class RuntimeOverviewController {

    private final RuntimeOverviewService runtimeOverviewService;

    @GetMapping
    public RuntimeOverviewDto overview(@AuthenticationPrincipal UserPrincipal principal) {
        return runtimeOverviewService.overview(principal);
    }
}