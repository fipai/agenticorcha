package com.fip.chatbot.schedule;

import com.fip.chatbot.schedule.domain.*;
import com.fip.chatbot.schedule.enums.ExecuteModeEnum;
import com.fip.chatbot.schedule.enums.ExecutionChannelEnum;
import com.fip.chatbot.schedule.enums.TaskSourceEnum;
import com.fip.chatbot.schedule.service.impl.ExecutionChannelServiceImpl;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class ExecutionChannelServiceTest {

    @Test
    void resolveSkill() {
        ExecutionChannelServiceImpl svc = new ExecutionChannelServiceImpl();
        ScheduleTaskInstance i = new ScheduleTaskInstance();
        i.setExecuteMode(ExecuteModeEnum.AGENT);
        i.setSkillId("S1");
        Assertions.assertEquals(ExecutionChannelEnum.AGENT_CHANNEL, svc.resolveChannel(i));
    }

    @Test
    void resolveDigitalHuman() {
        ExecutionChannelServiceImpl svc = new ExecutionChannelServiceImpl();
        ScheduleTaskInstance i = new ScheduleTaskInstance();
        i.setExecuteMode(ExecuteModeEnum.AGENT);
        i.setTaskSource(TaskSourceEnum.AGENT_CREATED);
        Assertions.assertEquals(ExecutionChannelEnum.AGENT_CHANNEL, svc.resolveChannel(i));
    }

    @Test
    void resolveBizApi() {
        ExecutionChannelServiceImpl svc = new ExecutionChannelServiceImpl();
        ScheduleTaskInstance i = new ScheduleTaskInstance();
        i.setExecuteMode(ExecuteModeEnum.BIZ_API);
        Assertions.assertEquals(ExecutionChannelEnum.BIZ_API_CHANNEL, svc.resolveChannel(i));
    }
}
