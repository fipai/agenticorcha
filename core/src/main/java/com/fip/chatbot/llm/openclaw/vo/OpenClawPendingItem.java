package com.nxin.chatbot.llm.openclaw.vo;

import lombok.Data;

@Data
public class OpenClawPendingItem {
    private String questionId;
    private String conversationId;
    private String gatewayUserId;
    private String payload;
    private Long enqueueTime;
    private String webhookVo;
    private String botChannel;
    private String digitalHuman;
    private String sseEmitterId;
}

