package com.nxin.agenticorcha.console.api.v1.builder.agents.dto;

/**
 * Owner classification for an Agent. Maps to fip {@code owner_type} integer:
 * <ul>
 *   <li>{@code 1} → {@link #PERSONAL}</li>
 *   <li>{@code 2} → {@link #PLATFORM}</li>
 * </ul>
 */
public enum OwnerType {
    PERSONAL,
    PLATFORM
}