package com.nxin.agenticorcha.console.api.v1.builder.components.dto;

import java.time.Instant;
import java.util.List;

/**
 * Wire contract for {@code /api/v1/components*} — see PHASE4-PLAN §3.3.
 */
public record ComponentDto(
        String id,
        String name,
        String type,
        String category,
        String content,
        String description,
        List<String> tags,
        boolean published,
        String author,
        Instant createdAt,
        Instant updatedAt
) {
}