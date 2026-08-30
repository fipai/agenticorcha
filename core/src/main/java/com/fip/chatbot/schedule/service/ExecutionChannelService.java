package com.nxin.chatbot.schedule.service;

import com.nxin.chatbot.schedule.enums.ExecutionChannelEnum;
import com.nxin.chatbot.schedule.domain.ScheduleTaskDef;
import com.nxin.chatbot.schedule.domain.ScheduleTaskInstance;
import com.nxin.chatbot.schedule.domain.TaskExecutionResult;

public interface ExecutionChannelService {

    ExecutionChannelEnum resolveChannel(ScheduleTaskInstance instance);

    TaskExecutionResult execute(ScheduleTaskInstance instance, ScheduleTaskDef def);
}
