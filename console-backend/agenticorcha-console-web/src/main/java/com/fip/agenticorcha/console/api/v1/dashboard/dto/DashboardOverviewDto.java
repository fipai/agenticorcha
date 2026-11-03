package com.fip.agenticorcha.console.api.v1.dashboard.dto;

import com.fip.agenticorcha.console.api.v1.builder.agents.dto.AgentDto;
import com.fip.agenticorcha.console.common.datasource.DataSource;

import java.time.LocalDate;
import java.util.List;

/**
 * {@code GET /api/v1/dashboard/overview} 的响应。
 *
 * <p>两个数据源：
 * <ul>
 *   <li>{@code todayInvocations} / {@code errorCount24h} —— Console 自己的
 *       {@code task_runs} 表（租户内的任务执行记录），是真实的执行事实。</li>
 *   <li>{@code tokenUsage7d} —— unified gateway 的 token 聚合。</li>
 * </ul>
 *
 * <p>字段为 null 表示未接入；{@code dataSource=UNAVAILABLE} 表示本响应里有
 * 上游没取到。
 */
public record DashboardOverviewDto(
        Long agentTotal,
        Long todayInvocations,
        List<DailyUsage> tokenUsage7d,
        Long errorCount24h,
        List<AgentDto> recentAgents,
        DataSource dataSource
) {

    /**
     * 每日 token 用量。{@code tokens} 为 null 表示该日没有数据（而非 0）。
     */
    public record DailyUsage(
            LocalDate date,
            Long tokens
    ) {
    }
}
