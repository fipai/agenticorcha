package com.nxin.agenticorcha.console.api.v1.dashboard.dto;

import com.nxin.agenticorcha.console.api.v1.builder.agents.dto.AgentDto;

import java.time.LocalDate;
import java.util.List;

/**
 * Aggregated dashboard snapshot returned by {@code GET /api/v1/dashboard/overview}.
 *
 * <p>Tokens and invocation counts are stub values in Phase 2 — Phase 3+ will
 * pull real metrics from fip {@code /api/v1/tasks} and the metrics endpoint.
 */
public record DashboardOverviewDto(
        long agentTotal,
        long todayInvocations,
        List<DailyUsage> tokenUsage7d,
        long errorCount24h,
        List<AgentDto> recentAgents
) {

    public record DailyUsage(
            LocalDate date,
            long tokens
    ) {
    }
}