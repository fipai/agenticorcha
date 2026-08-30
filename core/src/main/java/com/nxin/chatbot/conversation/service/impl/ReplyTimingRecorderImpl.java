package com.nxin.chatbot.conversation.service.impl;

import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.conversation.dao.ChatMessageHistoryDao;
import com.nxin.chatbot.conversation.dao.ChatMessageReplyTimingDao;
import com.nxin.chatbot.conversation.dao.ChatMessageTokenDao;
import com.nxin.chatbot.conversation.domain.ChatMessageHistory;
import com.nxin.chatbot.conversation.domain.ChatMessageReplyTiming;
import com.nxin.chatbot.conversation.domain.ChatMessageToken;
import com.nxin.chatbot.llm.support.ReplyTimingStatus;
import com.nxin.chatbot.conversation.service.ReplyTimingRecorder;
import com.nxin.chatbot.digital.support.ReplyTimingChannelEnrichSupport;
import com.nxin.chatbot.llm.support.ReplyTimingContext;
import com.nxin.chatbot.llm.support.ReplyTimingEntryPoint;
import com.nxin.chatbot.llm.support.ReplyTimingMetrics;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import jakarta.annotation.Resource;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Slf4j
@Service
public class ReplyTimingRecorderImpl implements ReplyTimingRecorder {

    @Resource
    private ChatMessageReplyTimingDao chatMessageReplyTimingDao;
    @Resource
    private ChatMessageHistoryDao chatMessageHistoryDao;
    @Resource
    private ChatMessageTokenDao chatMessageTokenDao;

    @Override
    public void recordFinish(ReplyTimingContext context, long finishMs, String endEvent, String sseChannel, int timingStatus) {
        if (context == null || StringUtils.isBlank(context.getQuestionId())) {
            return;
        }
        upsert(buildRow(context, finishMs, endEvent, sseChannel, timingStatus));
    }

    @Override
    public void recordAbort(WebhookVo webhookVo, ReplyTimingContext context, long abortMs, int timingStatus) {
        if (context == null || StringUtils.isBlank(context.getQuestionId())) {
            return;
        }
        if (webhookVo != null) {
            context.applyWebhookVo(webhookVo);
        }
        upsert(buildAbortRow(context, abortMs, timingStatus));
    }

    private void upsert(ChatMessageReplyTiming row) {
        ChatMessageReplyTiming existing = chatMessageReplyTimingDao.selectByQuestionId(row.getQuestionId());
        if (shouldSkipDegradedOverwrite(existing, row)) {
            log.info("[reply-timing] skip degraded overwrite questionId={} existingEntryPoint={} existingTotalMs={} incomingEntryPoint={} incomingTotalMs={}",
                    row.getQuestionId(),
                    existing.getEntryPoint(),
                    existing.getTotalMs(),
                    row.getEntryPoint(),
                    row.getTotalMs());
            return;
        }
        chatMessageReplyTimingDao.upsert(row);
        log.info("[reply-timing] upsert questionId={} status={} totalMs={}",
                row.getQuestionId(), row.getTimingStatus(), row.getTotalMs());
    }

    /**
     * 防止 GRPC 重复回调产生的 fallback 记录覆盖完整 ingress/channel 记录。
     */
    static boolean shouldSkipDegradedOverwrite(ChatMessageReplyTiming existing, ChatMessageReplyTiming incoming) {
        if (existing == null || incoming == null) {
            return false;
        }
        if (existing.getTimingStatus() != null && existing.getTimingStatus() == ReplyTimingStatus.IN_PROGRESS) {
            return false;
        }
        boolean existingHasEntry = hasMeaningfulEntryPoint(existing.getEntryPoint());
        boolean incomingDegraded = !hasMeaningfulEntryPoint(incoming.getEntryPoint());
        boolean existingHasChannel = existing.getChannelStartMs() != null && existing.getChannelStartMs() > 0L;
        boolean incomingNoChannel = incoming.getChannelStartMs() == null || incoming.getChannelStartMs() <= 0L;
        if (existingHasEntry && incomingDegraded) {
            return true;
        }
        return existingHasChannel && incomingNoChannel
                && existing.getTimingStatus() != null
                && existing.getTimingStatus() == ReplyTimingStatus.SUCCESS;
    }

    private static boolean hasMeaningfulEntryPoint(String entryPoint) {
        return StringUtils.isNotBlank(entryPoint) && !ReplyTimingEntryPoint.UNKNOWN.equals(entryPoint);
    }

    private ChatMessageReplyTiming buildRow(ReplyTimingContext ctx, long finishMs, String endEvent,
                                            String sseChannel, int timingStatus) {
        enrichContextIfNeeded(ctx);
        ReplyTimingMetrics metrics = ReplyTimingMetrics.compute(ctx, finishMs, timingStatus);
        ChatMessageReplyTiming row = baseRow(ctx);
        row.setSseChannel(StringUtils.trimToEmpty(sseChannel));
        row.setFirstEvent(StringUtils.defaultIfBlank(ctx.getFirstEvent(), metrics.noFirst() ? "" : ctx.getFirstEvent()));
        row.setEndEvent(StringUtils.defaultIfBlank(endEvent, ""));
        row.setFirstResponseMs(metrics.firstResponseMs());
        row.setFinishMs(finishMs);
        row.setPreChannelMs(metrics.preChannelMs());
        row.setFirstWaitMs(metrics.firstWaitMs());
        row.setLastWaitMs(metrics.lastWaitMs());
        row.setFirstWaitTotalMs(metrics.firstWaitTotalMs());
        row.setTotalMs(metrics.totalMs());
        row.setTimingStatus(metrics.resolvedStatus(timingStatus));
        return row;
    }

    private ChatMessageReplyTiming buildAbortRow(ReplyTimingContext ctx, long abortMs, int timingStatus) {
        enrichContextIfNeeded(ctx);
        ChatMessageReplyTiming row = baseRow(ctx);
        row.setFinishMs(abortMs);
        int preChannel = ctx.isChannelStarted()
                ? ReplyTimingMetrics.safeInt(abortMs - ctx.getChannelStartMs())
                : ReplyTimingMetrics.safeInt(abortMs - ctx.getControllerEntryMs());
        row.setPreChannelMs(preChannel);
        row.setFirstWaitMs(0);
        row.setLastWaitMs(0);
        row.setFirstWaitTotalMs(0);
        row.setTotalMs(ReplyTimingMetrics.safeInt(abortMs - ctx.getControllerEntryMs()));
        row.setTimingStatus(timingStatus);
        return row;
    }

    private ChatMessageReplyTiming baseRow(ReplyTimingContext ctx) {
        ChatMessageReplyTiming row = new ChatMessageReplyTiming();
        row.setQuestionId(ctx.getQuestionId());
        row.setConversationId(StringUtils.defaultIfBlank(ctx.getConversationId(), ""));
        row.setUserId(ctx.getUserId() != null ? ctx.getUserId() : 0L);
        row.setHumanCode(StringUtils.defaultIfBlank(ctx.getHumanCode(), ""));
        row.setSystemId(ctx.getSystemId() != null ? ctx.getSystemId() : 1);
        row.setRoleType(ctx.getRoleType() != null ? ctx.getRoleType() : 1);
        row.setEntryPoint(StringUtils.defaultIfBlank(ctx.getEntryPoint(), ReplyTimingEntryPoint.UNKNOWN));
        row.setMessageChannel(StringUtils.defaultIfBlank(ctx.getMessageChannel(), ""));
        row.setChannelName(StringUtils.defaultIfBlank(ctx.getChannelName(), ""));
        row.setChannelSource(StringUtils.defaultIfBlank(ctx.getChannelSource(), ""));
        row.setChannelImpl(StringUtils.defaultIfBlank(ctx.getChannelImpl(), ""));
        row.setResolvedBotId(ctx.getResolvedBotId() != null ? ctx.getResolvedBotId() : 0L);
        row.setControllerEntryMs(ctx.getControllerEntryMs());
        row.setChannelStartMs(ctx.isChannelStarted() ? ctx.getChannelStartMs() : 0L);
        row.setStatus(true);
        return row;
    }

    private void enrichContextIfNeeded(ReplyTimingContext ctx) {
        if (ctx.getWebhookVo() != null) {
            ctx.applyWebhookVo(ctx.getWebhookVo());
        }
        ChatMessageHistory history = chatMessageHistoryDao.selectBYQuestionId(ctx.getQuestionId());
        ChatMessageToken token = firstToken(ctx.getQuestionId());
        ReplyTimingChannelEnrichSupport.enrichContext(ctx, history, token);
    }

    private ChatMessageToken firstToken(String questionId) {
        List<ChatMessageToken> tokens = chatMessageTokenDao.selectDetailByQuestionIdList(List.of(questionId));
        if (tokens == null || tokens.isEmpty()) {
            return null;
        }
        return tokens.getFirst();
    }
}
