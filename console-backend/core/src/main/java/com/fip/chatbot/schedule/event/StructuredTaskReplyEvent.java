package com.fip.chatbot.schedule.event;

import lombok.Value;

/** 旧会话链路完成一条回复后向任务中心暴露的跨模块事件。 */
@Value
public class StructuredTaskReplyEvent {
    String taskRunId;
    String tenantId;
    String conversationId;
    String questionId;
    String reply;
    String contentType;
    String historyContent;
    Object extraParams;
}
