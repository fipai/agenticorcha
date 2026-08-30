package com.nxin.agenticorcha.console.api.v1.runtime.gateway.service;

import com.nxin.agenticorcha.console.api.v1.runtime.gateway.dto.GatewayChannelDto;
import com.nxin.agenticorcha.console.api.v1.runtime.gateway.dto.GatewayStatusDto;
import com.nxin.agenticorcha.console.common.error.BizException;
import com.nxin.agenticorcha.console.common.error.ErrorCode;
import com.nxin.agenticorcha.console.common.principal.UserPrincipal;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Phase 5 service for the {@code /api/v1/runtime/gateway*} surface.
 *
 * <p>Depends only on {@link GatewayChannelProvider}; the chat-service
 * OpenClaw gateway is reached only through the wrapper implementation
 * ({@link OpenClawGatewayChannelProvider}) — never directly here.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class GatewayService {

    private static final int DEFAULT_RATE_LIMIT_RPM = 1000;

    private final GatewayChannelProvider channelProvider;

    public GatewayStatusDto status(UserPrincipal principal) {
        if (principal == null || principal.tenantId() == null) {
            throw new BizException(ErrorCode.AUTH_FORBIDDEN, "tenant missing");
        }
        List<GatewayChannelDto> channels = channelProvider.listChannels();
        long total = 0L;
        for (GatewayChannelDto c : channels) {
            total += c.requestCount24h();
        }
        return new GatewayStatusDto(channels, total, 0.0);
    }

    public GatewayChannelDto setRateLimit(UserPrincipal principal, String channelId, int rateLimitRpm) {
        if (principal == null || principal.tenantId() == null) {
            throw new BizException(ErrorCode.AUTH_FORBIDDEN, "tenant missing");
        }
        if (channelId == null || channelId.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "channelId is required");
        }
        if (rateLimitRpm < 0 || rateLimitRpm > 1_000_000) {
            throw new BizException(ErrorCode.VALIDATION_ERROR,
                    "rateLimitRpm out of range: " + rateLimitRpm);
        }
        boolean ok = channelProvider.setRateLimit(channelId, rateLimitRpm);
        if (!ok) {
            throw new BizException(ErrorCode.RESOURCE_NOT_FOUND,
                    "channel not adjustable: " + channelId);
        }
        List<GatewayChannelDto> channels = channelProvider.listChannels();
        for (GatewayChannelDto c : channels) {
            if (channelId.equals(c.id())) {
                return c;
            }
        }
        return new GatewayChannelDto(channelId, "", "", rateLimitRpm, 0, 0L, 0.0);
    }

    @SuppressWarnings("unused")
    private static int saneDefault(int in) {
        return in <= 0 ? DEFAULT_RATE_LIMIT_RPM : in;
    }
}