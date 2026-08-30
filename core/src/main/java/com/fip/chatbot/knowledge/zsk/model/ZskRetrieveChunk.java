package com.nxin.chatbot.knowledge.zsk.model;

import lombok.Builder;
import lombok.Value;

/**
 * ZSK 开放召回单条分片。
 */
@Value
@Builder
public class ZskRetrieveChunk {

    String knowledgeBaseId;
    String knowledgeId;
    String content;
    Double score;
    String matchType;

    public static ZskRetrieveChunk of(String knowledgeBaseId, String knowledgeId, String content, Double score, String matchType) {
        return ZskRetrieveChunk.builder()
                .knowledgeBaseId(knowledgeBaseId)
                .knowledgeId(knowledgeId)
                .content(content)
                .score(score)
                .matchType(matchType)
                .build();
    }
}
