package com.fip.chatbot.schedule.service;

import com.fip.chatbot.schedule.domain.StructuredAgentExecutionRequest;
import com.fip.chatbot.schedule.domain.StructuredAgentExecutionResult;

/** 调度执行层对新任务中心暴露的稳定入口。 */
public interface StructuredTaskExecutionService {
    StructuredAgentExecutionResult execute(StructuredAgentExecutionRequest request);
}
