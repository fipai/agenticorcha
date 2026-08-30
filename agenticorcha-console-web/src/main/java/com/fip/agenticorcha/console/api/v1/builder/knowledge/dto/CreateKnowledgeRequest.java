package com.nxin.agenticorcha.console.api.v1.builder.knowledge.dto;

import jakarta.validation.constraints.NotBlank;

import java.util.List;

/**
 * Request body for {@code POST /api/v1/knowledge}.
 */
public record CreateKnowledgeRequest(
        @NotBlank String name,
        String description,
        List<String> datasetIds
) {
}