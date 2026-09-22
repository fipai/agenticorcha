package com.fip.agenticorcha.console.api.v1.builder.datasets.dto;

import jakarta.validation.constraints.NotBlank;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Request body for {@code POST /api/v1/datasets}.
 *
 * <p>fip's dataset resource is {@code Resource(type='ds', title, meta)}.
 * {@code name} → {@code title}; {@code format}/{@code version} are
 * flattened into {@code meta} (e.g., {@code "jsonl · 0.1.0"}).
 */
public record CreateDatasetRequest(
        @NotBlank String name,
        String format,
        String version
) {

    public Map<String, Object> toMap() {
        String fmt = format == null ? "" : format;
        String ver = version == null ? "" : version;
        String meta = (fmt.isBlank() ? "" : fmt) + (ver.isBlank() ? "" : " · " + ver);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("title", name);
        m.put("meta", meta);
        return m;
    }
}