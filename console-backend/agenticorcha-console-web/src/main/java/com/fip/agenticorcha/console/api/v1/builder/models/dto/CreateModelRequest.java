package com.fip.agenticorcha.console.api.v1.builder.models.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Request body for {@code POST /api/v1/models}.
 *
 * <p>Field mapping mirrors fip's {@code LlmConfig} ORM
 * ({@code model_id}, {@code display_name}, {@code base_url},
 * {@code model_name}, {@code api_key}, {@code is_default}). The
 * Console-side {@link ModelDto} is a thinner camelCase view; the
 * wire payload to fip is snake_case per the {@code /api/v1/models}
 * contract (PHASE2-PLAN §3.4).
 */
public record CreateModelRequest(
        @NotBlank @Size(max = 64) String modelId,
        @Size(max = 128) String displayName,
        @Size(max = 255) String baseUrl,
        @Size(max = 128) String modelName,
        @Size(max = 255) String apiKey,
        Boolean isDefault
) {

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("model_id", modelId);
        m.put("display_name", (displayName == null || displayName.isBlank()) ? modelId : displayName);
        m.put("base_url", baseUrl == null ? "" : baseUrl);
        m.put("model_name", modelName == null ? "" : modelName);
        m.put("api_key", apiKey == null ? "" : apiKey);
        m.put("is_default", isDefault != null && isDefault);
        return m;
    }
}