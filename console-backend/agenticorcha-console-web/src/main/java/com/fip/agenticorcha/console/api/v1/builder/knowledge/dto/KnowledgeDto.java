package com.fip.agenticorcha.console.api.v1.builder.knowledge.dto;

import java.time.Instant;
import java.util.List;

/**
 * Wire contract for {@code /api/v1/knowledge*} — see PHASE4-PLAN §3.2.
 *
 * <p>{@code indexConfig} / {@code retrieval} / {@code updatedAt} 可空:gateway 的
 * resources 表里没有这些事实来源,填默认值等于编造。null 表示「没配过 / 没有」。
 */
public record KnowledgeDto(
        String id,
        String name,
        String description,
        List<String> datasetIds,
        IndexConfigDto indexConfig,
        RetrievalConfigDto retrieval,
        Instant createdAt,
        Instant updatedAt,
        String dataSource
) {
}
