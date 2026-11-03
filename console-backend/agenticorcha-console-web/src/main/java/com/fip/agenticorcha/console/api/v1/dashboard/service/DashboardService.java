package com.fip.agenticorcha.console.api.v1.dashboard.service;

import com.fip.agenticorcha.console.api.v1.builder.agents.dto.AgentDto;
import com.fip.agenticorcha.console.api.v1.builder.agents.service.AgentService;
import com.fip.agenticorcha.console.api.v1.dashboard.dto.DashboardOverviewDto;
import com.fip.agenticorcha.console.api.v1.dashboard.dto.DashboardOverviewDto.DailyUsage;
import com.fip.agenticorcha.console.api.v1.tasks.repo.TaskRunRepository;
import com.fip.agenticorcha.console.common.datasource.DataSource;
import com.fip.agenticorcha.console.common.error.BizException;
import com.fip.agenticorcha.console.common.error.ErrorCode;
import com.fip.agenticorcha.console.common.page.PageRequest;
import com.fip.agenticorcha.console.common.page.PageResponse;
import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import com.fip.agenticorcha.console.integration.fip.FipDashboardClient;
import com.fip.agenticorcha.console.integration.fip.FipPayload;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * {@code GET /api/v1/dashboard/overview} 的服务层。
 *
 * <p>两个数据源，语义各自明确：
 * <ul>
 *   <li>{@code agentTotal} / {@code recentAgents} —— unified gateway 的智能体列表。</li>
 *   <li>{@code todayInvocations} / {@code errorCount24h} —— Console 自己的
 *       {@code task_runs} 表（租户内的任务执行记录），是真实的执行事实。</li>
 *   <li>{@code tokenUsage7d} —— unified gateway 的 token 聚合。</li>
 * </ul>
 *
 * <p>gateway 不可用时 token 段降级为空 + {@code dataSource=UNAVAILABLE}，
 * 不抛 502 —— 指标页缺一块不该让整页报错。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class DashboardService {

    private static final int RECENT_AGENTS_PAGE_SIZE = 5;
    private static final int TOKEN_USAGE_WINDOW_DAYS = 7;

    private final AgentService agentService;
    private final TaskRunRepository taskRunRepository;
    private final FipDashboardClient dashboardClient;

    public DashboardOverviewDto overview(UserPrincipal principal) {
        log.debug("dashboard overview tenant={}",
                principal != null ? principal.tenantId() : null);

        PageResponse<AgentDto> page = agentService.listAgents(
                principal, new PageRequest(1, RECENT_AGENTS_PAGE_SIZE));
        List<AgentDto> recent = page.items() != null ? page.items() : Collections.emptyList();
        Long agentTotal = page.total();

        String tenantId = tenant(principal);
        Instant now = Instant.now();
        Instant todayStart = LocalDate.now(ZoneOffset.UTC).atStartOfDay(ZoneOffset.UTC).toInstant();
        Long todayInvocations = taskRunRepository.countByTenantIdAndCreatedAtGreaterThanEqual(
                tenantId, todayStart);
        Long errorCount24h = taskRunRepository.countFailuresSince(
                tenantId, now.minus(24, ChronoUnit.HOURS));

        Optional<Map<String, Object>> token = dashboardClient.token(TOKEN_USAGE_WINDOW_DAYS, 1);
        List<DailyUsage> tokenUsage7d = token
                .map(DashboardService::toDailyUsage)
                .orElseGet(List::of);

        return new DashboardOverviewDto(
                agentTotal,
                todayInvocations,
                tokenUsage7d,
                errorCount24h,
                recent,
                token.isEmpty() ? DataSource.UNAVAILABLE : DataSource.REAL
        );
    }

    /**
     * gateway 返回的是按时间戳切好的桶，这里按 UTC 自然日重新归并，
     * 保证页面上是「近 7 天，每天一个数」。
     */
    private static List<DailyUsage> toDailyUsage(Map<String, Object> raw) {
        Map<LocalDate, Long> byDate = new LinkedHashMap<>();
        for (Map<String, Object> item : FipPayload.asMapList(raw.get("timeseries"))) {
            Instant ts = FipPayload.asInstant(item.get("timestamp"));
            Long tokens = FipPayload.asLong(item.get("tokens"));
            if (ts == null || tokens == null) {
                continue;
            }
            LocalDate date = ts.atZone(ZoneOffset.UTC).toLocalDate();
            byDate.merge(date, tokens, Long::sum);
        }

        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        List<DailyUsage> out = new ArrayList<>(TOKEN_USAGE_WINDOW_DAYS);
        for (int i = TOKEN_USAGE_WINDOW_DAYS - 1; i >= 0; i--) {
            LocalDate date = today.minusDays(i);
            out.add(new DailyUsage(date, byDate.get(date)));
        }
        return out;
    }

    private static String tenant(UserPrincipal principal) {
        if (principal == null || principal.tenantId() == null || principal.tenantId().isBlank()) {
            throw new BizException(ErrorCode.AUTH_FORBIDDEN, "tenant missing");
        }
        return principal.tenantId();
    }
}
