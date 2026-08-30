package com.nxin.agenticorcha.console.api.v1.builder.knowledge.dto;

/**
 * Index configuration for a knowledge base — see PHASE4-PLAN §3.2.
 */
public record IndexConfigDto(
        String type,
        int chunkSize,
        int overlap,
        String embeddingModel
) {
}