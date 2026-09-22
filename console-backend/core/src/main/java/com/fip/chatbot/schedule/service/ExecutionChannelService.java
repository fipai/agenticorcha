package com.fip.chatbot.schedule.service;

import com.fip.chatbot.schedule.enums.ExecutionChannelEnum;
import com.fip.chatbot.schedule.domain.ScheduleTaskDef;
import com.fip.chatbot.schedule.domain.ScheduleTaskInstance;
import com.fip.chatbot.schedule.domain.TaskExecutionResult;

public interface ExecutionChannelService {

    ExecutionChannelEnum resolveChannel(ScheduleTaskInstance instance);

    TaskExecutionResult execute(ScheduleTaskInstance instance, ScheduleTaskDef def);
}
