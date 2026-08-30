package com.nxin.agenticorcha.console.api.v1.builder.knowledge.dto;

/**
 * Retrieval configuration for a knowledge base — see PHASE4-PLAN §3.2.
 */
public record RetrievalConfigDto(
        String strategy,
        int topK,
        double minScore
) {
}