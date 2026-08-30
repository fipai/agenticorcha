package com.nxin.agenticorcha.console.api.v1.builder.workflows.dto;

import java.time.Instant;
import java.util.List;

/**
 * Wire contract for {@code /api/v1/workflows*} — see PHASE4-PLAN §3.5.
 */
public record WorkflowDto(
        String id,
        String name,
        String description,
        List<NodeDto> nodes,
        List<EdgeDto> edges,
        String entryNodeId,
        boolean published,
        Instant createdAt,
        Instant updatedAt
) {
}