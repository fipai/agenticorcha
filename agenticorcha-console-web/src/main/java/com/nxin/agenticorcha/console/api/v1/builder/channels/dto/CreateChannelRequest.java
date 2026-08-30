package com.nxin.agenticorcha.console.api.v1.builder.channels.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * Request body for {@code POST /api/v1/channels}.
 */
public record CreateChannelRequest(
        @NotBlank String vendor,
        String apiEndpoint,
        String apiKeyRef,
        Integer rateLimitRpm,
        Boolean enabled
) {
}
