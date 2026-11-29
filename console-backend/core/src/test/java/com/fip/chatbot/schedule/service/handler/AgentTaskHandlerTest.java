package com.fip.chatbot.schedule.service.handler;

import com.fip.chatbot.bot.domain.BotChannel;
import com.fip.chatbot.conversation.service.ChatMessageService;
import com.fip.chatbot.digital.domain.DigitalHuman;
import com.fip.chatbot.digital.domain.function.FunctionDetail;
import com.fip.chatbot.digital.service.function.FunctionDetailService;
import com.fip.chatbot.llm.LLMChannelAndData;
import com.fip.chatbot.llm.LLMChannelFactory;
import com.fip.chatbot.llm.service.LLMChannel;
import com.fip.chatbot.llm.support.ReplyTimingIngressSupport;
import com.fip.chatbot.schedule.config.ScheduleProperties;
import com.fip.chatbot.schedule.domain.ScheduleTaskDef;
import com.fip.chatbot.schedule.domain.ScheduleTaskInstance;
import com.fip.chatbot.schedule.domain.TaskExecutionResult;
import com.fip.chatbot.schedule.service.ScheduleDatasetTokenService;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AgentTaskHandlerTest {

    @Mock
    private LLMChannelFactory llmChannelFactory;
    @Mock
    private FunctionDetailService functionDetailService;
    @Mock
    private ChatMessageService chatMessageService;
    @Mock
    private ScheduleProperties scheduleProperties;
    @Mock
    private ScheduleDatasetTokenService scheduleDatasetTokenService;
    @Mock
    private LLMChannel llmChannel;
    @Mock
    private ReplyTimingIngressSupport replyTimingIngressSupport;

    @InjectMocks
    private AgentTaskHandler handler;

    @org.junit.jupiter.api.BeforeEach
    void stubReplyTiming() {
        org.mockito.Mockito.lenient().doNothing().when(replyTimingIngressSupport).markRequestIngress(any());
        org.mockito.Mockito.lenient().doNothing().when(replyTimingIngressSupport).markChannelStart(any(), any(), any());
        org.mockito.Mockito.lenient().doNothing().when(replyTimingIngressSupport).recordAbort(any(), any());
    }

    @Test
    void execute_shouldSaveConversationAndQuestionBeforeTrigger() {
        ScheduleTaskInstance inst = new ScheduleTaskInstance();
        inst.setId(1L);
        inst.setExecutorUserId(10001L);
        inst.setDigitalHumanCode("dh001");
        inst.setTraceId("trace-1");
        inst.setResultConversationId("conv-1");
        inst.setPayloadJson("{\"msgInput\":{\"query\":\"hello\"}}");

        ScheduleTaskDef def = new ScheduleTaskDef();
        def.setTaskName("任务A");

        DigitalHuman dh = new DigitalHuman();
        dh.setCode("dh001");
        dh.setRoleType((byte) 1);
        LLMChannelAndData data = new LLMChannelAndData();
        data.setChannel(llmChannel);
        data.setDigitalHuman(dh);
        data.setBotChannel(new BotChannel());
        when(llmChannelFactory.createLLMChannel(any())).thenReturn(data);
        when(scheduleDatasetTokenService.resolveForInstance(inst)).thenReturn(null);
        when(chatMessageService.getConversationQuestionCount("conv-1")).thenReturn(1);
        doNothing().when(llmChannel).webhookChatChannel(any(), any(), any());

        TaskExecutionResult result = handler.execute(inst, def);

        Assertions.assertTrue(result.isSuccess());
        Assertions.assertEquals("conv-1", result.getResultConversationId());
        verify(chatMessageService).saveConversation(argThat(con -> con.getConversationType() != null && con.getConversationType() == 2));
        verify(chatMessageService).saveChatMessageHistory(argThat(q -> Boolean.TRUE.equals(q.getStatus())));
        verify(llmChannel).webhookChatChannel(any(), any(), any());
    }

    @Test
    void execute_skillLegacy_shouldInjectFunctionCode() {
        ScheduleTaskInstance inst = skillInstance("legacy_code");
        ScheduleTaskDef def = new ScheduleTaskDef();
        def.setTaskName("任务B");

        FunctionDetail detail = new FunctionDetail();
        detail.setId(99L);
        detail.setCode("legacy_code");
        detail.setVersionType(1);
        when(functionDetailService.selectByCode("legacy_code")).thenReturn(detail);
        // 技能模式要求 dataset token 已注入（没有就返回 TOKEN_FAIL，见
        // injectDatasetToken）。这条用例要验的是「技能注入 functionCode」，
        // 所以必须给一个 token 让流程走到注入那一步。
        when(scheduleDatasetTokenService.resolveForInstance(inst)).thenReturn("dataset-token");
        stubChannelFactory();

        handler.execute(inst, def);

        verify(llmChannel).webhookChatChannel(argThat(vo ->
                vo.getMsgInput() != null && vo.getMsgInput().contains("\"functionCode\":\"legacy_code\"")), any(), any());
    }

    @Test
    void execute_skillStandard_shouldInjectAtSkillId() {
        ScheduleTaskInstance inst = skillInstance("std_code");
        ScheduleTaskDef def = new ScheduleTaskDef();
        def.setTaskName("任务C");

        FunctionDetail detail = new FunctionDetail();
        detail.setId(115L);
        detail.setCode("std_code");
        detail.setVersionType(2);
        when(functionDetailService.selectByCode("std_code")).thenReturn(detail);
        // 同上：给 token 让流程走到技能注入，否则停在 TOKEN_FAIL。
        when(scheduleDatasetTokenService.resolveForInstance(inst)).thenReturn("dataset-token");
        stubChannelFactory();

        handler.execute(inst, def);

        verify(llmChannel).webhookChatChannel(argThat(vo ->
                vo.getMsgInput() != null
                        && vo.getMsgInput().contains("\"atSkillId\":\"115\"")
                        && vo.getMsgInput().contains("\"sourceKey\":\"ai_brain\"")), any(), any());
    }

    @Test
    void execute_skillWithoutDatasetToken_shouldFail() {
        ScheduleTaskInstance inst = skillInstance("std_code");
        ScheduleTaskDef def = new ScheduleTaskDef();
        def.setTaskName("任务D");
        when(scheduleDatasetTokenService.resolveForInstance(inst)).thenReturn(null);

        TaskExecutionResult result = handler.execute(inst, def);

        Assertions.assertFalse(result.isSuccess());
        Assertions.assertEquals("TOKEN_FAIL", result.getResultCode());
        verify(replyTimingIngressSupport).recordAbort(any(), org.mockito.ArgumentMatchers.eq("dataset-token-fail"));
    }

    private ScheduleTaskInstance skillInstance(String skillCode) {
        ScheduleTaskInstance inst = new ScheduleTaskInstance();
        inst.setId(2L);
        inst.setExecutorUserId(10001L);
        inst.setDigitalHumanCode("dh001");
        inst.setSkillId(skillCode);
        inst.setTraceId("trace-2");
        inst.setResultConversationId("conv-2");
        inst.setPayloadJson("{\"msgInput\":{\"query\":\"hello\",\"deepThinking\":0}}");
        return inst;
    }

    private void stubChannelFactory() {
        DigitalHuman dh = new DigitalHuman();
        dh.setCode("dh001");
        dh.setRoleType((byte) 1);
        LLMChannelAndData data = new LLMChannelAndData();
        data.setChannel(llmChannel);
        data.setDigitalHuman(dh);
        data.setBotChannel(new BotChannel());
        when(llmChannelFactory.createLLMChannel(any())).thenReturn(data);
        when(chatMessageService.getConversationQuestionCount("conv-2")).thenReturn(0);
        doNothing().when(llmChannel).webhookChatChannel(any(), any(), any());
    }
}

