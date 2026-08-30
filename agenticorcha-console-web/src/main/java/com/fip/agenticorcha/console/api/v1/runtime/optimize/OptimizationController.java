package com.nxin.agenticorcha.console.api.v1.runtime.optimize;

import com.nxin.agenticorcha.console.api.v1.runtime.optimize.dto.OptimizationDto;
import com.nxin.agenticorcha.console.api.v1.runtime.optimize.service.OptimizationService;
import com.nxin.agenticorcha.console.common.principal.UserPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Phase 5 runtime-optimize surface.
 */
@RestController
@RequestMapping("/api/v1/runtime/optimize")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('member','admin','owner')")
public class OptimizationController {

    private final OptimizationService optimizationService;

    @GetMapping
    public OptimizationDto optimize(@AuthenticationPrincipal UserPrincipal principal) {
        return optimizationService.optimize(principal);
    }
}