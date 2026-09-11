package com.fip.agenticorcha.console.api.v1.builder.knowledge.dto;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Index configuration for a knowledge base — see PHASE4-PLAN §3.2.
 */
public record IndexConfigDto(
        String type,
        int chunkSize,
        int overlap,
        String embeddingModel
) {

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("type", type);
        m.put("chunk_size", chunkSize);
        m.put("overlap", overlap);
        m.put("embedding_model", embeddingModel);
        return m;
    }
}