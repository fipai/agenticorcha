package com.nxin.chatbot.schedule.domain;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class TaskExecutionResult {
    private boolean success;
    private String resultCode;
    private String resultMessage;
    private String resultConversationId;
}
