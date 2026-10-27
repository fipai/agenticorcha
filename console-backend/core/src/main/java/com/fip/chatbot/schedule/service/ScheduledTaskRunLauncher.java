package com.fip.chatbot.schedule.service;

import com.fip.chatbot.schedule.domain.ScheduleTaskDef;
import com.fip.chatbot.schedule.domain.ScheduleTaskInstance;
import com.fip.chatbot.schedule.domain.StructuredAgentExecutionRequest;

/** 将旧调度实例转换为任务中心运行上下文的可选桥接。 */
public interface ScheduledTaskRunLauncher {
    StructuredAgentExecutionRequest launch(String taskDefinitionId, String triggerSource,
                                           ScheduleTaskInstance instance, ScheduleTaskDef definition);
}
