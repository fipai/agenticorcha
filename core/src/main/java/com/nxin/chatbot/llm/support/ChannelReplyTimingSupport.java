package com.nxin.chatbot.llm.support;

import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.conversation.service.ReplyTimingRecorder;
import com.nxin.chatbot.llm.enums.CallbackType;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.chatbot.sse.entity.ChatChannelEvent;
import com.nxin.chatbot.sse.enums.SSEChannel;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;

/**
 * 问答请求耗时：Redis 共享上下文 + SSE 出站检测 + 日志 + 落库触发。
 */
@Slf4j
@Component
public class ChannelReplyTimingSupport {

    private static final Set<String> END_EVENTS = Set.of(
            CallbackType.FINISH.getCode(),
            CallbackType.ASYNC_FINISH.getCode()
    );

    private static final Set<String> IGNORE_FIRST_EVENTS = Set.of(
            CallbackType.START.getCode(),
            CallbackType.END.getCode(),
            CallbackType.ASYNC_START.getCode(),
            CallbackType.ASYNC_CREATE.getCode(),
            CallbackType.FILE_END.getCode(),
            CallbackType.FINISH.getCode(),
            CallbackType.ASYNC_FINISH.getCode(),
            CallbackType.TOKEN_USAGE.getCode(),
            CallbackType.INJECTED.getCode(),
            CallbackType.CITATION.getCode(),
            CallbackType.FOLLOWUPS.getCode(),
            CallbackType.TRUST.getCode(),
            CallbackType.OPTIONS.getCode(),
            CallbackType.PING.getCode()
    );

    @Resource
    private ReplyTimingContextRedisStore contextRedisStore;

    @Resource
    private ReplyTimingRecorder replyTimingRecorder;

    @Value("${chatbot.reply-timing.timeout-ms:1800000}")
    private long timeoutMs;

    /**
     * questionId 确定后注册起点（幂等）。
     */
    public void markRequestIngress(WebhookVo webhookVo) {
        if (webhookVo == null || !isValidQuestionId(webhookVo.getQuestionId())) {
            return;
        }
        long ingressMs = System.currentTimeMillis();
        ReplyTimingContext ctx = contextRedisStore.get(webhookVo.getQuestionId());
        if (ctx == null) {
            ctx = new ReplyTimingContext(webhookVo.getQuestionId());
        }
        if (ctx.getControllerEntryMs() <= 0L) {
            ctx.setControllerEntryMs(ingressMs);
        }
        ctx.applyWebhookVo(webhookVo);
        contextRedisStore.save(ctx);
    }

    /**
     * Channel 调用前打点（幂等）。
     */
    public void markChannelStart(WebhookVo webhookVo, BotChannel botChannel, String channelImpl) {
        if (webhookVo == null || !isValidQuestionId(webhookVo.getQuestionId())) {
            return;
        }
        long channelStartMs = System.currentTimeMillis();
        ReplyTimingContext ctx = contextRedisStore.get(webhookVo.getQuestionId());
        if (ctx == null) {
            ctx = new ReplyTimingContext(webhookVo.getQuestionId());
        }
        ctx.applyWebhookVo(webhookVo);
        if (ctx.getControllerEntryMs() <= 0L) {
            ctx.setControllerEntryMs(channelStartMs);
        }
        if (!ctx.isChannelStarted()) {
            ctx.setChannelStarted(true);
            ctx.setChannelStartMs(channelStartMs);
        }
        ctx.setChannelName(resolveChannelName(webhookVo, botChannel));
        ctx.setChannelSource(ResolvedChannelSupport.effectiveChannelSource(webhookVo, channelImpl));
        ctx.setChannelImpl(StringUtils.trimToEmpty(channelImpl));
        contextRedisStore.save(ctx);
    }

    /**
     * @deprecated 使用 {@link #markChannelStart(WebhookVo, BotChannel, String)}
     */
    @Deprecated
    public void markRequestStart(WebhookVo webhookVo, BotChannel botChannel, String channelImpl) {
        markChannelStart(webhookVo, botChannel, channelImpl);
    }

    public void onOutboundEvent(SSEChannel sseChannel, String targetId, ChatChannelEvent event) {
        if (event == null || sseChannel == null) {
            return;
        }
        String questionId = StringUtils.isNotBlank(event.getQuestionId()) ? event.getQuestionId() : targetId;
        if (!isValidQuestionId(questionId)) {
            return;
        }
        String eventCode = StringUtils.trimToEmpty(event.getEvent());
        if (StringUtils.isBlank(eventCode)) {
            return;
        }
        if (contextRedisStore.isTerminal(questionId)) {
            return;
        }

        ReplyTimingContext ctx = contextRedisStore.get(questionId);
        if (ctx == null) {
            if (END_EVENTS.contains(eventCode)) {
                return;
            }
            ctx = buildFallbackContext(questionId, event);
        }
        long nowMs = System.currentTimeMillis();

        if (!ctx.isFirstResponseRecorded() && !IGNORE_FIRST_EVENTS.contains(eventCode)) {
            ctx.setFirstResponseMs(nowMs);
            ctx.setFirstEvent(eventCode);
            ctx.setFirstResponseRecorded(true);
        }

        if (END_EVENTS.contains(eventCode)) {
            if (ctx.isFinished()) {
                return;
            }
            if (!contextRedisStore.tryAcquireFinishLock(questionId)) {
                return;
            }
            try {
                ReplyTimingContext latest = contextRedisStore.get(questionId);
                if (latest != null) {
                    ctx = latest;
                }
                if (ctx.isFinished()) {
                    return;
                }
                ctx.setFinished(true);
                contextRedisStore.remove(questionId);
                finishContext(ctx, nowMs, eventCode, sseChannel.name(), ReplyTimingStatus.SUCCESS);
            } finally {
                contextRedisStore.releaseFinishLock(questionId);
            }
            return;
        }
        contextRedisStore.save(ctx);
    }

    public void recordAbort(WebhookVo webhookVo, String reason) {
        if (webhookVo == null || !isValidQuestionId(webhookVo.getQuestionId())) {
            return;
        }
        String questionId = webhookVo.getQuestionId();
        ReplyTimingContext ctx = contextRedisStore.get(questionId);
        if (ctx == null) {
            markRequestIngress(webhookVo);
            ctx = contextRedisStore.get(questionId);
        }
        if (ctx == null || ctx.isFinished()) {
            return;
        }
        if (!contextRedisStore.tryAcquireFinishLock(questionId)) {
            return;
        }
        try {
            ReplyTimingContext latest = contextRedisStore.get(questionId);
            if (latest != null) {
                ctx = latest;
            }
            if (ctx.isFinished()) {
                return;
            }
            ctx.setFinished(true);
            contextRedisStore.remove(questionId);
            long nowMs = System.currentTimeMillis();
            logTimingSummary(ctx, nowMs, reason, "", ReplyTimingStatus.ABORT);
            replyTimingRecorder.recordAbort(webhookVo, ctx, nowMs, ReplyTimingStatus.ABORT);
        } finally {
            contextRedisStore.releaseFinishLock(questionId);
        }
    }

    /**
     * 多实例兜底：扫描 Redis 中超时未 FINISH 的上下文，落库 timing_status=3 并释放。
     */
    public int expireStaleContexts() {
        long deadline = System.currentTimeMillis() - timeoutMs;
        List<String> expired = contextRedisStore.listExpiredQuestionIds(deadline);
        int count = 0;
        for (String questionId : expired) {
            if (!contextRedisStore.tryAcquireFinishLock(questionId)) {
                continue;
            }
            try {
                ReplyTimingContext ctx = contextRedisStore.get(questionId);
                if (ctx == null) {
                    contextRedisStore.remove(questionId);
                    continue;
                }
                if (ctx.isFinished()) {
                    contextRedisStore.remove(questionId);
                    continue;
                }
                long start = ctx.getControllerEntryMs() > 0 ? ctx.getControllerEntryMs() : ctx.getChannelStartMs();
                if (start <= 0 || start >= deadline) {
                    continue;
                }
                ctx.setFinished(true);
                contextRedisStore.remove(questionId);
                long nowMs = System.currentTimeMillis();
                logTimingSummary(ctx, nowMs, "timeout", "", ReplyTimingStatus.TIMEOUT);
                replyTimingRecorder.recordFinish(ctx, nowMs, "timeout", "", ReplyTimingStatus.TIMEOUT);
                count++;
            } finally {
                contextRedisStore.releaseFinishLock(questionId);
            }
        }
        return count;
    }

    private void finishContext(ReplyTimingContext ctx, long finishMs, String endEvent, String sseChannel, int status) {
        logTimingSummary(ctx, finishMs, endEvent, sseChannel, status);
        replyTimingRecorder.recordFinish(ctx, finishMs, endEvent, sseChannel, status);
    }

    private ReplyTimingContext buildFallbackContext(String questionId, ChatChannelEvent event) {
        long requestStartMs = resolveRequestStartMs(event);
        ReplyTimingContext ctx = new ReplyTimingContext(questionId);
        ctx.setConversationId(event.getConversationId());
        ctx.setControllerEntryMs(requestStartMs);
        return ctx;
    }

    private static long resolveRequestStartMs(ChatChannelEvent event) {
        if (event.getCreateTime() != null && event.getCreateTime() > 0) {
            return event.getCreateTime();
        }
        if (event.getTime() != null && event.getTime() > 0) {
            return event.getTime();
        }
        return System.currentTimeMillis();
    }

    private static boolean isValidQuestionId(String questionId) {
        return StringUtils.isNotBlank(questionId) && !"-1".equals(questionId.trim());
    }

    private static String resolveChannelName(WebhookVo webhookVo, BotChannel botChannel) {
        if (webhookVo != null && StringUtils.isNotBlank(webhookVo.getResolvedChannelName())) {
            return webhookVo.getResolvedChannelName().trim();
        }
        if (botChannel != null && StringUtils.isNotBlank(botChannel.getName())) {
            return botChannel.getName().trim();
        }
        return "unknown";
    }

    private void logTimingSummary(ReplyTimingContext ctx, long finishMs, String endEvent, String sseChannel, int timingStatus) {
        ReplyTimingMetrics metrics = ReplyTimingMetrics.compute(ctx, finishMs, timingStatus);
        log.info("[channel-reply-timing] entryPoint={} messageChannel={} channel={} channelSource={} channelImpl={} sseChannel={} "
                        + "questionId={} conversationId={} userId={} humanCode={} systemId={} "
                        + "firstEvent={} endEvent={} timingStatus={} "
                        + "controllerEntryMs={} channelStartMs={} firstResponseMs={} finishMs={} "
                        + "preChannelMs={} firstWaitMs={} lastWaitMs={} firstWaitTotalMs={} totalMs={}",
                StringUtils.defaultIfBlank(ctx.getEntryPoint(), ReplyTimingEntryPoint.UNKNOWN),
                StringUtils.defaultIfBlank(ctx.getMessageChannel(), ""),
                StringUtils.defaultIfBlank(ctx.getChannelName(), "unknown"),
                StringUtils.defaultIfBlank(ctx.getChannelSource(), "unknown"),
                StringUtils.defaultIfBlank(ctx.getChannelImpl(), "unknown"),
                sseChannel,
                ctx.getQuestionId(),
                ctx.getConversationId(),
                ctx.getUserId(),
                ctx.getHumanCode(),
                ctx.getSystemId(),
                StringUtils.defaultIfBlank(ctx.getFirstEvent(), "none"),
                endEvent,
                metrics.resolvedStatus(timingStatus),
                ctx.getControllerEntryMs(),
                ctx.isChannelStarted() ? ctx.getChannelStartMs() : 0L,
                metrics.firstResponseMs(),
                finishMs,
                metrics.preChannelMs(),
                metrics.firstWaitMs(),
                metrics.lastWaitMs(),
                metrics.firstWaitTotalMs(),
                metrics.totalMs());
    }
}
