package com.nxin.chatbot.llm.service.channel;

import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.service.DigitalHumanService;
import com.nxin.chatbot.llm.enums.CallbackType;
import com.nxin.chatbot.llm.enums.ContentType;
import com.nxin.chatbot.llm.service.AsyncLLMService;
import com.nxin.chatbot.rasa.vo.Messages;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.chatbot.sensitiveWord.service.SensitiveWordService;
import com.nxin.chatbot.sse.entity.Scope;
import com.nxin.chatbot.sse.enums.SSEChannel;
import com.nxin.chatbot.sse.service.SsePushService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AbstractChannelZntBypassTest {

    static class TestChannel extends AbstractChannel {}

    @Mock
    private AsyncLLMService asyncLLMService;
    @Mock
    private SsePushService ssePushService;
    @Mock
    private DigitalHumanService digitalHumanService;
    @Mock
    private SensitiveWordService sensitiveWordService;

    private TestChannel channel;

    @BeforeEach
    void setUp() {
        channel = new TestChannel();
        channel.asyncLLMService = asyncLLMService;
        ReflectionTestUtils.setField(channel, "ssePushService", ssePushService);
        ReflectionTestUtils.setField(channel, "digitalHumanService", digitalHumanService);
        ReflectionTestUtils.setField(channel, "sensitiveWordService", sensitiveWordService);
    }

    @Test
    void runNextStepWithZntBypass_generatingOnBypass_pushesSseAndZnt() {
        WebhookVo webhookVo = baseWebhook();
        webhookVo.setHumanCode("dh-test");

        channel.runNextStepWithZntBypass(
                webhookVo,
                CallbackType.GENERATING,
                Scope.USER,
                ContentType.TEXT.getCode(),
                "生成中",
                0,
                SSEChannel.BYPASS,
                null
        );

        verify(ssePushService).push(eq(SSEChannel.BYPASS), eq("q1"), any());
        verify(asyncLLMService).sendModelReplyToZnt(any());
    }

    @Test
    void runNextStepWithZntBypass_endEvent_skipsZnt() {
        WebhookVo webhookVo = baseWebhook();
        webhookVo.setHumanCode("dh-test");

        channel.runNextStepWithZntBypass(
                webhookVo,
                CallbackType.END,
                Scope.USER,
                ContentType.TEXT.getCode(),
                null,
                0,
                SSEChannel.BYPASS,
                null
        );

        verify(ssePushService).push(eq(SSEChannel.BYPASS), eq("q1"), any());
        verify(asyncLLMService, never()).sendModelReplyToZnt(any());
    }

    @Test
    void runNextStepWithZntBypass_nonBypassChannel_skipsZnt() {
        WebhookVo webhookVo = baseWebhook();
        webhookVo.setHumanCode("dh-test");

        channel.runNextStepWithZntBypass(
                webhookVo,
                CallbackType.GENERATING,
                Scope.USER,
                ContentType.TEXT.getCode(),
                "生成中",
                0,
                SSEChannel.CHAT_BOT,
                null
        );

        verify(ssePushService).push(eq(SSEChannel.CHAT_BOT), eq("q1"), any());
        verify(asyncLLMService, never()).sendModelReplyToZnt(any());
    }

    @Test
    void runNextStepWithZntBypass_replyFiltersSensitiveBeforeZnt() {
        WebhookVo webhookVo = baseWebhook();
        webhookVo.setHumanCode("dh-test");
        DigitalHuman human = new DigitalHuman();
        human.setCode("dh-test");
        when(sensitiveWordService.filterAnswerBeforePublish(anyString(), eq(webhookVo), anyString()))
                .thenReturn("filtered-answer");

        channel.runNextStepWithZntBypass(
                webhookVo,
                CallbackType.REPLY,
                Scope.USER,
                ContentType.MARKDOWN.getCode(),
                "raw-answer",
                0,
                SSEChannel.BYPASS,
                human
        );

        verify(sensitiveWordService).filterAnswerBeforePublish("raw-answer", webhookVo, "dh-test");
        verify(asyncLLMService).sendModelReplyToZnt(any());
    }

    @Test
    void runNextStepWithZntBypass_resolvesHumanByAccountIdWhenHumanCodeMissing() {
        WebhookVo webhookVo = baseWebhook();
        webhookVo.setHumanCode(null);
        webhookVo.setCode("739");
        DigitalHuman human = new DigitalHuman();
        human.setAccountId(739L);
        when(digitalHumanService.getDigitalHumanCacheByAccountId(739L)).thenReturn(human);

        channel.runNextStepWithZntBypass(
                webhookVo,
                CallbackType.FINISH,
                Scope.USER,
                ContentType.TEXT.getCode(),
                null,
                0,
                SSEChannel.BYPASS,
                null
        );

        verify(asyncLLMService).sendModelReplyToZnt(any());
    }

    @Test
    void runNextStepWithZntBypass_skipsWhenAccountIdNotBound() {
        WebhookVo webhookVo = baseWebhook();
        webhookVo.setHumanCode(null);
        webhookVo.setCode("739");
        when(digitalHumanService.getDigitalHumanCacheByAccountId(739L)).thenReturn(null);

        channel.runNextStepWithZntBypass(
                webhookVo,
                CallbackType.GENERATING,
                Scope.USER,
                ContentType.TEXT.getCode(),
                "生成中",
                0,
                SSEChannel.BYPASS,
                null
        );

        verify(ssePushService).push(eq(SSEChannel.BYPASS), eq("q1"), any());
        verify(asyncLLMService, never()).sendModelReplyToZnt(any());
    }

    private static WebhookVo baseWebhook() {
        WebhookVo webhookVo = new WebhookVo();
        webhookVo.setCode("739");
        webhookVo.setQuestionId("q1");
        webhookVo.setMessageRound("mr1");
        webhookVo.setSender("1787161");
        Messages messages = new Messages();
        messages.setTitle("hello");
        webhookVo.setMessages(messages);
        return webhookVo;
    }
}
