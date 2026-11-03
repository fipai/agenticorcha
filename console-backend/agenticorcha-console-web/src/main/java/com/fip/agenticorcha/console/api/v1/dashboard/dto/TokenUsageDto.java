package com.fip.agenticorcha.console.api.v1.dashboard.dto;

import com.fip.agenticorcha.console.common.datasource.DataSource;

import java.util.List;
import java.util.Map;

/**
 * {@code GET /api/v1/dashboard/token} 的响应。
 *
 * <p>数据源是 unified gateway 的 {@code /api/v1/dashboard/token}（对
 * {@code token_usage} 表的真实聚合）。
 *
 * <p>上游不可用时三个总量字段为 null、{@code dataSource=UNAVAILABLE}；
 * 上游可用但库里没有记录时是真实的 0，{@code dataSource=REAL}。
 */
public record TokenUsageDto(
        Long totalTokens,
        Long promptTokens,
        Long completionTokens,
        Map<String, Long> byAgent,
        Map<String, Long> byVendor,
        List<TimeBucket> timeseries,
        DataSource dataSource
) {
}
