package com.fip.chatbot.schedule.service;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.stereotype.Component;

/** 非任务中心场景的空实现，保持旧调度链行为不变。 */
@Component
@ConditionalOnMissingBean(ScheduledTaskRunLauncher.class)
public class DefaultScheduledTaskRunLauncher implements ScheduledTaskRunLauncher {
    @Override
    public com.fip.chatbot.schedule.domain.StructuredAgentExecutionRequest launch(
            String taskDefinitionId, String triggerSource,
            com.fip.chatbot.schedule.domain.ScheduleTaskInstance instance,
            com.fip.chatbot.schedule.domain.ScheduleTaskDef definition) {
        return null;
    }
}
