package com.nxin.chatbot.llm.support;

import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.chatbot.conversation.service.ReplyTimingRecorder;
import com.nxin.chatbot.llm.enums.CallbackType;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.chatbot.sse.entity.ChatChannelEvent;
import com.nxin.chatbot.sse.enums.SSEChannel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ChannelReplyTimingSupportTest {

    @Mock
    private ReplyTimingRecorder replyTimingRecorder;

    @Mock
    private ReplyTimingContextRedisStore contextRedisStore;

    @InjectMocks
    private ChannelReplyTimingSupport support;

    private final Map<String, ReplyTimingContext> backing = new ConcurrentHashMap<>();
    private final Set<String> terminal = ConcurrentHashMap.newKeySet();

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(support, "timeoutMs", 1_800_000L);
        backing.clear();
        terminal.clear();

        lenient().when(contextRedisStore.isTerminal(anyString())).thenAnswer(inv ->
                terminal.contains(inv.getArgument(0)));

        lenient().when(contextRedisStore.get(anyString())).thenAnswer(inv -> {
            String id = inv.getArgument(0);
            ReplyTimingContext ctx = backing.get(id);
            return ctx == null ? null : ReplyTimingContextSnapshot.from(ctx).toContext();
        });

        lenient().doAnswer(inv -> {
            ReplyTimingContext ctx = inv.getArgument(0);
            if (ctx != null && !ctx.isFinished()) {
                backing.put(ctx.getQuestionId(), ReplyTimingContextSnapshot.from(ctx).toContext());
            }
            return null;
        }).when(contextRedisStore).save(any());

        lenient().doAnswer(inv -> {
            backing.remove(inv.getArgument(0));
            terminal.add(inv.getArgument(0));
            return null;
        }).when(contextRedisStore).remove(anyString());

        lenient().when(contextRedisStore.tryAcquireFinishLock(anyString())).thenReturn(true);

        lenient().doAnswer(inv -> null).when(contextRedisStore).releaseFinishLock(anyString());

        lenient().when(contextRedisStore.listExpiredQuestionIds(anyLong())).thenAnswer(inv -> {
            long deadline = inv.getArgument(0);
            return backing.entrySet().stream()
                    .filter(e -> !e.getValue().isFinished())
                    .filter(e -> {
                        long start = e.getValue().getControllerEntryMs();
                        return start > 0 && start < deadline;
                    })
                    .map(Map.Entry::getKey)
                    .toList();
        });
    }

    @Test
    void logsAndPersistsOnFinishAfterIngressAndChannelStart() {
        WebhookVo webhookVo = new WebhookVo();
        webhookVo.setQuestionId("q-timing-1");
        webhookVo.setConversationId("c-timing-1");
        webhookVo.setResolvedChannelName("zxh2-test");
        webhookVo.setChannelSource("zxh2");
        webhookVo.setTimingEntryPoint(ReplyTimingEntryPoint.CHAT_BOT);
        webhookVo.setBoId("1001");
        webhookVo.setCode("dh001");
        webhookVo.setSystemId("1");

        BotChannel botChannel = new BotChannel();
        botChannel.setName("zxh2-test");

        support.markRequestIngress(webhookVo);
        support.markChannelStart(webhookVo, botChannel, "Zxh2Channel");

        long startMs = System.currentTimeMillis();
        ChatChannelEvent generating = event(CallbackType.GENERATING.getCode(), "q-timing-1", startMs + 2000);
        ChatChannelEvent finish = event(CallbackType.FINISH.getCode(), "q-timing-1", startMs + 24000);

        assertDoesNotThrow(() -> support.onOutboundEvent(SSEChannel.CHAT_BOT, "q-timing-1", generating));
        assertDoesNotThrow(() -> support.onOutboundEvent(SSEChannel.CHAT_BOT, "q-timing-1", finish));

        verify(replyTimingRecorder).recordFinish(any(), anyLong(), anyString(), anyString(), any());
        verify(contextRedisStore).remove(eq("q-timing-1"));
    }

    @Test
    void duplicateFinishAfterTerminalIsIgnored() {
        WebhookVo webhookVo = new WebhookVo();
        webhookVo.setQuestionId("q-dup-finish");
        webhookVo.setTimingEntryPoint(ReplyTimingEntryPoint.CHAT_BOT);
        support.markRequestIngress(webhookVo);

        long startMs = System.currentTimeMillis();
        ChatChannelEvent generating = event(CallbackType.GENERATING.getCode(), "q-dup-finish", startMs + 500);
        ChatChannelEvent finish = event(CallbackType.FINISH.getCode(), "q-dup-finish", startMs + 1000);

        support.onOutboundEvent(SSEChannel.CHAT_BOT, "q-dup-finish", generating);
        support.onOutboundEvent(SSEChannel.CHAT_BOT, "q-dup-finish", finish);

        support.onOutboundEvent(SSEChannel.CHAT_BOT, "q-dup-finish", generating);
        support.onOutboundEvent(SSEChannel.CHAT_BOT, "q-dup-finish", finish);

        verify(replyTimingRecorder, times(1)).recordFinish(any(), anyLong(), anyString(), anyString(), any());
    }

    @Test
    void finishWithoutContextIsIgnored() {
        long startMs = System.currentTimeMillis();
        ChatChannelEvent finish = event(CallbackType.FINISH.getCode(), "q-no-ctx", startMs + 1000);

        support.onOutboundEvent(SSEChannel.CHAT_BOT, "q-no-ctx", finish);

        verify(replyTimingRecorder, never()).recordFinish(any(), anyLong(), anyString(), anyString(), any());
    }

    @Test
    void expireStaleContextsPersistsTimeout() {
        WebhookVo webhookVo = new WebhookVo();
        webhookVo.setQuestionId("q-timeout");
        webhookVo.setConversationId("c-timeout");
        webhookVo.setTimingEntryPoint(ReplyTimingEntryPoint.CHAT_BOT_ASYNC);
        support.markRequestIngress(webhookVo);
        ReflectionTestUtils.setField(support, "timeoutMs", 0L);

        assertDoesNotThrow(() -> support.expireStaleContexts());
        verify(replyTimingRecorder, atLeastOnce()).recordFinish(any(), anyLong(), anyString(), anyString(), any());
    }
    
    @Test
    void startEventDoesNotCountAsFirstResponse() {
        WebhookVo webhookVo = new WebhookVo();
        webhookVo.setQuestionId("q-start-ignore");
        support.markRequestIngress(webhookVo);

        long startMs = System.currentTimeMillis();
        ChatChannelEvent start = event(CallbackType.START.getCode(), "q-start-ignore", startMs + 100);
        ChatChannelEvent generating = event(CallbackType.GENERATING.getCode(), "q-start-ignore", startMs + 500);
        ChatChannelEvent finish = event(CallbackType.FINISH.getCode(), "q-start-ignore", startMs + 1000);

        support.onOutboundEvent(SSEChannel.CHAT_BOT, "q-start-ignore", start);
        support.onOutboundEvent(SSEChannel.CHAT_BOT, "q-start-ignore", generating);

        ReplyTimingContext ctx = backing.get("q-start-ignore");
        org.junit.jupiter.api.Assertions.assertNotNull(ctx);
        org.junit.jupiter.api.Assertions.assertEquals(CallbackType.GENERATING.getCode(), ctx.getFirstEvent());

        support.onOutboundEvent(SSEChannel.CHAT_BOT, "q-start-ignore", finish);
        verify(replyTimingRecorder).recordFinish(any(), anyLong(), eq(CallbackType.FINISH.getCode()), anyString(), any());
    }

    private static ChatChannelEvent event(String eventCode, String questionId, long timeMs) {
        ChatChannelEvent event = new ChatChannelEvent();
        event.setEvent(eventCode);
        event.setQuestionId(questionId);
        event.setTime(timeMs);
        return event;
    }
}
