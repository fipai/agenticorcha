package com.fip.agenticorcha.console.api.v1.builder.scheduler.dto;

/**
 * Wire contract for {@code /api/v1/scheduler/tasks*}。
 *
 * <p>字段直接对应 gateway {@code tasks} 表的列，没有的列就是 null ——
 * 不填默认值等于编造。{@code dataSource} 区分真实资产与演示数据。
 */
public record SchedulerTaskDto(
        String id,
        String type,
        String name,
        String description,
        String schedule,
        String status,
        String dataSource
) {
}
