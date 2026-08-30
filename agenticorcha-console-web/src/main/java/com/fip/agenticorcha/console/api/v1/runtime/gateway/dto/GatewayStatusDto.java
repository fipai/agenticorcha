package com.nxin.agenticorcha.console.api.v1.runtime.gateway.dto;

import java.util.List;

/**
 * Aggregated LLM-gateway status returned by
 * {@code GET /api/v1/runtime/gateway}.
 *
 * <p>Phase 5 — channels are sourced through the
 * {@code GatewayChannelProvider} abstraction so that the OpenClaw gateway
 * (chat-service) is used when on classpath, and a deterministic stub
 * otherwise.
 */
public record GatewayStatusDto(
        List<GatewayChannelDto> channels,
        long totalRequests,
        double cacheHitRate
) {
}