package com.nxin.chatbot.openclaw.service;

import com.alibaba.fastjson2.JSON;
import com.ctrip.framework.apollo.Config;
import com.ctrip.framework.apollo.ConfigService;
import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.llm.openclaw.service.impl.OpenClawPendingQueueServiceImpl;
import com.nxin.chatbot.llm.openclaw.vo.OpenClawPendingItem;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.ListOperations;
import org.springframework.data.redis.core.RedisTemplate;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * pending 消费：超过 Apollo openclaw.pending.expire-minutes（默认 10 分钟）的条目丢弃，不进入 handler。
 */
@ExtendWith(MockitoExtension.class)
class OpenClawPendingQueueServiceTest {

    private static final String EXPIRE_MINUTES_KEY = "openclaw.pending.expire-minutes";

    @Mock
    private RedisCache redisCache;

    @Mock
    private RedisTemplate<String, String> redisTemplate;

    @Mock
    private ListOperations<String, String> listOps;

    @Mock
    private Config apolloConfig;

    @InjectMocks
    private OpenClawPendingQueueServiceImpl pendingQueueService;

    @BeforeEach
    void wireRedis() {
        redisCache.redisTemplate = redisTemplate;
        when(redisTemplate.opsForList()).thenReturn(listOps);
    }

    @Test
    void consumeSequential_drops_expired_item_and_does_not_invoke_handler() {
        String userDomainKey = "164#90001";
        String key = RedisConstants.getOpenClawPendingKey(userDomainKey);

        OpenClawPendingItem old = new OpenClawPendingItem();
        old.setQuestionId("q-expired");
        old.setEnqueueTime(System.currentTimeMillis() - 11L * 60L * 1000L);
        String expiredJson = JSON.toJSONString(old);

        AtomicInteger handled = new AtomicInteger();
        Consumer<OpenClawPendingItem> handler = item -> handled.incrementAndGet();

        try (MockedStatic<ConfigService> apollo = mockStatic(ConfigService.class)) {
            apollo.when(ConfigService::getAppConfig).thenReturn(apolloConfig);
            when(apolloConfig.getLongProperty(eq(EXPIRE_MINUTES_KEY), anyLong())).thenReturn(10L);

            when(listOps.leftPop(key)).thenReturn(expiredJson, (String) null);

            pendingQueueService.consumeSequential(userDomainKey, handler);
        }

        assertEquals(0, handled.get());
    }

    @Test
    void consumeSequential_invokes_handler_for_non_expired_item() {
        String userDomainKey = "164#90002";
        String key = RedisConstants.getOpenClawPendingKey(userDomainKey);

        OpenClawPendingItem fresh = new OpenClawPendingItem();
        fresh.setQuestionId("q-ok");
        fresh.setEnqueueTime(System.currentTimeMillis() - 5L * 60L * 1000L);
        String json = JSON.toJSONString(fresh);

        AtomicInteger handled = new AtomicInteger();
        Consumer<OpenClawPendingItem> handler = item -> {
            handled.incrementAndGet();
            assertEquals("q-ok", item.getQuestionId());
        };

        try (MockedStatic<ConfigService> apollo = mockStatic(ConfigService.class)) {
            apollo.when(ConfigService::getAppConfig).thenReturn(apolloConfig);
            when(apolloConfig.getLongProperty(eq(EXPIRE_MINUTES_KEY), anyLong())).thenReturn(10L);

            when(listOps.leftPop(key)).thenReturn(json, (String) null);

            pendingQueueService.consumeSequential(userDomainKey, handler);
        }

        assertEquals(1, handled.get());
        verify(listOps).leftPop(key);
    }
}
