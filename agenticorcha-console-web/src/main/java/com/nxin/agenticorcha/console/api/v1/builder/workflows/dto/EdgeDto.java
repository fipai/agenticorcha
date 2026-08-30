package com.nxin.agenticorcha.console.api.v1.builder.workflows.dto;

/**
 * An edge in a workflow — see PHASE4-PLAN §3.5.
 */
public record EdgeDto(
        String from,
        String to,
        String condition
) {
}