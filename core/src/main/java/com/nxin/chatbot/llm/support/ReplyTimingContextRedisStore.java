package com.nxin.chatbot.llm.support;

import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.common.utils.StringUtils;
import jakarta.annotation.Resource;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 问答耗时上下文 Redis 存储：多实例共享，ZSet 索引待超时扫描。
 */
@Component
public class ReplyTimingContextRedisStore {

    private static final long TTL_BUFFER_MS = 600_000L;

    @Resource
    private RedisCache redisCache;

    @Value("${chatbot.reply-timing.timeout-ms:1800000}")
    private long timeoutMs;

    public ReplyTimingContext get(String questionId) {
        if (!isValidQuestionId(questionId)) {
            return null;
        }
        ReplyTimingContextSnapshot snap = redisCache.getCacheObject(contextKey(questionId));
        return snap == null ? null : snap.toContext();
    }

    public void save(ReplyTimingContext ctx) {
        if (ctx == null || !isValidQuestionId(ctx.getQuestionId()) || ctx.isFinished()) {
            return;
        }
        long pendingScore = resolvePendingScore(ctx);
        redisCache.setCacheObject(contextKey(ctx.getQuestionId()), ReplyTimingContextSnapshot.from(ctx),
                ttlMs(), TimeUnit.MILLISECONDS);
        redisCache.redisTemplate.opsForZSet().add(RedisConstants.REPLY_TIMING_PENDING, ctx.getQuestionId(), pendingScore);
    }

    public void remove(String questionId) {
        if (!isValidQuestionId(questionId)) {
            return;
        }
        redisCache.deleteObject(contextKey(questionId));
        redisCache.redisTemplate.opsForZSet().remove(RedisConstants.REPLY_TIMING_PENDING, questionId);
        markTerminal(questionId);
    }

    /**
     * 是否已进入终态（FINISH/超时/中断），用于忽略重复出站事件。
     */
    public boolean isTerminal(String questionId) {
        if (!isValidQuestionId(questionId)) {
            return false;
        }
        return redisCache.getCacheObject(terminalKey(questionId)) != null;
    }

    private void markTerminal(String questionId) {
        redisCache.setCacheObject(terminalKey(questionId), "1", ttlMs(), TimeUnit.MILLISECONDS);
    }

    /**
     * 列出 ingress 时间早于 deadlineMs 的 questionId（供超时 Job 扫描）。
     */
    public List<String> listExpiredQuestionIds(long deadlineMs) {
        Set<Object> members = redisCache.redisTemplate.opsForZSet()
                .rangeByScore(RedisConstants.REPLY_TIMING_PENDING, 0, deadlineMs);
        if (members == null || members.isEmpty()) {
            return Collections.emptyList();
        }
        List<String> ids = new ArrayList<>(members.size());
        for (Object member : members) {
            if (member != null) {
                ids.add(String.valueOf(member));
            }
        }
        return ids;
    }

    /**
     * 尝试获取 FINISH/超时落库互斥锁，避免多实例重复落库。
     */
    public boolean tryAcquireFinishLock(String questionId) {
        if (!isValidQuestionId(questionId)) {
            return false;
        }
        return redisCache.setCacheObjectIfAbsent(finishLockKey(questionId), "1", 60, TimeUnit.SECONDS);
    }

    public void releaseFinishLock(String questionId) {
        if (isValidQuestionId(questionId)) {
            redisCache.deleteObject(finishLockKey(questionId));
        }
    }

    private long ttlMs() {
        return timeoutMs + TTL_BUFFER_MS;
    }

    private static long resolvePendingScore(ReplyTimingContext ctx) {
        if (ctx.getControllerEntryMs() > 0L) {
            return ctx.getControllerEntryMs();
        }
        if (ctx.isChannelStarted() && ctx.getChannelStartMs() > 0L) {
            return ctx.getChannelStartMs();
        }
        return System.currentTimeMillis();
    }

    private static String contextKey(String questionId) {
        return RedisConstants.getReplyTimingContextKey(questionId);
    }

    private static String finishLockKey(String questionId) {
        return RedisConstants.getReplyTimingFinishLockKey(questionId);
    }

    private static String terminalKey(String questionId) {
        return RedisConstants.getReplyTimingTerminalKey(questionId);
    }

    private static boolean isValidQuestionId(String questionId) {
        return StringUtils.isNotBlank(questionId) && !"-1".equals(questionId.trim());
    }
}
