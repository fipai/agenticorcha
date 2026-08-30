package com.nxin.agenticorcha.console.api.v1.runtime.memory.dto;

import java.util.Map;

/**
 * Memory-store statistics returned by
 * {@code GET /api/v1/runtime/memory}.
 *
 * <p>Phase 5 — fip does not yet expose the memory-store analytics endpoint,
 * so {@link #byTenant()}, {@link #byType()} and
 * {@link #ttlDistribution()} are stub maps.
 */
public record MemoryStatsDto(
        long totalEntries,
        Map<String, Long> byTenant,
        Map<String, Long> byType,
        double hitRate,
        Map<String, Long> ttlDistribution
) {
}