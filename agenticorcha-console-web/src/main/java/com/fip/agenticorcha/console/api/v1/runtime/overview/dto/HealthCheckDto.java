package com.nxin.agenticorcha.console.api.v1.runtime.overview.dto;

/**
 * Single health probe entry returned in
 * {@code RuntimeOverviewDto.checks()}.
 *
 * <p>{@code name} — service name (e.g. {@code "postgres"}, {@code "redis"},
 * {@code "fip"}). {@code status} — {@code "UP"} / {@code "DOWN"} /
 * {@code "DEGRADED"}. {@code detail} — optional human-readable detail.
 */
public record HealthCheckDto(
        String name,
        String status,
        String detail
) {
}