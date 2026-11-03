package com.fip.agenticorcha.console.api.v1.builder.models.dto;

/**
 * Wire contract for {@code /api/v1/models*} — see PHASE3-PLAN §3.4.
 *
 * <p>Fields are mirrored 1:1 from fip's {@code LlmConfig} so the Console UI
 * can render / edit every attribute. The thin derived projections
 * ({@code vendor}, {@code contextWindow}, {@code defaultTemperature}) are
 * kept for backward compatibility with the M0 single-page
 * {@code static/index.html}.
 *
 * <p>{@code apiKeyConfigured} replaces the former raw {@code apiKey} field: the
 * provider key never travels back to a browser — the gateway only reports
 * whether one is set, and the UI shows that as a flag. Editing keeps the
 * stored key unless the operator types a new one.
 */
public record ModelDto(
        String id,
        String modelId,
        String displayName,
        String vendor,
        String baseUrl,
        String modelName,
        boolean apiKeyConfigured,
        int contextWindow,
        Double defaultTemperature,
        boolean enabled,
        boolean isDefault
) {
}