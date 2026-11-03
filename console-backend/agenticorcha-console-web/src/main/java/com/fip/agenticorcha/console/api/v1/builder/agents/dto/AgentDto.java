package com.fip.agenticorcha.console.api.v1.builder.agents.dto;

import com.fip.agenticorcha.console.common.datasource.DataSource;

import java.time.Instant;

/**
 * Normalized Agent record returned to the AgenticOrchaConsole frontend.
 *
 * <p>Field names are stable wire contracts — do not rename without updating
 * the frontend {@code api/types/index.ts} and the OpenAPI snapshot.
 *
 * <p>{@code dataSource} 区分这条记录是平台内置的演示数据（{@code DEMO}）
 * 还是用户真实创建的资产（{@code REAL}）。前端据此打「演示数据」标记 ——
 * 演示智能体不是用户的战绩。
 */
public record AgentDto(
        String id,
        String name,
        String description,
        OwnerType ownerType,
        String ownerId,
        Integer versionType,
        String identity,
        AgentStatus status,
        Instant updatedAt,
        DataSource dataSource
) {
}
