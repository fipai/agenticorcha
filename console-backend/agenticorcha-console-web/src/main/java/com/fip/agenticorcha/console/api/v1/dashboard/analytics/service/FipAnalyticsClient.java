package com.fip.agenticorcha.console.api.v1.dashboard.analytics.service;

import com.fip.agenticorcha.console.api.v1.dashboard.dto.DailyCount;
import com.fip.agenticorcha.console.common.datasource.DataSource;
import com.fip.agenticorcha.console.common.principal.UserPrincipal;

import java.util.List;

/**
 * 平台活跃度指标的数据源。
 *
 * <p>实现类 {@code GatewayAnalyticsClient} 走 unified gateway 的
 * {@code /api/v1/dashboard/activity}（对真实会话消息的聚合）。
 */
public interface FipAnalyticsClient {

    /**
     * 活跃度快照。
     *
     * <p>字段为 null 表示「未接入」或「上游不可用」，绝不返回写死常量。
     */
    AnalyticsSnapshot snapshot(UserPrincipal principal);

    /**
     * 快照持有者。用 record 让接口不依赖 DTO —— 由 {@link AnalyticsService}
     * 翻译成 {@link com.fip.agenticorcha.console.api.v1.dashboard.dto.AnalyticsDto}。
     */
    record AnalyticsSnapshot(
            Long dau,
            Double retentionRate7d,
            Double conversionRate,
            Long totalInvocations,
            List<DailyCount> timeseries,
            DataSource dataSource
    ) {
    }
}
