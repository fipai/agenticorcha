package com.nxin.chatbot.schedule.dto;

import lombok.Data;

@Data
public class ScheduleTaskOperateRequest {
    private Long taskDefId;
    private Long taskInstanceId;
    private Long operatorUserId;
    private String traceId;
    private String resultConversationId;
}
