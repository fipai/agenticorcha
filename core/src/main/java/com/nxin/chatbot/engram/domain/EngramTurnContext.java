package com.nxin.chatbot.engram.domain;

import lombok.Data;

/**
 * 单轮 Engram 写侧上下文，Redis TTL 30 分钟（仅 AI 大脑路径写入）。
 */
@Data
public class EngramTurnContext {

    private String feedbackId;

    private String boId;

    private String conversationId;

    private String userMsg;

    private String datasetToken;

    /** AI Brain 本地会话 ID（recall/commit 返回，可选） */
    private String brainConversationId;

    private boolean aiBrainPath;
}
