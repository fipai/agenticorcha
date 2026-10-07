package com.fip.agenticorcha.console.api.v1.builder.models.dto;

/**
 * Wire contract for {@code /api/v1/models*} — see PHASE3-PLAN §3.4.
 *
 * <p>Fields are mirrored 1:1 from fip's {@code LlmConfig} so the Console UI
 * can render / edit every attribute. The thin derived projections
 * ({@code vendor}, {@code contextWindow}, {@code defaultTemperature}) are
 * kept for backward compatibility with the M0 single-page
 * {@code static/index.html}.
 */
public record ModelDto(
        String id,
        String modelId,
        String displayName,
        String vendor,
        String baseUrl,
        String modelName,
        String apiKey,
        int contextWindow,
        Double defaultTemperature,
        boolean enabled,
        boolean isDefault
) {
}