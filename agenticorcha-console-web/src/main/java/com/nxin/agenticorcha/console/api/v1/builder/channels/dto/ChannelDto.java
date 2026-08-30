package com.nxin.agenticorcha.console.api.v1.builder.channels.dto;

/**
 * Wire contract for {@code /api/v1/channels*} — see PHASE3-PLAN §3.4.
 */
public record ChannelDto(
        String id,
        String vendor,
        String apiEndpoint,
        String apiKeyRef,
        int rateLimitRpm,
        boolean enabled
) {
}
