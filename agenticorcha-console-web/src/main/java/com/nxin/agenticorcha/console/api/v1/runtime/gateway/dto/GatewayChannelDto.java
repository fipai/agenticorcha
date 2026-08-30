package com.nxin.agenticorcha.console.api.v1.runtime.gateway.dto;

/**
 * Per-channel entry inside {@link GatewayStatusDto}.
 *
 * <p>{@code rateLimitRpm} — configured cap; {@code currentRpm} — observed
 * rate over the last minute (sampled). {@code errorRate} — sliding window
 * in [0, 1].
 */
public record GatewayChannelDto(
        String id,
        String vendor,
        String endpoint,
        int rateLimitRpm,
        int currentRpm,
        long requestCount24h,
        double errorRate
) {
}