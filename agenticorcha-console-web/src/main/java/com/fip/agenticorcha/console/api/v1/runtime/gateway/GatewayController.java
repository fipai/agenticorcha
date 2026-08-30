package com.nxin.agenticorcha.console.api.v1.runtime.gateway;

import com.nxin.agenticorcha.console.api.v1.runtime.gateway.dto.GatewayChannelDto;
import com.nxin.agenticorcha.console.api.v1.runtime.gateway.dto.GatewayStatusDto;
import com.nxin.agenticorcha.console.api.v1.runtime.gateway.service.GatewayService;
import com.nxin.agenticorcha.console.common.principal.UserPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Phase 5 runtime-gateway surface. Read = member/admin/owner;
 * rate-limit mutation = admin/owner.
 */
@RestController
@RequestMapping("/api/v1/runtime/gateway")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('member','admin','owner')")
public class GatewayController {

    private final GatewayService gatewayService;

    @GetMapping
    public GatewayStatusDto status(@AuthenticationPrincipal UserPrincipal principal) {
        return gatewayService.status(principal);
    }

    @PutMapping("/{channelId}/limit")
    @PreAuthorize("hasAnyRole('admin','owner')")
    public GatewayChannelDto setRateLimit(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("channelId") String channelId,
            @RequestParam("rateLimitRpm") int rateLimitRpm) {
        return gatewayService.setRateLimit(principal, channelId, rateLimitRpm);
    }
}