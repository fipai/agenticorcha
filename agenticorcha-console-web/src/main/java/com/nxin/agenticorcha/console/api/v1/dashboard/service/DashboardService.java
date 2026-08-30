package com.nxin.agenticorcha.console.api.v1.dashboard.service;

import com.nxin.agenticorcha.console.api.v1.builder.agents.dto.AgentDto;
import com.nxin.agenticorcha.console.api.v1.builder.agents.service.AgentService;
import com.nxin.agenticorcha.console.api.v1.dashboard.dto.DashboardOverviewDto;
import com.nxin.agenticorcha.console.api.v1.dashboard.dto.DashboardOverviewDto.DailyUsage;
import com.nxin.agenticorcha.console.common.page.PageRequest;
import com.nxin.agenticorcha.console.common.page.PageResponse;
import com.nxin.agenticorcha.console.common.principal.UserPrincipal;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Aggregates the {@code /api/v1/dashboard/overview} payload.
 *
 * <p>Phase 2 stubs:
 * <ul>
 *   <li>{@code todayInvocations} — derived from {@code recentAgents.size() * 10} as a
 *       placeholder until the fip metrics endpoint is wired in Phase 3.</li>
 *   <li>{@code tokenUsage7d} — 7 zero entries covering today and the prior 6 days.</li>
 *   <li>{@code errorCount24h} — 0 (no error-counter endpoint in fip yet).</li>
 * </ul>
 *
 * <p>{@code agentTotal} and {@code recentAgents} are sourced from
 * {@link AgentService}, which already handles fip failures gracefully.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class DashboardService {

    private static final int RECENT_AGENTS_PAGE_SIZE = 5;
    private static final int TOKEN_USAGE_WINDOW_DAYS = 7;

    private final AgentService agentService;

    public DashboardOverviewDto overview(UserPrincipal principal) {
        log.debug("dashboard overview tenant={}",
                principal != null ? principal.tenantId() : null);

        PageResponse<AgentDto> page = agentService.listAgents(
                principal, new PageRequest(1, RECENT_AGENTS_PAGE_SIZE));
        List<AgentDto> recent = page.items() != null ? page.items() : Collections.emptyList();
        long agentTotal = page.total();

        long todayInvocations = recent.size() * 10L;
        long errorCount24h = 0L;

        List<DailyUsage> tokenUsage7d = buildTokenUsage7d();

        return new DashboardOverviewDto(
                agentTotal,
                todayInvocations,
                tokenUsage7d,
                errorCount24h,
                recent
        );
    }

    private static List<DailyUsage> buildTokenUsage7d() {
        LocalDate today = LocalDate.now();
        List<DailyUsage> out = new ArrayList<>(TOKEN_USAGE_WINDOW_DAYS);
        for (int i = TOKEN_USAGE_WINDOW_DAYS - 1; i >= 0; i--) {
            out.add(new DailyUsage(today.minusDays(i), 0L));
        }
        return out;
    }
}