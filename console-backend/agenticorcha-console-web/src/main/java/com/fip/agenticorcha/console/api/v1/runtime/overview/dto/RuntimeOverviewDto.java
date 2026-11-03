package com.fip.agenticorcha.console.api.v1.runtime.overview.dto;

import java.util.List;

/**
 * {@code GET /api/v1/runtime/overview} 的响应。
 *
 * <p>执行相关字段（{@code running} / {@code queued} / {@code completedToday} /
 * {@code successRate} / {@code requestCount24h} / {@code errorRate}）来自
 * Console 自己的 {@code task_runs} 表，是真实的执行事实。
 *
 * <p>基础设施字段（{@code instanceTotal} / {@code instanceOnline} / {@code qps} /
 * {@code p95LatencyMs} / {@code p99LatencyMs}）目前恒为 null —— 平台没有
 * 实例注册表，也没有网关侧的延迟采样点。null 表示「未接入」，
 * 前端渲染成「—」，不写 0 冒充。
 */
public record RuntimeOverviewDto(
        Integer instanceTotal,
        Integer instanceOnline,
        Double qps,
        Double errorRate,
        Long p95LatencyMs,
        Long p99LatencyMs,
        Long requestCount24h,
        List<HealthCheckDto> checks,
        Integer running,
        Integer queued,
        Integer completedToday,
        Double successRate
) {
}
