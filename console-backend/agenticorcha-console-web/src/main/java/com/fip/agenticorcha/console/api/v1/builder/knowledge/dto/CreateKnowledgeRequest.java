package com.fip.agenticorcha.console.api.v1.builder.knowledge.dto;

import jakarta.validation.constraints.NotBlank;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Request body for {@code POST /api/v1/knowledge}.
 *
 * <p>fip's knowledge resource is {@code Resource(type='kb', title, meta)}.
 * {@code name} → {@code title}; {@code description} → {@code meta}.
 * {@code datasetIds} is acknowledged in the wire contract but not
 * persisted by the current {@code Resource} ORM (returns empty list
 * on read until a join table lands).
 */
public record CreateKnowledgeRequest(
        @NotBlank String name,
        String description,
        List<String> datasetIds
) {

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("title", name);
        m.put("meta", description == null ? "" : description);
        return m;
    }
}