package com.nxin.agenticorcha.console.api.v1.builder.knowledge.dto;

import java.time.Instant;
import java.util.List;

/**
 * Wire contract for {@code /api/v1/knowledge*} — see PHASE4-PLAN §3.2.
 */
public record KnowledgeDto(
        String id,
        String name,
        String description,
        List<String> datasetIds,
        IndexConfigDto indexConfig,
        RetrievalConfigDto retrieval,
        Instant createdAt,
        Instant updatedAt
) {
}