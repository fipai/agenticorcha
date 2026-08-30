package com.nxin.chatbot.conversation.service.impl;

import com.nxin.chatbot.conversation.dao.ChatMessageHistoryDao;
import com.nxin.chatbot.conversation.dao.ChatMessageReplyTimingDao;
import com.nxin.chatbot.conversation.dao.ChatMessageTokenDao;
import com.nxin.chatbot.conversation.domain.ChatMessageHistory;
import com.nxin.chatbot.conversation.domain.ChatMessageToken;
import com.nxin.chatbot.llm.support.ReplyTimingContext;
import com.nxin.chatbot.conversation.domain.ChatMessageReplyTiming;
import com.nxin.chatbot.llm.support.ReplyTimingEntryPoint;
import com.nxin.chatbot.llm.support.ReplyTimingStatus;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReplyTimingRecorderImplTest {

    @Mock
    private ChatMessageReplyTimingDao chatMessageReplyTimingDao;
    @Mock
    private ChatMessageHistoryDao chatMessageHistoryDao;
    @Mock
    private ChatMessageTokenDao chatMessageTokenDao;

    @InjectMocks
    private ReplyTimingRecorderImpl replyTimingRecorder;

    @Test
    void recordFinishWithoutHistoryStillUpserts() {
        WebhookVo webhookVo = new WebhookVo();
        webhookVo.setQuestionId("q-no-history");
        webhookVo.setBoId("2002");
        webhookVo.setCode("dh002");
        webhookVo.setSystemId("1");
        webhookVo.setTimingEntryPoint(ReplyTimingEntryPoint.CHAT_BOT);

        ReplyTimingContext ctx = new ReplyTimingContext("q-no-history");
        ctx.applyWebhookVo(webhookVo);
        ctx.setControllerEntryMs(1_000L);
        ctx.setChannelStarted(true);
        ctx.setChannelStartMs(1_500L);
        ctx.setFirstResponseRecorded(true);
        ctx.setFirstResponseMs(2_000L);
        ctx.setFirstEvent("generating");

        when(chatMessageHistoryDao.selectBYQuestionId("q-no-history")).thenReturn(null);
        when(chatMessageTokenDao.selectDetailByQuestionIdList(any())).thenReturn(List.of());

        replyTimingRecorder.recordFinish(ctx, 5_000L, "finish", "CHAT_BOT", ReplyTimingStatus.SUCCESS);

        verify(chatMessageReplyTimingDao).upsert(any());
    }

    @Test
    void recordFinishEnrichesFromHistoryWhenPresent() {
        ChatMessageHistory history = new ChatMessageHistory();
        history.setQuestionId("q-with-history");
        history.setHumanCode("from-history");
        history.setRoleType(6);
        history.setUserId(99L);
        history.setSystemId(2);
        when(chatMessageHistoryDao.selectBYQuestionId("q-with-history")).thenReturn(history);
        when(chatMessageTokenDao.selectDetailByQuestionIdList(any())).thenReturn(List.of());

        ReplyTimingContext ctx = new ReplyTimingContext("q-with-history");
        ctx.setControllerEntryMs(1_000L);
        ctx.setChannelStarted(true);
        ctx.setChannelStartMs(1_200L);
        ctx.setFirstResponseRecorded(true);
        ctx.setFirstResponseMs(1_800L);

        replyTimingRecorder.recordFinish(ctx, 3_000L, "finish", "CHAT_BOT", ReplyTimingStatus.SUCCESS);

        verify(chatMessageReplyTimingDao).upsert(any());
    }

    @Test
    void recordAbortSkipsBlankQuestionId() {
        replyTimingRecorder.recordAbort(new WebhookVo(), null, System.currentTimeMillis(), ReplyTimingStatus.ABORT);
        verify(chatMessageReplyTimingDao, never()).upsert(any());
    }

    @Test
    void skipDegradedOverwriteWhenExistingHasEntryPoint() {
        ChatMessageReplyTiming existing = new ChatMessageReplyTiming();
        existing.setEntryPoint(ReplyTimingEntryPoint.CHAT_BOT);
        existing.setTimingStatus(ReplyTimingStatus.SUCCESS);
        existing.setChannelStartMs(100L);
        existing.setTotalMs(1033);

        ChatMessageReplyTiming incoming = new ChatMessageReplyTiming();
        incoming.setEntryPoint(ReplyTimingEntryPoint.UNKNOWN);
        incoming.setTimingStatus(ReplyTimingStatus.SUCCESS);
        incoming.setChannelStartMs(0L);
        incoming.setTotalMs(344);

        assertTrue(ReplyTimingRecorderImpl.shouldSkipDegradedOverwrite(existing, incoming));
    }

    @Test
    void recordFinishSkipsWhenExistingWouldBeOverwrittenByDegradedRow() {
        ChatMessageReplyTiming existing = new ChatMessageReplyTiming();
        existing.setQuestionId("q-protect");
        existing.setEntryPoint(ReplyTimingEntryPoint.CHAT_BOT);
        existing.setTimingStatus(ReplyTimingStatus.SUCCESS);
        existing.setChannelStartMs(100L);
        existing.setTotalMs(1033);
        when(chatMessageReplyTimingDao.selectByQuestionId("q-protect")).thenReturn(existing);
        when(chatMessageHistoryDao.selectBYQuestionId("q-protect")).thenReturn(null);
        when(chatMessageTokenDao.selectDetailByQuestionIdList(any())).thenReturn(List.of());

        ReplyTimingContext ctx = new ReplyTimingContext("q-protect");
        ctx.setControllerEntryMs(1_000L);
        ctx.setFirstResponseRecorded(true);
        ctx.setFirstResponseMs(1_001L);
        ctx.setFirstEvent("generating");

        replyTimingRecorder.recordFinish(ctx, 1_344L, "finish", "CHAT_BOT", ReplyTimingStatus.SUCCESS);

        verify(chatMessageReplyTimingDao, never()).upsert(any());
    }

    @Test
    void shouldNotSkipWhenNoExistingRow() {
        assertFalse(ReplyTimingRecorderImpl.shouldSkipDegradedOverwrite(null, new ChatMessageReplyTiming()));
    }
}
