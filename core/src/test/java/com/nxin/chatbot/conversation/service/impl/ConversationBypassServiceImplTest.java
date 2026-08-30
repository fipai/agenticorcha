package com.nxin.chatbot.conversation.service.impl;

import com.nxin.chatbot.conversation.enums.ConversationType;
import com.nxin.chatbot.conversation.support.WebhookTraceSupport;
import com.nxin.chatbot.llm.support.ReplyTimingIngressSupport;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.chatbot.sse.controller.SseEmitterServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ConversationBypassServiceImplTest {

    @Mock
    private SseEmitterServer sseEmitterServer;
    @Mock
    private ReplyTimingIngressSupport replyTimingIngressSupport;
    @Mock
    private WebhookTraceSupport webhookTraceSupport;

    @InjectMocks
    private ConversationBypassServiceImpl conversationBypassService;

    @Test
    void bypassWebhook_taskConversation_shouldSkipReplyTimingIngress() {
        WebhookVo vo = baseWebhook();
        vo.setConversationType(ConversationType.TASK.getCode());
        when(sseEmitterServer.connect(any())).thenReturn(new SseEmitter());

        conversationBypassService.bypassWebhook(vo, null);

        verify(replyTimingIngressSupport, never()).markRequestIngress(any());
    }

    @Test
    void bypassWebhook_normalConversation_shouldMarkReplyTimingIngress() {
        WebhookVo vo = baseWebhook();
        vo.setConversationType(ConversationType.NORMAL.getCode());
        when(sseEmitterServer.connect(any())).thenReturn(new SseEmitter());

        conversationBypassService.bypassWebhook(vo, null);

        verify(replyTimingIngressSupport).markRequestIngress(vo);
    }

    private static WebhookVo baseWebhook() {
        WebhookVo vo = new WebhookVo();
        vo.setBoId("100");
        vo.setCode("dh001");
        vo.setType(3);
        vo.setQuestionId("q-1");
        return vo;
    }
}
