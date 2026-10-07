package com.fip.agenticorcha.console.api.v1.builder.channels.dto;

import java.util.List;
import java.util.Map;

/**
 * Phase P2-A.2 wire contract for {@code /api/v1/channels*} — matches the
 * unified gateway's {@code _serialize_channel()} output (gateway/unified_main.py
 * line 1322). Replaces the Phase-3 stub shape ({@code vendor/apiEndpoint/...})
 * with the gateway-backed contract ({@code name/displayName/type/config/...}).
 *
 * <p>Legacy fields ({@code vendor/apiEndpoint/apiKeyRef/rateLimitRpm}) are kept
 * as nullable convenience accessors so any callers that still read them get
 * sensible defaults.
 */
public record ChannelDto(
        String id,
        String name,
        String displayName,
        String type,
        Map<String, Object> config,
        List<String> agents,
        boolean enabled,
        String status,
        String lastCheckAt,
        String lastError,
        String note,
        String createdAt,
        String updatedAt,
        String vendor,
        String apiEndpoint,
        String apiKeyRef,
        Integer rateLimitRpm
) {
}
