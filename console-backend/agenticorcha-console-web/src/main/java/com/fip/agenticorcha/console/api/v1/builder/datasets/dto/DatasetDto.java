package com.fip.agenticorcha.console.api.v1.builder.datasets.dto;

import java.time.Instant;

/**
 * Wire contract for {@code /api/v1/datasets*} — see PHASE4-PLAN §3.1.
 *
 * <p>{@code format} / {@code version} / {@code sizeBytes} / {@code status} /
 * {@code updatedAt} 都是可空:gateway 的 resources 表里没有对应的事实来源,
 * 填默认值等于编造。null 表示「没有这个数据」。
 */
public record DatasetDto(
        String id,
        String name,
        String format,
        String version,
        Long sizeBytes,
        String status,
        Instant createdAt,
        Instant updatedAt,
        String dataSource
) {
}
