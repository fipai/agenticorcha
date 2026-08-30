package com.nxin.chatbot.conversation.dto;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 单次问答 token 消耗明细（仅 request 层）。
 */
@Data
public class TokenUsageDetail implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private String modelName;
    private String threadId;
    private String channelSource;
    private Long inputTokens;
    private Long outputTokens;
    private Long totalTokens;
    private Long cacheHitTokens;
    private Long cacheMissTokens;
    private Long cacheWriteTokens;
}
