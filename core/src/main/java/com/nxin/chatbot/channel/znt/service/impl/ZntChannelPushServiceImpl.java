package com.nxin.chatbot.channel.znt.service.impl;

import com.nxin.chatbot.channel.znt.config.ZntChannelProperties;
import com.nxin.chatbot.channel.znt.domain.ZntProactivePushRequest;
import com.nxin.chatbot.channel.znt.domain.ZntProactivePushResult;
import com.nxin.chatbot.channel.znt.service.ZntChannelPushService;
import com.nxin.chatbot.channel.znt.service.ZntPushConversationService;
import com.nxin.chatbot.channel.znt.support.ZntPushCallbackBuilder;
import com.nxin.chatbot.common.properties.ZntServiceProperties;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.service.DigitalHumanService;
import com.nxin.chatbot.llm.domain.ReplyData;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.concurrent.TimeUnit;

@Service
@Slf4j
public class ZntChannelPushServiceImpl implements ZntChannelPushService {

    private static final String DEDUPE_KEY_PREFIX = "chatbot:znt:push:dedupe:";

    @Resource
    private ZntChannelProperties zntChannelProperties;
    @Resource
    private DigitalHumanService digitalHumanService;
    @Resource
    private ZntServiceProperties zntServiceProperties;
    @Resource
    private ZntPushConversationService zntPushConversationService;
    @Resource
    private RedisCache redisCache;

    @Override
    public ZntProactivePushResult pushProactive(ZntProactivePushRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("request is required");
        }
        if (StringUtils.isEmpty(request.getReceiverUserId())) {
            throw new IllegalArgumentException("receiverUserId is required");
        }
        String humanCode = resolveHumanCode(request.getHumanCode());
        DigitalHuman human = digitalHumanService.getPortalDigitalHumanByCode(humanCode);
        if (human == null || human.getAccountId() == null) {
            log.warn("[znt-push] human-code/account mismatch, humanCode={}", humanCode);
            throw new IllegalStateException("digital human has no bound official account");
        }
        Long accountId = human.getAccountId();
        String receiverUserId = request.getReceiverUserId().trim();
        Long userId = parseUserId(receiverUserId);
        String pushKey = humanCode + ":" + receiverUserId;

        log.info("openclaw推送---->content={}", request.getContent());
        if (trySkipDedupe(request, humanCode, receiverUserId)) {
            log.info("[znt-push] dedupe skip pushKey={}, dedupeKey={}", pushKey, request.getDedupeKey());
            return ZntProactivePushResult.builder()
                    .pushKey(pushKey)
                    .humanCode(humanCode)
                    .accountId(accountId)
                    .receiverUserId(receiverUserId)
                    .dedupeSkipped(true)
                    .build();
        }

        String title = StringUtils.isEmpty(request.getTitle()) ? "通知" : request.getTitle().trim();
        String content = request.getContent() == null ? "" : request.getContent();
        String conversationId = zntPushConversationService.resolveOrCreatePushConversationId(userId, human);
        ReplyData callback = ZntPushCallbackBuilder.buildPushReply(human, userId, conversationId, title, content);
        zntServiceProperties.sendChatCallbackV2(callback);
        zntPushConversationService.recordPushInSession(conversationId, userId, human, callback.getText());

        log.info("[znt-push] ok pushKey={}, humanCode={}, accountId={}, receiverUserId={}, conversationId={}",
                pushKey, humanCode, accountId, receiverUserId, conversationId);
        return ZntProactivePushResult.builder()
                .pushKey(pushKey)
                .humanCode(humanCode)
                .accountId(accountId)
                .receiverUserId(receiverUserId)
                .conversationId(conversationId)
                .dedupeSkipped(false)
                .build();
    }

    private static Long parseUserId(String receiverUserId) {
        try {
            return Long.parseLong(receiverUserId.trim());
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("receiverUserId must be numeric boId");
        }
    }

    String resolveHumanCode(String requestHumanCode) {
        if (StringUtils.isNotEmpty(requestHumanCode)) {
            return requestHumanCode.trim();
        }
        String configured = zntChannelProperties.getAisiclaw().getHumanCode();
        if (StringUtils.isEmpty(configured)) {
            throw new IllegalArgumentException("humanCode is required when znt.channel.aisiclaw.human-code is not configured");
        }
        return configured.trim();
    }

    private boolean trySkipDedupe(ZntProactivePushRequest request, String humanCode, String receiverUserId) {
        String dedupeKey = request.getDedupeKey();
        if (StringUtils.isEmpty(dedupeKey)) {
            return false;
        }
        String redisKey = DEDUPE_KEY_PREFIX + dedupeKey.trim();
        if (redisCache.getCacheObject(redisKey) != null) {
            return true;
        }
        long ttl = zntChannelProperties.getPushDedupeTtlSeconds();
        if (ttl <= 0) {
            ttl = 86400L;
        }
        redisCache.setCacheObject(redisKey, humanCode + ":" + receiverUserId, ttl, TimeUnit.SECONDS);
        return false;
    }
}
