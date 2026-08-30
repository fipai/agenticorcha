package com.nxin.chatbot.engram.service;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.engram.client.AiBrainExternalMemoryClient;
import com.nxin.chatbot.engram.client.EngramClient;
import com.nxin.chatbot.engram.config.EngramProperties;
import com.nxin.chatbot.engram.domain.AiBrainAdaptedMemory;
import com.nxin.chatbot.engram.domain.EngramPrepareResult;
import com.nxin.chatbot.engram.domain.EngramTurnContext;
import com.nxin.chatbot.engram.domain.MemorySchemaVersion;
import com.nxin.chatbot.engram.support.AiBrainRecallAdapter;
import com.nxin.chatbot.engram.support.EngramPromptInjector;
import com.nxin.chatbot.engram.support.EngramTokenSupport;
import com.nxin.chatbot.llm.enums.RoleType;
import com.nxin.chatbot.rasa.vo.Messages;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EngramMemoryOrchestratorTest {

    @Mock
    private EngramProperties properties;
    @Mock
    private EngramProperties.Recall recall;
    @Mock
    private EngramProperties.Channel channel;
    @Mock
    private EngramProperties.Commit commit;
    @Mock
    private EngramProperties.AiBrain aiBrain;
    @Mock
    private EngramClient engramClient;
    @Mock
    private AiBrainExternalMemoryClient aiBrainExternalMemoryClient;
    @Mock
    private AiBrainRecallAdapter aiBrainRecallAdapter;
    @Mock
    private EngramUserCacheService userCacheService;
    @Mock
    private EngramTokenSupport tokenSupport;
    @Mock
    private EngramPromptInjector promptInjector;
    @Mock
    private RedisCache redisCache;

    @InjectMocks
    private EngramMemoryOrchestrator orchestrator;

    @BeforeEach
    void setUp() {
        lenient().when(properties.getRecall()).thenReturn(recall);
        lenient().when(properties.getChannel()).thenReturn(channel);
        lenient().when(properties.getCommit()).thenReturn(commit);
        lenient().when(properties.getAiBrain()).thenReturn(aiBrain);
        lenient().when(aiBrain.getSourceSystemZxh2()).thenReturn("chatbot-zxh2");
        lenient().when(aiBrain.getSourceSystemOpenclaw()).thenReturn("chatbot-openclaw");
        lenient().when(properties.isAiBrainBackend()).thenReturn(false);
        lenient().when(commit.isReflect()).thenReturn(true);
        lenient().when(channel.isZxh2Enabled()).thenReturn(true);
        lenient().when(recall.isFetchSoulSnapshot()).thenReturn(true);
        lenient().when(recall.getK()).thenReturn(8);
    }

    @Test
    void prepareTurn_nonAiBrain_readsCacheOnly() throws Exception {
        when(properties.isConfigured()).thenReturn(true);
        WebhookVo vo = zxh2Webhook(null);
        JSONObject agentData = new JSONObject();

        JSONObject cachedSoul = new JSONObject();
        cachedSoul.put("narrative", "cached");
        when(userCacheService.getUserSoul("1673225")).thenReturn(cachedSoul);
        when(userCacheService.getUserMemory("1673225")).thenReturn(null);

        orchestrator.prepareTurn(vo, agentData, "fb-1");

        verify(tokenSupport).isAiBrainPath(null);
        verify(engramClient, never()).recall(anyString(), anyString(), anyInt());
        verify(promptInjector).applyToAgentData(agentData, cachedSoul, null);
    }

    @Test
    void prepareTurn_nonAiBrain_cacheMiss_doesNotInject() {
        when(properties.isConfigured()).thenReturn(true);
        WebhookVo vo = zxh2Webhook(null);
        JSONObject agentData = new JSONObject();
        when(userCacheService.getUserSoul("1673225")).thenReturn(null);
        when(userCacheService.getUserMemory("1673225")).thenReturn(null);

        orchestrator.prepareTurn(vo, agentData, "fb-1");

        verify(promptInjector, never()).applyToAgentData(any(), any(), any());
    }

    @Test
    void completeTurn_nonAiBrain_skipsWrite() throws Exception {
        WebhookVo vo = zxh2Webhook(null);

        orchestrator.completeTurn(vo, "assistant reply");

        verify(engramClient, never()).openSession(anyString(), anyString());
        verify(redisCache, never()).deleteObject(anyString());
    }

    @Test
    void completeTurn_aiBrain_callsEngramWrite() throws Exception {
        when(properties.isConfigured()).thenReturn(true);
        when(tokenSupport.isAiBrainPath(anyString())).thenReturn(true);
        when(tokenSupport.authorizationHeader("token-abc")).thenReturn("Bearer token-abc");

        WebhookVo vo = zxh2Webhook("{\"datasetToken\":\"token-abc\"}");
        EngramTurnContext ctx = new EngramTurnContext();
        ctx.setAiBrainPath(true);
        ctx.setBoId("1673225");
        ctx.setConversationId("conv-1");
        ctx.setUserMsg("hello");
        ctx.setDatasetToken("token-abc");
        when(redisCache.getCacheObject(anyString())).thenReturn(ctx);
        when(engramClient.openSession(anyString(), eq("conv-1"))).thenReturn("sid-1");
        when(engramClient.getSoul(anyString())).thenReturn(new JSONObject());
        when(engramClient.recall(anyString(), eq("hello"), anyInt())).thenReturn("refreshed memory");
        when(promptInjector.userMemoryFromInjectedText("refreshed memory")).thenReturn(new JSONObject());

        orchestrator.completeTurn(vo, "world");

        verify(engramClient).syncTurn(anyString(), eq("sid-1"), eq("hello"), eq("world"), eq(1));
        verify(engramClient).closeSession(anyString(), eq("sid-1"));
        verify(engramClient).getSoul(anyString());
        verify(engramClient).recall(anyString(), eq("hello"), anyInt());
        verify(userCacheService).saveUserSoul(eq("1673225"), any());
        verify(userCacheService).saveUserMemory(eq("1673225"), any());
    }

    @Test
    void prepareTurn_aiBrain_cacheOnly_noEngramRead() throws Exception {
        when(properties.isConfigured()).thenReturn(true);
        String msgInput = "{\"datasetToken\":\"token-abc\"}";
        when(tokenSupport.resolveDatasetToken(msgInput)).thenReturn("token-abc");
        when(tokenSupport.isAiBrainPath(msgInput)).thenReturn(true);
        when(tokenSupport.authorizationHeader("token-abc")).thenReturn("Bearer token-abc");

        WebhookVo vo = zxh2Webhook(msgInput);
        JSONObject agentData = new JSONObject();
        when(userCacheService.getUserSoul("1673225")).thenReturn(null);
        when(userCacheService.getUserMemory("1673225")).thenReturn(null);

        orchestrator.prepareTurn(vo, agentData, "fb-ai-1");

        verify(engramClient, never()).recall(anyString(), anyString(), anyInt());
        verify(engramClient, never()).getSoul(anyString());
        verify(engramClient, never()).openSession(anyString(), anyString());
        verify(redisCache).setCacheObject(eq(RedisConstants.getEngramTurnKey("fb-ai-1")), any(EngramTurnContext.class),
            eq(30L), eq(java.util.concurrent.TimeUnit.MINUTES));
        verify(promptInjector, never()).applyToAgentData(any(), any(), any());
    }

    @Test
    void prepareTurn_aiBrain_cacheHit_injectsAndSavesTurnContext() throws Exception {
        when(properties.isConfigured()).thenReturn(true);
        String msgInput = "{\"datasetToken\":\"token-abc\"}";
        when(tokenSupport.resolveDatasetToken(msgInput)).thenReturn("token-abc");
        when(tokenSupport.isAiBrainPath(msgInput)).thenReturn(true);
        when(tokenSupport.authorizationHeader("token-abc")).thenReturn("Bearer token-abc");

        WebhookVo vo = zxh2Webhook(msgInput);
        JSONObject agentData = new JSONObject();
        JSONObject cachedSoul = new JSONObject();
        cachedSoul.put("narrative", "from cache");
        when(userCacheService.getUserSoul("1673225")).thenReturn(cachedSoul);
        when(userCacheService.getUserMemory("1673225")).thenReturn(null);

        orchestrator.prepareTurn(vo, agentData, "fb-ai-2");

        verify(engramClient, never()).recall(anyString(), anyString(), anyInt());
        verify(engramClient, never()).getSoul(anyString());
        verify(promptInjector).applyToAgentData(agentData, cachedSoul, null);
        verify(redisCache).setCacheObject(eq(RedisConstants.getEngramTurnKey("fb-ai-2")), any(EngramTurnContext.class),
            eq(30L), eq(java.util.concurrent.TimeUnit.MINUTES));
    }

    @Test
    void completeTurn_aiBrainBackend_callsCommitAndRefreshCache() throws Exception {
        when(properties.isConfigured()).thenReturn(true);
        when(properties.isAiBrainBackend()).thenReturn(true);
        when(tokenSupport.isAiBrainPath(anyString())).thenReturn(true);
        when(tokenSupport.authorizationHeader("token-abc")).thenReturn("Bearer token-abc");

        WebhookVo vo = zxh2Webhook("{\"datasetToken\":\"token-abc\"}");
        vo.setConversationId("conv-ext-1");
        EngramTurnContext ctx = new EngramTurnContext();
        ctx.setAiBrainPath(true);
        ctx.setFeedbackId("fb-brain-1");
        ctx.setBoId("1673225");
        ctx.setConversationId("conv-ext-1");
        ctx.setUserMsg("hello");
        ctx.setDatasetToken("token-abc");
        when(redisCache.getCacheObject(anyString())).thenReturn(ctx);

        JSONObject commitData = new JSONObject();
        JSONObject conversation = new JSONObject();
        conversation.put("id", "brain-local-1");
        commitData.put("conversation", conversation);
        when(aiBrainExternalMemoryClient.commitTurn(anyString(), any())).thenReturn(commitData);

        JSONObject recallData = new JSONObject();
        recallData.put("conversation", conversation);
        recallData.put("recall", new JSONObject());
        when(aiBrainExternalMemoryClient.recall(anyString(), any())).thenReturn(recallData);

        JSONObject soul = new JSONObject();
        soul.put("schema_version", MemorySchemaVersion.AI_BRAIN_V1);
        JSONObject memory = new JSONObject();
        memory.put("schema_version", MemorySchemaVersion.AI_BRAIN_V1);
        when(aiBrainRecallAdapter.adapt(recallData)).thenReturn(new AiBrainAdaptedMemory(soul, memory, "brain-local-1"));

        orchestrator.completeTurn(vo, "world");

        verify(aiBrainExternalMemoryClient).commitTurn(anyString(), any());
        verify(aiBrainExternalMemoryClient).recall(anyString(), any());
        verify(engramClient, never()).openSession(anyString(), anyString());
        verify(userCacheService).saveUserSoul(eq("1673225"), eq(soul));
        verify(userCacheService).saveUserMemory(eq("1673225"), eq(memory));
    }

    @Test
    void prepareTurn_openClawChannel_readsCacheOnly() throws Exception {
        when(properties.isConfigured()).thenReturn(true);
        when(channel.isOpenclawEnabled()).thenReturn(true);
        WebhookVo vo = openClawWebhook(null);
        JSONObject agentData = new JSONObject();

        JSONObject cachedMemory = new JSONObject();
        cachedMemory.put("injected_text", "cached recall");
        when(userCacheService.getUserSoul("1673225")).thenReturn(null);
        when(userCacheService.getUserMemory("1673225")).thenReturn(cachedMemory);

        EngramPrepareResult result = orchestrator.prepareTurn(vo, agentData, "fb-oc-1");

        assertTrue(result.isInject());
        verify(engramClient, never()).recall(anyString(), anyString(), anyInt());
        verify(promptInjector).applyToAgentData(agentData, null, cachedMemory);
    }

    private static WebhookVo openClawWebhook(String msgInput) {
        WebhookVo vo = zxh2Webhook(msgInput);
        vo.setResolvedRoleType(Integer.parseInt(RoleType.OPENCLAW.getId()));
        return vo;
    }

    private static WebhookVo zxh2Webhook(String msgInput) {
        WebhookVo vo = new WebhookVo();
        vo.setBoId("1673225");
        vo.setConversationId("conv-1");
        vo.setQuestionId("q-1");
        vo.setMessageRound("round-1");
        vo.setMsgInput(msgInput);
        vo.setResolvedRoleType(Integer.parseInt(RoleType.ZXH2.getId()));
        Messages messages = new Messages();
        messages.setTitle("hello");
        vo.setMessages(messages);
        return vo;
    }
}
