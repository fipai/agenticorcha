package com.fip.agenticorcha.console.api.v1.dashboard.analytics.service;

import com.fip.agenticorcha.console.api.v1.dashboard.dto.DailyCount;
import com.fip.agenticorcha.console.common.datasource.DataSource;
import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import com.fip.agenticorcha.console.integration.fip.FipDashboardClient;
import com.fip.agenticorcha.console.integration.fip.FipPayload;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 活跃度指标的数据源 —— unified gateway 的
 * {@code /api/v1/dashboard/activity}。
 *
 * <p>gateway 侧只统计 {@code data_source='REAL'} 的会话，平台内置的演示会话
 * 不计入任何数字。
 *
 * <p>留存率与转化率返回 null：平台既没有「同一用户跨期回访」的归因数据，
 * 也没有漏斗埋点。这是「未接入」，不是 0。
 *
 * <p>gateway 不可用时整体降级为 {@link DataSource#UNAVAILABLE} + 全 null，
 * 不抛 502 —— 指标页缺一个数字不该让整页报错。
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class GatewayAnalyticsClient implements FipAnalyticsClient {

    private static final int WINDOW_DAYS = 30;

    private final FipDashboardClient dashboardClient;

    @Override
    public AnalyticsSnapshot snapshot(UserPrincipal principal) {
        Optional<Map<String, Object>> body = dashboardClient.activity(WINDOW_DAYS);
        if (body.isEmpty()) {
            return new AnalyticsSnapshot(null, null, null, null, List.of(), DataSource.UNAVAILABLE);
        }
        Map<String, Object> raw = body.get();
        Long dau = FipPayload.asLong(raw.get("dau"));
        Long totalInvocations = FipPayload.asLong(raw.get("totalInvocations"));
        List<DailyCount> timeseries = readDaily(raw.get("daily"));
        log.debug("gateway activity dau={} total={} buckets={}",
                dau, totalInvocations, timeseries.size());
        return new AnalyticsSnapshot(dau, null, null, totalInvocations, timeseries, DataSource.REAL);
    }

    private static List<DailyCount> readDaily(Object raw) {
        List<DailyCount> out = new ArrayList<>();
        for (Map<String, Object> item : FipPayload.asMapList(raw)) {
            LocalDate date = FipPayload.asLocalDate(item.get("date"));
            Long count = FipPayload.asLong(item.get("count"));
            if (date == null || count == null) {
                continue;
            }
            out.add(new DailyCount(date, count));
        }
        return out;
    }
}
