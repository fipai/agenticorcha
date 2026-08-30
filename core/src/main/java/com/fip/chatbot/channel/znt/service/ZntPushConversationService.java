package com.nxin.chatbot.channel.znt.service;

import com.nxin.chatbot.digital.domain.DigitalHuman;

/**
 * OpenClaw 主动推送：每人一条爱思 claw 推送会话（conversation_type=3）。
 */
public interface ZntPushConversationService {

    String AISICLAW_PUSH_SESSION_TITLE = "爱思claw信息推送";

    /**
     * 获取或创建推送会话 ID（replyId / conversationId）。
     */
    String resolveOrCreatePushConversationId(Long userId, DigitalHuman human);

    /**
     * 推送成功后更新会话统计（未读、更新时间等）。
     * @deprecated 使用 {@link #recordPushInSession}
     */
    @Deprecated
    void markPushDelivered(String conversationId);

    /**
     * 将推送 Markdown 正文写入会话历史，并更新会话未读/统计。
     */
    void recordPushInSession(String conversationId, Long userId, DigitalHuman human, String markdownText);
}
