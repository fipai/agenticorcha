package com.fip.chatbot.schedule.service.impl;

import com.fip.chatbot.schedule.domain.StructuredAgentExecutionRequest;
import com.fip.chatbot.schedule.domain.StructuredAgentExecutionResult;
import com.fip.chatbot.schedule.service.StructuredTaskExecutionService;
import com.fip.chatbot.schedule.service.handler.AgentTaskHandler;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;

/** 将新入口路由到既有 Agent 通道处理器，保持旧执行语义不变。 */
@Service
public class StructuredTaskExecutionServiceImpl implements StructuredTaskExecutionService {
    @Resource
    private AgentTaskHandler agentTaskHandler;

    @Override
    public StructuredAgentExecutionResult execute(StructuredAgentExecutionRequest request) {
        return agentTaskHandler.executeStructured(request);
    }
}
