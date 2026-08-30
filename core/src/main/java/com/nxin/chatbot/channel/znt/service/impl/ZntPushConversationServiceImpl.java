package com.nxin.chatbot.channel.znt.service.impl;

import com.nxin.chatbot.channel.znt.service.ZntPushConversationService;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.common.utils.uuid.IdUtils;
import com.nxin.chatbot.conversation.dao.ChatMessageConversationDao;
import com.nxin.chatbot.conversation.domain.ChatMessageConversation;
import com.nxin.chatbot.conversation.enums.ConversationType;
import com.nxin.chatbot.conversation.service.ChatMessageService;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Date;
import java.util.concurrent.TimeUnit;

@Service
@Slf4j
public class ZntPushConversationServiceImpl implements ZntPushConversationService {

    private static final String SESSION_CACHE_PREFIX = "chatbot:znt:push:session:";
    private static final long SESSION_CACHE_TTL_DAYS = 90L;

    @Resource
    private ChatMessageConversationDao chatMessageConversationDao;
    @Resource
    private ChatMessageService chatMessageService;
    @Resource
    private RedisCache redisCache;

    @Override
    public String resolveOrCreatePushConversationId(Long userId, DigitalHuman human) {
        if (userId == null || human == null || StringUtils.isEmpty(human.getCode())) {
            throw new IllegalArgumentException("userId and digital human code are required");
        }
        String humanCode = human.getCode().trim();
        String cacheKey = SESSION_CACHE_PREFIX + humanCode + ":" + userId;
        String cached = redisCache.getCacheObject(cacheKey);
        if (StringUtils.isNotEmpty(cached)) {
            ChatMessageConversation exist = chatMessageConversationDao.selectByConversationId(cached);
            if (exist != null) {
                return cached;
            }
            redisCache.deleteObject(cacheKey);
        }

        String lockKey = cacheKey + ":lock";
        synchronized (lockKey.intern()) {
            cached = redisCache.getCacheObject(cacheKey);
            if (StringUtils.isNotEmpty(cached)) {
                return cached;
            }
            ChatMessageConversation found = chatMessageConversationDao.selectAisiclawPushConversation(
                    userId,
                    humanCode,
                    ConversationType.AISICLAW_PUSH.getCode()
            );
            if (found != null && StringUtils.isNotEmpty(found.getConversationId())) {
                redisCache.setCacheObject(cacheKey, found.getConversationId(), SESSION_CACHE_TTL_DAYS, TimeUnit.DAYS);
                return found.getConversationId();
            }
            String conversationId = IdUtils.fastSimpleUUID();
            ChatMessageConversation con = buildNewPushConversation(conversationId, userId, human);
            chatMessageService.asyncSaveConversation(con);
            redisCache.setCacheObject(cacheKey, conversationId, SESSION_CACHE_TTL_DAYS, TimeUnit.DAYS);
            log.info("[znt-push] created aisiclaw push session conversationId={}, userId={}, humanCode={}",
                    conversationId, userId, humanCode);
            return conversationId;
        }
    }

    @Override
    public void markPushDelivered(String conversationId) {
        if (StringUtils.isEmpty(conversationId)) {
            return;
        }
        chatMessageService.updateConversationStatsAfterAsyncReply(conversationId);
    }

    @Override
    public void recordPushInSession(String conversationId, Long userId, DigitalHuman human, String markdownText) {
        if (StringUtils.isEmpty(conversationId) || userId == null || human == null) {
            return;
        }
        chatMessageService.appendAisiclawPushMessage(
                conversationId,
                userId,
                human.getCode(),
                human.getRoleType() != null ? human.getRoleType().intValue() : 0,
                1,
                markdownText
        );
    }

    private static ChatMessageConversation buildNewPushConversation(String conversationId, Long userId, DigitalHuman human) {
        Date now = new Date();
        ChatMessageConversation con = new ChatMessageConversation();
        con.setConversationId(conversationId);
        con.setUserId(userId);
        con.setHumanCode(human.getCode());
        con.setTitle(AISICLAW_PUSH_SESSION_TITLE);
        con.setRoleType(human.getRoleType() != null ? human.getRoleType().intValue() : 0);
        con.setConversationType(ConversationType.AISICLAW_PUSH.getCode());
        con.setExId("0");
        con.setGroupId(0L);
        con.setIsPinned(0);
        con.setSystemId(1);
        con.setStatus(true);
        con.setUnreadCount(0);
        con.setLastReadQuestionId("");
        con.setMessageTotal(0);
        con.setUserMessageCount(0);
        con.setHumanMessageCount(0);
        con.setCreateTime(now);
        con.setUpdateTime(now);
        return con;
    }
}
