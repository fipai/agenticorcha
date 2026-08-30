package com.nxin.agenticorcha.console.api.v1.builder.agents.dto;

/**
 * Lifecycle status of an Agent. Inferred from fip agent payload:
 * if a {@code paused} / {@code disabled} flag is present it is honored;
 * otherwise defaults to {@link #RUNNING}.
 */
public enum AgentStatus {
    RUNNING,
    PAUSED,
    DISABLED
}