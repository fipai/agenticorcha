package com.nxin.chatbot.knowledge.zsk.model;

import lombok.Builder;
import lombok.Value;

import java.util.Collections;
import java.util.List;

/**
 * ZSK 开放召回结果（含去重前的原始分片与去重后分片）。
 */
@Value
@Builder
public class ZskRetrieveResult {

    boolean success;
    String errorMessage;
    @Builder.Default
    List<ZskRetrieveChunk> rawChunks = Collections.emptyList();
    @Builder.Default
    List<ZskRetrieveChunk> deduplicatedChunks = Collections.emptyList();
    long latencyMs;

    public static ZskRetrieveResult skipped() {
        return ZskRetrieveResult.builder().success(true).latencyMs(0).build();
    }

    public static ZskRetrieveResult failure(String message, long latencyMs) {
        return ZskRetrieveResult.builder()
                .success(false)
                .errorMessage(message)
                .latencyMs(latencyMs)
                .build();
    }

    public boolean hasChunks() {
        return deduplicatedChunks != null && !deduplicatedChunks.isEmpty();
    }
}
