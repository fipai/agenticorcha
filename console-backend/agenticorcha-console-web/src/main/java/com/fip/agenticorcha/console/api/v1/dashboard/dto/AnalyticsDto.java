package com.fip.agenticorcha.console.api.v1.dashboard.dto;

import com.fip.agenticorcha.console.common.datasource.DataSource;

import java.util.List;

/**
 * {@code GET /api/v1/dashboard/analytics} 的响应。
 *
 * <p>字段为 {@code null} 一律表示「未接入」—— 平台当前没有这个指标的数据源。
 * 绝不用 0 或写死常量冒充：0 是一个业务结论（确实没发生），null 是「不知道」。
 *
 * <p>{@code retentionRate7d} 与 {@code conversionRate} 目前恒为 null：
 * 留存需要「同一用户跨期回访」的归因，转化需要漏斗埋点，两者都没有数据源。
 */
public record AnalyticsDto(
        Long dau,
        Double retentionRate7d,
        Double conversionRate,
        Long totalInvocations,
        List<DailyCount> timeseries,
        DataSource dataSource
) {
}
