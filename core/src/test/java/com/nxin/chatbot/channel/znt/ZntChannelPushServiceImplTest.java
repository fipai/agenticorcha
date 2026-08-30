package com.nxin.chatbot.channel.znt;

import com.nxin.chatbot.channel.znt.config.ZntChannelProperties;
import com.nxin.chatbot.channel.znt.domain.ZntProactivePushRequest;
import com.nxin.chatbot.channel.znt.service.ZntPushConversationService;
import com.nxin.chatbot.channel.znt.service.impl.ZntChannelPushServiceImpl;
import com.nxin.chatbot.common.properties.ZntServiceProperties;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.service.DigitalHumanService;
import com.nxin.chatbot.llm.domain.ReplyData;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ZntChannelPushServiceImplTest {

    @Mock
    private ZntChannelProperties zntChannelProperties;
    @Mock
    private DigitalHumanService digitalHumanService;
    @Mock
    private ZntServiceProperties zntServiceProperties;
    @Mock
    private ZntPushConversationService zntPushConversationService;
    @Mock
    private RedisCache redisCache;
    @InjectMocks
    private ZntChannelPushServiceImpl service;

    @BeforeEach
    void setUp() {
        ZntChannelProperties.Aisiclaw aisiclaw = new ZntChannelProperties.Aisiclaw();
        aisiclaw.setHumanCode("dh-test");
        when(zntChannelProperties.getAisiclaw()).thenReturn(aisiclaw);
        when(zntChannelProperties.getPushDedupeTtlSeconds()).thenReturn(86400L);
    }

    private DigitalHuman boundHuman() {
        DigitalHuman human = new DigitalHuman();
        human.setCode("dh-test");
        human.setAccountId(739L);
        human.setJid("2172541244122230");
        human.setRoleType((byte) 6);
        return human;
    }

    @Test
    void pushProactive_prefersRequestHumanCode() {
        ZntProactivePushRequest request = new ZntProactivePushRequest();
        request.setReceiverUserId("1787161");
        request.setHumanCode("dh-req");
        request.setTitle("t");
        request.setContent("<p>x</p>");

        DigitalHuman human = boundHuman();
        human.setCode("dh-req");
        when(digitalHumanService.getPortalDigitalHumanByCode("dh-req")).thenReturn(human);
        when(zntPushConversationService.resolveOrCreatePushConversationId(1787161L, human)).thenReturn("conv-1");

        var result = service.pushProactive(request);
        assertEquals("dh-req", result.getHumanCode());
        assertEquals("conv-1", result.getConversationId());
        verify(digitalHumanService).getPortalDigitalHumanByCode("dh-req");
    }

    @Test
    void pushProactive_rejectsWhenNoAccountId() {
        ZntProactivePushRequest request = new ZntProactivePushRequest();
        request.setReceiverUserId("1787161");
        request.setHumanCode("dh-test");
        request.setTitle("t");
        request.setContent("<p>x</p>");

        DigitalHuman human = new DigitalHuman();
        human.setCode("dh-test");
        human.setAccountId(null);
        when(digitalHumanService.getPortalDigitalHumanByCode("dh-test")).thenReturn(human);

        assertThrows(IllegalStateException.class, () -> service.pushProactive(request));
        verify(zntServiceProperties, never()).sendChatCallbackV2(any());
    }

    @Test
    void pushProactive_sendsCallbackV2WhenBound() {
        ZntProactivePushRequest request = new ZntProactivePushRequest();
        request.setReceiverUserId("1787161");
        request.setHumanCode("dh-test");
        request.setTitle("t");
        request.setContent("<p>x</p>");

        DigitalHuman human = boundHuman();
        when(digitalHumanService.getPortalDigitalHumanByCode("dh-test")).thenReturn(human);
        when(zntPushConversationService.resolveOrCreatePushConversationId(1787161L, human)).thenReturn("conv-1");

        var result = service.pushProactive(request);
        assertEquals(739L, result.getAccountId());
        assertEquals("conv-1", result.getConversationId());

        ArgumentCaptor<ReplyData> captor = ArgumentCaptor.forClass(ReplyData.class);
        verify(zntServiceProperties).sendChatCallbackV2(captor.capture());
        ReplyData callback = captor.getValue();
        assertEquals("reply", callback.getType());
        assertEquals(1787161L, callback.getUserId());
        assertEquals("739", callback.getAccountId());
        assertEquals("2172541244122230", callback.getAccountJid());
        assertEquals("conv-1", callback.getCustoms().getString("replyId"));
        assertEquals("dh-test", callback.getCustoms().getString("humanCode"));
        assertEquals("2", callback.getCustoms().getString("sseChannel"));
        verify(zntPushConversationService).recordPushInSession(eq("conv-1"), eq(1787161L), eq(human), eq("**t**\n\nx"));
    }

    @Test
    void pushProactive_skipsWhenDedupeKeySeen() {
        ZntProactivePushRequest request = new ZntProactivePushRequest();
        request.setReceiverUserId("1787161");
        request.setHumanCode("dh-test");
        request.setTitle("t");
        request.setContent("<p>x</p>");
        request.setDedupeKey("biz-1");

        DigitalHuman human = boundHuman();
        when(digitalHumanService.getPortalDigitalHumanByCode("dh-test")).thenReturn(human);
        when(redisCache.getCacheObject("chatbot:znt:push:dedupe:biz-1")).thenReturn("dh-test:1787161");

        var result = service.pushProactive(request);
        assertEquals(true, result.isDedupeSkipped());
        verify(zntServiceProperties, never()).sendChatCallbackV2(any());
        verify(zntPushConversationService, never()).resolveOrCreatePushConversationId(any(), any());
    }
}
