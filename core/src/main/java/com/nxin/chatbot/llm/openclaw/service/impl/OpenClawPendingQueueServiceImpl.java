package com.nxin.chatbot.llm.openclaw.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.ctrip.framework.apollo.ConfigService;
import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.llm.openclaw.service.OpenClawPendingQueueService;
import com.nxin.chatbot.llm.openclaw.vo.OpenClawPendingItem;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.ListOperations;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

@Service
@Slf4j
public class OpenClawPendingQueueServiceImpl implements OpenClawPendingQueueService {
    private static final String EXPIRE_MINUTES_KEY = "openclaw.pending.expire-minutes";
    private static final String REDIS_TTL_MINUTES_KEY = "openclaw.pending.redis-ttl-minutes";

    @Resource
    private RedisCache redisCache;

    @Override
    public void enqueue(String userDomainKey, String gatewayUserId, WebhookVo webhookVo, DigitalHuman digitalHuman, BotChannel botChannel) {
        String key = RedisConstants.getOpenClawPendingKey(userDomainKey);
        OpenClawPendingItem item = new OpenClawPendingItem();
        item.setQuestionId(webhookVo.getQuestionId());
        item.setConversationId(webhookVo.getConversationId());
        item.setGatewayUserId(gatewayUserId);
        item.setPayload(webhookVo.getMessages() == null ? null : webhookVo.getMessages().getTitle());
        item.setEnqueueTime(System.currentTimeMillis());
        item.setWebhookVo(JSON.toJSONString(webhookVo));
        item.setDigitalHuman(JSON.toJSONString(digitalHuman));
        item.setBotChannel(JSON.toJSONString(botChannel));
        item.setSseEmitterId(webhookVo.getSender());
        @SuppressWarnings("unchecked")
        ListOperations<String, String> listOps = (ListOperations<String, String>) redisCache.redisTemplate.opsForList();
        listOps.rightPush(key, JSON.toJSONString(item));
        long ttlMinutes = ConfigService.getAppConfig().getLongProperty(REDIS_TTL_MINUTES_KEY, 30L);
        redisCache.expire(key, ttlMinutes, TimeUnit.MINUTES);
        Long size = listOps.size(key);
        log.info("[openclaw] pending入队: key={}, questionId={}, gatewayUserId={}, pendingSize={}", key, webhookVo.getQuestionId(), gatewayUserId, size);
    }

    @Override
    public void consumeSequential(String userDomainKey, Consumer<OpenClawPendingItem> handler) {
        String key = RedisConstants.getOpenClawPendingKey(userDomainKey);
        long expireMinutes = ConfigService.getAppConfig().getLongProperty(EXPIRE_MINUTES_KEY, 10L);
        List<OpenClawPendingItem> validItems = new ArrayList<>();
        @SuppressWarnings("unchecked")
        ListOperations<String, String> listOps = (ListOperations<String, String>) redisCache.redisTemplate.opsForList();
        while (true) {
            String raw = listOps.leftPop(key);
            if (raw == null) {
                break;
            }
            OpenClawPendingItem item = JSONObject.parseObject(raw, OpenClawPendingItem.class);
            long waitMs = System.currentTimeMillis() - (item.getEnqueueTime() == null ? 0L : item.getEnqueueTime());
            if (waitMs > TimeUnit.MINUTES.toMillis(expireMinutes)) {
                log.warn("[openclaw] pending过期丢弃: questionId={}, gatewayUserId={}, waitMs={}", item.getQuestionId(), item.getGatewayUserId(), waitMs);
                continue;
            }
            validItems.add(item);
        }
        for (OpenClawPendingItem item : validItems) {
            handler.accept(item);
        }
    }

    @Override
    public Integer resolveSystemIdFromPending(String userDomainKey) {
        String key = RedisConstants.getOpenClawPendingKey(userDomainKey);
        @SuppressWarnings("unchecked")
        ListOperations<String, String> listOps = (ListOperations<String, String>) redisCache.redisTemplate.opsForList();
        List<String> list = listOps.range(key, 0, 0);
        if (list == null || list.isEmpty() || list.get(0) == null) {
            return null;
        }
        try {
            OpenClawPendingItem item = JSONObject.parseObject(list.get(0), OpenClawPendingItem.class);
            if (item == null || item.getWebhookVo() == null) {
                return null;
            }
            WebhookVo webhookVo = JSONObject.parseObject(item.getWebhookVo(), WebhookVo.class);
            if (webhookVo == null || webhookVo.getSystemId() == null || webhookVo.getSystemId().isBlank()) {
                return null;
            }
            return Integer.parseInt(webhookVo.getSystemId());
        } catch (RuntimeException e) {
            log.warn("[openclaw] 从pending解析systemId失败: userDomainKey={}, msg={}", userDomainKey, e.getMessage());
            return null;
        }
    }
}
