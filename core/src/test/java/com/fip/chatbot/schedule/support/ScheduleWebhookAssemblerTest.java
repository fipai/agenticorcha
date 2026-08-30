package com.nxin.chatbot.schedule.support;

import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.chatbot.schedule.domain.ScheduleTaskDef;
import com.nxin.chatbot.schedule.domain.ScheduleTaskInstance;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class ScheduleWebhookAssemblerTest {

    @Test
    void buildForExecution_shouldAddFactoryKeyToMsgInputWhenSystemsAndFactoryIdSet() {
        ScheduleTaskInstance inst = new ScheduleTaskInstance();
        inst.setExecutorUserId(10001L);
        inst.setDigitalHumanCode("dh1");
        inst.setTraceId("trace-case-1");
        inst.setResultConversationId("conv-case-1");
        inst.setPayloadJson("{\"factoryId\":\"2103231752110001077\",\"systems\":1,\"msgInput\":{\"deepThinking\":0,\"searchType\":0,\"query\":\"hi\"}}");

        ScheduleTaskDef def = new ScheduleTaskDef();
        def.setTaskName("t");

        WebhookVo vo = ScheduleWebhookAssembler.buildForExecution(inst, def);

        Assertions.assertEquals("pigFarmId", vo.getFactoryKey());
        Assertions.assertEquals("2103231752110001077", vo.getFactoryId());
        Assertions.assertEquals("trace-case-1", vo.getQuestionId());
        Assertions.assertEquals("conv-case-1", vo.getConversationId());
        Assertions.assertTrue(vo.getMsgInput().contains("pigFarmId"));
        Assertions.assertTrue(vo.getMsgInput().contains("2103231752110001077"));
    }

    @Test
    void buildForExecution_shouldUseInstanceSystemIdFirst() {
        ScheduleTaskInstance inst = new ScheduleTaskInstance();
        inst.setExecutorUserId(10001L);
        inst.setTraceId("trace-case-2");
        inst.setResultConversationId("conv-case-2");
        inst.setSystemId(88);
        inst.setPayloadJson("{\"systemId\":\"66\"}");

        ScheduleTaskDef def = new ScheduleTaskDef();
        def.setSystemId(77);

        WebhookVo vo = ScheduleWebhookAssembler.buildForExecution(inst, def);

        Assertions.assertEquals("88", vo.getSystemId());
    }

    @Test
    void buildForExecution_shouldSetConversationTitleAsTaskNameDashDate() {
        ScheduleTaskInstance inst = new ScheduleTaskInstance();
        inst.setExecutorUserId(10001L);
        inst.setTraceId("trace-case-3");
        inst.setResultConversationId("conv-case-3");
        inst.setPayloadJson("{\"msgInput\":{\"query\":\"x\"}}");

        ScheduleTaskDef def = new ScheduleTaskDef();
        def.setTaskName("测试任务1");

        WebhookVo vo = ScheduleWebhookAssembler.buildForExecution(inst, def);

        Assertions.assertNotNull(vo.getMessages());
        Assertions.assertNotNull(vo.getMessages().getTitle());
        Assertions.assertTrue(vo.getMessages().getTitle().matches("测试任务1-\\d{8}"));
    }

    @Test
    void buildForExecution_shouldFillCreateTimeWhenTraceIdExists() {
        ScheduleTaskInstance inst = new ScheduleTaskInstance();
        inst.setExecutorUserId(10001L);
        inst.setTraceId("trace-case-4");
        inst.setResultConversationId("conv-case-4");
        inst.setPayloadJson("{\"msgInput\":{\"query\":\"x\"}}");

        ScheduleTaskDef def = new ScheduleTaskDef();
        def.setTaskName("测试任务2");

        WebhookVo vo = ScheduleWebhookAssembler.buildForExecution(inst, def);

        Assertions.assertNotNull(vo.getCreateTime());
        Assertions.assertFalse(vo.getCreateTime().isBlank());
    }
}
