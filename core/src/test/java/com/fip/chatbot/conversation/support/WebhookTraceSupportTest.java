package com.nxin.chatbot.conversation.support;

import com.nxin.chatbot.rasa.vo.WebhookVo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.concurrent.atomic.AtomicReference;

class WebhookTraceSupportTest {

    private final WebhookTraceSupport support = new WebhookTraceSupport();

    @AfterEach
    void tearDown() {
        MDC.clear();
    }

    @Test
    void resolveTraceId_prefersClientHeader() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(WebhookTraceSupport.HEADER_TRACE_ID, "client-trace-001");
        Assertions.assertEquals("client-trace-001", WebhookTraceSupport.resolveTraceId(request));
    }

    @Test
    void beginHttpRequest_putsTraceAndPodIntoMdc() {
        ReflectionTestUtils.setField(support, "enabled", true);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(WebhookTraceSupport.HEADER_TRACE_ID, "trace-abc");

        support.beginHttpRequest(request);

        Assertions.assertEquals("trace-abc", MDC.get(WebhookTraceSupport.MDC_TRACE_ID));
        Assertions.assertNotNull(MDC.get(WebhookTraceSupport.MDC_POD));
        support.clear();
    }

    @Test
    void applyWebhook_putsBusinessIdsIntoMdc() {
        ReflectionTestUtils.setField(support, "enabled", true);
        WebhookVo webhookVo = new WebhookVo();
        webhookVo.setQuestionId("q_test");
        webhookVo.setConversationId("c_test");
        webhookVo.setBoId("70001");
        webhookVo.setTimingEntryPoint("chat_bot");

        support.applyWebhook(webhookVo);

        Assertions.assertEquals("q_test", MDC.get(WebhookTraceSupport.MDC_QUESTION_ID));
        Assertions.assertEquals("c_test", MDC.get(WebhookTraceSupport.MDC_CONVERSATION_ID));
        Assertions.assertEquals("70001", MDC.get(WebhookTraceSupport.MDC_BO_ID));
        Assertions.assertEquals("chat_bot", MDC.get(WebhookTraceSupport.MDC_ENTRY_POINT));
    }

    @Test
    void decorate_propagatesMdcToAsyncThread() throws InterruptedException {
        ReflectionTestUtils.setField(support, "enabled", true);
        MDC.put(WebhookTraceSupport.MDC_TRACE_ID, "trace-async");
        AtomicReference<String> asyncTraceId = new AtomicReference<>();

        Thread worker = new Thread(support.decorate(() ->
                asyncTraceId.set(MDC.get(WebhookTraceSupport.MDC_TRACE_ID))));
        worker.start();
        worker.join();

        Assertions.assertEquals("trace-async", asyncTraceId.get());
    }
}
