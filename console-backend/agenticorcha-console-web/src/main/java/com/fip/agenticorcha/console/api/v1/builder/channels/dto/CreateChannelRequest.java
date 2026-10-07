package com.fip.agenticorcha.console.api.v1.builder.channels.dto;

import jakarta.validation.constraints.NotBlank;

import java.util.Map;

/**
 * Phase P2-A.2 — request body for {@code POST/PUT /api/v1/channels*}.
 *
 * <p>Aligned with the gateway's {@code _Channel} model (name/displayName/type/
 * config/enabled). Legacy fields ({@code vendor/apiEndpoint/apiKeyRef/
 * rateLimitRpm}) are kept optional for backward compatibility with any
 * non-{@code Channels.jsx} caller.
 */
public record CreateChannelRequest(
        @NotBlank String name,
        String displayName,
        String type,
        Map<String, Object> config,
        Boolean enabled,
        String note,
        String vendor,
        String apiEndpoint,
        String apiKeyRef,
        Integer rateLimitRpm
) {
}
