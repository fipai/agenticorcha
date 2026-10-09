package com.fip.chatbot.schedule.domain;

import lombok.Builder;
import lombok.Value;

@Value
@Builder
public class StructuredAgentExecutionResult {
    boolean accepted;
    String taskRunId;
    String conversationId;
    String questionId;
    String errorCode;
    String errorMessage;
}
