package com.nxin.agenticorcha.console.api.v1.builder.datasets.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * Request body for {@code POST /api/v1/datasets}.
 */
public record CreateDatasetRequest(
        @NotBlank String name,
        String format,
        String version
) {
}