package com.nxin.agenticorcha.console.api.v1.builder.workflows.dto;

import java.util.Map;

/**
 * A node in a workflow — see PHASE4-PLAN §3.5.
 */
public record NodeDto(
        String id,
        String type,
        String name,
        Map<String, Object> config
) {
}