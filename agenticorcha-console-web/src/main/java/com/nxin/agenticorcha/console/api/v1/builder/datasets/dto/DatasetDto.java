package com.nxin.agenticorcha.console.api.v1.builder.datasets.dto;

import java.time.Instant;

/**
 * Wire contract for {@code /api/v1/datasets*} — see PHASE4-PLAN §3.1.
 */
public record DatasetDto(
        String id,
        String name,
        String format,
        String version,
        long sizeBytes,
        String status,
        Instant createdAt,
        Instant updatedAt
) {
}