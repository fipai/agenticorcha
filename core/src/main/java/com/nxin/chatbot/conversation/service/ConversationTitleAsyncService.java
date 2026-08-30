package com.nxin.chatbot.conversation.service;

import com.nxin.chatbot.channel.znt.service.ZntPushConversationService;
import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.conversation.support.ConversationTitleGenerateComponent;
import com.nxin.chatbot.conversation.dao.ChatMessageConversationDao;
import com.nxin.chatbot.conversation.domain.ChatMessageConversation;
import com.nxin.chatbot.conversation.domain.TitleGenerateTask;
import com.nxin.chatbot.sensitiveWord.service.SensitiveWordService;
import jakarta.annotation.Resource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.Optional;
import java.util.concurrent.TimeUnit;

/**
 * 会话标题异步生成与条件回填。
 * <p>独立 Bean，避免在 {@code ChatMessageServiceImpl} 内自调用导致 {@code @Async} 失效。</p>
 */
@Service
public class ConversationTitleAsyncService {

    private static final Logger log = LoggerFactory.getLogger(ConversationTitleAsyncService.class);

    private static final int TITLE_MAX_LEN = 100;
    private static final long MANUAL_MARK_TTL_SECONDS = 86400L;

    /** 任务会话 */
    private static final int CONVERSATION_TYPE_TASK = 2;
    /** 爱思 claw 推送会话 */
    private static final int CONVERSATION_TYPE_AISICLAW_PUSH = 3;

    @Resource
    @Lazy
    private ConversationTitleAsyncService self;

    @Resource
    private ConversationTitleGenerateComponent conversationTitleGenerateComponent;

    @Resource
    private ChatMessageConversationDao chatMessageConversationDao;

    @Resource
    private SensitiveWordService sensitiveWordService;

    @Resource
    private RedisCache redisCache;

    @Resource
    @Lazy
    private ChatMessageService chatMessageService;

    @Value("${conversation.title.generate.enabled:true}")
    private boolean enabled;

    @Value("${conversation.title.generate.seed-max-chars:500}")
    private int seedMaxChars;

    @Value("${conversation.title.generate.wait-row-retries:10}")
    private int waitRowRetries;

    @Value("${conversation.title.generate.wait-row-interval-ms:50}")
    private long waitRowIntervalMs;

    @Value("${skill.english.name.generate.channel.id:}")
    private String botChannelId;

    /**
     * 同步入口：校验开关后经代理异步执行回填。
     */
    public void scheduleIfNeeded(TitleGenerateTask task) {
        if (!enabled) {
            log.debug("[conversation-title] disabled, skip schedule, conversationId={}",
                    task == null ? null : task.getConversationId());
            return;
        }
        if (task == null || StringUtils.isBlank(task.getConversationId())) {
            return;
        }
        if (StringUtils.isBlank(botChannelId)) {
            log.debug("[conversation-title] channel id blank, skip schedule, conversationId={}",
                    task.getConversationId());
            return;
        }
        String seed = StringUtils.isNotBlank(task.getSeedContent())
                ? task.getSeedContent()
                : task.getProvisionalTitle();
        if (StringUtils.isBlank(seed)) {
            log.info("[conversation-title] skip schedule, blank seed, conversationId={}",
                    task.getConversationId());
            return;
        }
        if (task.isSkipLlm()) {
            log.info("[conversation-title] skip schedule, skipLlm=true, conversationId={}",
                    task.getConversationId());
            return;
        }
        log.info("[conversation-title] schedule, conversationId={}", task.getConversationId());
        self.generateAndBackfill(task);
    }

    /**
     * 用户手工改标题后写入标记，阻止异步 CAS 覆盖。
     */
    public void markTitleManual(String conversationId) {
        if (StringUtils.isBlank(conversationId)) {
            return;
        }
        redisCache.setCacheObject(
                RedisConstants.getConversationTitleManualKey(conversationId),
                "1",
                MANUAL_MARK_TTL_SECONDS,
                TimeUnit.SECONDS);
    }

    @Async("asyncServiceExecutor")
    public void generateAndBackfill(TitleGenerateTask task) {
        String conversationId = task.getConversationId();
        try {
            ChatMessageConversation row = waitForRow(conversationId);
            if (row == null) {
                log.warn("[conversation-title] wait row timeout, conversationId={}", conversationId);
                return;
            }
            String skipReason = resolveSkipReason(task, row);
            if (skipReason != null) {
                log.info("[conversation-title] skip, reason={}, conversationId={}", skipReason, conversationId);
                return;
            }

            String seed = truncateSeed(
                    StringUtils.isNotBlank(task.getSeedContent()) ? task.getSeedContent() : task.getProvisionalTitle());
            if (StringUtils.isBlank(seed)) {
                log.info("[conversation-title] skip, blank seed after truncate, conversationId={}", conversationId);
                return;
            }

            // 敏感种子不送模型
            ChatMessageConversation probe = new ChatMessageConversation();
            probe.setTitle(seed);
            probe.setUserId(task.getUserId() != null ? task.getUserId() : row.getUserId());
            probe.setHumanCode(StringUtils.isNotBlank(task.getHumanCode()) ? task.getHumanCode() : row.getHumanCode());
            if (sensitiveWordService.containsSensitiveWord(probe, probe.getHumanCode())) {
                log.info("[conversation-title] skip, sensitive seed, conversationId={}", conversationId);
                return;
            }

            Optional<String> suggested = conversationTitleGenerateComponent.suggest(seed);
            if (suggested.isEmpty()) {
                log.info("[conversation-title] model empty, keep provisional, conversationId={}", conversationId);
                return;
            }
            String newTitle = suggested.get();
            if (newTitle.length() > TITLE_MAX_LEN) {
                newTitle = newTitle.substring(0, TITLE_MAX_LEN);
            }

            // 生成结果再过敏感词
            ChatMessageConversation genProbe = new ChatMessageConversation();
            genProbe.setTitle(newTitle);
            genProbe.setUserId(probe.getUserId());
            genProbe.setHumanCode(probe.getHumanCode());
            if (sensitiveWordService.containsSensitiveWord(genProbe, genProbe.getHumanCode())) {
                log.warn("[conversation-title] generated title sensitive, keep provisional, conversationId={}",
                        conversationId);
                return;
            }

            if (redisCache.getCacheObject(RedisConstants.getConversationTitleManualKey(conversationId)) != null) {
                log.info("[conversation-title] skip CAS, manual mark, conversationId={}", conversationId);
                return;
            }

            String expected = StringUtils.isNotBlank(task.getProvisionalTitle())
                    ? task.getProvisionalTitle()
                    : row.getTitle();
            if (StringUtils.isBlank(expected)) {
                log.warn("[conversation-title] blank expected title, conversationId={}", conversationId);
                return;
            }
            if (expected.equals(newTitle)) {
                log.info("[conversation-title] same as provisional, skip update, conversationId={}", conversationId);
                return;
            }

            int affected = chatMessageConversationDao.updateTitleIfMatch(conversationId, expected, newTitle);
            if (affected > 0) {
                log.info("[conversation-title] backfill success, conversationId={}, title={}",
                        conversationId, truncateForLog(newTitle));
                row.setTitle(newTitle);
                chatMessageService.invalidateSessionListCaches(row);
            } else {
                log.warn("[conversation-title] CAS miss, conversationId={}", conversationId);
            }
        } catch (RuntimeException e) {
            log.error("[conversation-title] generateAndBackfill failed, conversationId={}", conversationId, e);
        }
    }

    private ChatMessageConversation waitForRow(String conversationId) {
        int retries = Math.max(waitRowRetries, 1);
        long interval = Math.max(waitRowIntervalMs, 1L);
        for (int i = 0; i < retries; i++) {
            ChatMessageConversation row = chatMessageConversationDao.selectByConversationId(conversationId);
            if (row != null) {
                return row;
            }
            try {
                TimeUnit.MILLISECONDS.sleep(interval);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return null;
            }
        }
        return chatMessageConversationDao.selectByConversationId(conversationId);
    }

    private String resolveSkipReason(TitleGenerateTask task, ChatMessageConversation row) {
        if (redisCache.getCacheObject(RedisConstants.getConversationTitleManualKey(row.getConversationId())) != null) {
            return "manual";
        }
        Integer type = row.getConversationType();
        if (type != null && (type == CONVERSATION_TYPE_TASK || type == CONVERSATION_TYPE_AISICLAW_PUSH)) {
            return "conversationType=" + type;
        }
        String provisional = StringUtils.isNotBlank(task.getProvisionalTitle())
                ? task.getProvisionalTitle()
                : row.getTitle();
        if (ZntPushConversationService.AISICLAW_PUSH_SESSION_TITLE.equals(provisional)
                || ZntPushConversationService.AISICLAW_PUSH_SESSION_TITLE.equals(task.getSeedContent())) {
            return "fixedTitle";
        }
        return null;
    }

    private String truncateSeed(String seed) {
        if (seed == null) {
            return null;
        }
        String text = seed.trim();
        int max = Math.max(seedMaxChars, 1);
        if (text.length() > max) {
            return text.substring(0, max);
        }
        return text;
    }

    private static String truncateForLog(String text) {
        if (text == null) {
            return null;
        }
        return text.length() <= 200 ? text : text.substring(0, 200);
    }
}
