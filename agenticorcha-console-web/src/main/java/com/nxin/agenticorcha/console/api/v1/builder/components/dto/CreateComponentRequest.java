package com.nxin.agenticorcha.console.api.v1.builder.components.dto;

import jakarta.validation.constraints.NotBlank;

import java.util.List;

/**
 * Request body for {@code POST /api/v1/components} and {@code PUT /api/v1/components/{id}}.
 */
public record CreateComponentRequest(
        @NotBlank String name,
        @NotBlank String type,
        String category,
        String content,
        String description,
        List<String> tags,
        Boolean published
) {
}