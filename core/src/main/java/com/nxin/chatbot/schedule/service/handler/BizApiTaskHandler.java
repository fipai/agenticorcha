package com.nxin.chatbot.schedule.service.handler;

import com.nxin.chatbot.schedule.domain.ScheduleTaskDef;
import com.nxin.chatbot.schedule.domain.ScheduleTaskInstance;
import com.nxin.chatbot.schedule.domain.TaskExecutionResult;
import org.springframework.stereotype.Component;

/**
 * BIZ_API 预留，不进入主链路
 */
@Component
public class BizApiTaskHandler {

    public TaskExecutionResult execute(ScheduleTaskInstance instance, ScheduleTaskDef def) {
        return TaskExecutionResult.builder()
                .success(false)
                .resultCode("BIZ_NOT_SUPPORTED")
                .resultMessage("BIZ_API 未实现")
                .build();
    }
}
