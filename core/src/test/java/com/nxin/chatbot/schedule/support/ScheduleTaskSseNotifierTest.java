package com.nxin.chatbot.schedule.support;

import com.nxin.chatbot.llm.support.ReplyTimingEntryPoint;
import com.nxin.chatbot.llm.support.ReplyTimingIngressSupport;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.chatbot.sse.service.SsePushService;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class ScheduleTaskSseNotifierTest {

    @Mock
    private SsePushService ssePushService;
    @Mock
    private ReplyTimingIngressSupport replyTimingIngressSupport;

    @InjectMocks
    private ScheduleTaskSseNotifier notifier;

    @Test
    void pushImmediateFailure_shouldAbortOrphanTimingBeforeSsePush() {
        notifier.pushImmediateFailure("trace-1", "conv-1", "dh001", "执行失败");

        ArgumentCaptor<WebhookVo> captor = ArgumentCaptor.forClass(WebhookVo.class);
        verify(replyTimingIngressSupport).recordAbort(captor.capture(), eq("schedule-immediate-fail"));
        WebhookVo vo = captor.getValue();
        Assertions.assertEquals("trace-1", vo.getQuestionId());
        Assertions.assertEquals("conv-1", vo.getConversationId());
        Assertions.assertEquals("dh001", vo.getCode());
        Assertions.assertEquals(ReplyTimingEntryPoint.SCHEDULE, vo.getTimingEntryPoint());
        verify(ssePushService, times(2)).push(any(), eq("trace-1"), any());
    }

    @Test
    void pushImmediateFailure_blankTraceId_shouldSkip() {
        notifier.pushImmediateFailure("", "conv-1", "dh001", "执行失败");
        verifyNoInteractions(replyTimingIngressSupport, ssePushService);
    }
}
