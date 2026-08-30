package com.nxin.agenticorcha.console.api.v1.builder.models.dto;

/**
 * Wire contract for {@code /api/v1/models*} — see PHASE3-PLAN §3.4.
 */
public record ModelDto(
        String id,
        String vendor,
        String modelName,
        int contextWindow,
        Double defaultTemperature,
        boolean enabled
) {
}
