package com.nxin.chatbot.openclaw.service;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.llm.openclaw.service.OpenClawPendingQueueService;
import com.nxin.chatbot.llm.openclaw.service.OpenClawService;
import com.nxin.chatbot.llm.openclaw.service.UserOpenClawBindingService;
import com.nxin.chatbot.llm.service.channel.OpenClawChannel;
import com.nxin.chatbot.llm.openclaw.service.impl.OpenClawCallbackServiceImpl;
import com.nxin.chatbot.llm.openclaw.vo.OpenClawPendingItem;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * 回调：网关就绪时顺序消费 pending；同一用户连续两次回调（模拟队列第二次已空）时，
 * streamFromPending 仅应在仍有 pending 时执行，避免对同一批会话重复拉起流（幂等语义骨架）。
 */
@ExtendWith(MockitoExtension.class)
class OpenClawCallbackServiceTest {

    @Mock
    private OpenClawPendingQueueService pendingQueueService;

    @Mock
    private UserOpenClawBindingService bindingService;

    @Mock
    private OpenClawService openClawService;

    @Mock
    private OpenClawChannel openClawChannel;

    @InjectMocks
    private OpenClawCallbackServiceImpl callbackService;

    @Test
    void processCallback_twice_when_second_pending_empty_streams_only_once() {
        JSONObject body = new JSONObject();
        body.put("user_id", "164#70001");
        body.put("system_id", "164");
        body.put("k8s_state", 2);
        body.put("base_url", "https://gw.example/v1");
        body.put("api_key", "ak-test");
        body.put("task_id", "task-same-id");

        OpenClawPendingItem item = new OpenClawPendingItem();
        item.setQuestionId("q1");

        AtomicInteger invoke = new AtomicInteger();
        doAnswer(invocation -> {
            int n = invoke.getAndIncrement();
            Consumer<OpenClawPendingItem> consumer = invocation.getArgument(1);
            if (n == 0) {
                consumer.accept(item);
            }
            return null;
        }).when(pendingQueueService).consumeSequential(eq("164#70001"), any());

        callbackService.processCallback(body);
        callbackService.processCallback(body);

        verify(bindingService, times(2)).saveOrUpdate(eq(164), eq(70001L), any());
        verify(openClawService, times(1)).streamFromPending(
                eq(openClawChannel), eq(item), eq("https://gw.example/v1"), eq("ak-test"), eq("164#70001"));
    }
}
