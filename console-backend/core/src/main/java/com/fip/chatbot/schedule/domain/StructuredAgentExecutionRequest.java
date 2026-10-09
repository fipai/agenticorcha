package com.fip.chatbot.schedule.domain;

import lombok.Builder;
import lombok.Value;

/** 新任务中心调用旧 Agent 链路时使用的稳定、结构化入口参数。 */
@Value
@Builder
public class StructuredAgentExecutionRequest {
    String taskRunId;
    String tenantId;
    String taskName;
    String goal;
    String agentCode;
    String skillId;
    String inputJson;
    Long executorUserId;
}
