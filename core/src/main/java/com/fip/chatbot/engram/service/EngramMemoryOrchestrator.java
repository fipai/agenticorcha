package com.nxin.chatbot.engram.service;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.engram.client.AiBrainExternalMemoryClient;
import com.nxin.chatbot.engram.client.EngramClient;
import com.nxin.chatbot.engram.config.EngramProperties;
import com.nxin.chatbot.engram.domain.AiBrainAdaptedMemory;
import com.nxin.chatbot.engram.domain.EngramPrepareResult;
import com.nxin.chatbot.engram.domain.EngramTurnContext;
import com.nxin.chatbot.engram.domain.MemorySchemaVersion;
import com.nxin.chatbot.engram.support.AiBrainRecallAdapter;
import com.nxin.chatbot.engram.support.EngramFeedbackIdSupport;
import com.nxin.chatbot.engram.support.EngramPromptInjector;
import com.nxin.chatbot.engram.support.EngramTokenSupport;
import com.nxin.chatbot.llm.enums.RoleType;
import com.nxin.chatbot.rasa.vo.Messages;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.concurrent.TimeUnit;

/**
 * Soul/Memory 读（prepareTurn）/ 写（completeTurn）编排；后端可配置 Engram 或 AI Brain External。
 */
@Slf4j
@Service
public class EngramMemoryOrchestrator {

    private static final int TURN_CONTEXT_TTL_MINUTES = 30;

    @Resource
    private EngramProperties properties;
    @Resource
    private EngramClient engramClient;
    @Resource
    private AiBrainExternalMemoryClient aiBrainExternalMemoryClient;
    @Resource
    private AiBrainRecallAdapter aiBrainRecallAdapter;
    @Resource
    private EngramUserCacheService userCacheService;
    @Resource
    private EngramTokenSupport tokenSupport;
    @Resource
    private EngramPromptInjector promptInjector;
    @Resource
    private RedisCache redisCache;

    public EngramPrepareResult prepareTurn(WebhookVo webhookVo, JSONObject agentData, String feedbackId) {
        if (!shouldHandleChannel(webhookVo)) {
            return EngramPrepareResult.none();
        }
        if (!properties.isConfigured()) {
            return EngramPrepareResult.none();
        }
        String boId = webhookVo.getBoId();
        if (StringUtils.isEmpty(boId)) {
            return EngramPrepareResult.none();
        }
        String userMsg = resolveUserMessage(webhookVo);
        EngramPrepareResult result = prepareCacheOnlyTurn(agentData, boId);

        if (tokenSupport.isAiBrainPath(webhookVo.getMsgInput())) {
            String datasetToken = tokenSupport.resolveDatasetToken(webhookVo.getMsgInput());
            if (tokenSupport.authorizationHeader(datasetToken) != null) {
                log.info("[engram] prepareTurn cache-only backend={} boId={} feedbackId={} conversationId={} inject={}",
                    backendLabel(), boId, feedbackId, webhookVo.getConversationId(), result.isInject());
                String brainConversationId = loadBrainConversationId(boId, webhookVo.getConversationId());
                saveTurnContext(feedbackId, boId, webhookVo.getConversationId(), userMsg, datasetToken,
                    brainConversationId);
            }
        } else {
            log.debug("[engram] prepareTurn cache-only backend={} boId={} feedbackId={} inject={}",
                backendLabel(), boId, feedbackId, result.isInject());
        }
        return result;
    }

    @Async("asyncServiceExecutor")
    public void completeTurn(WebhookVo webhookVo, String assistantReply) {
        if (!shouldHandleChannel(webhookVo) || !properties.isConfigured()) {
            return;
        }
        if (!tokenSupport.isAiBrainPath(webhookVo.getMsgInput())) {
            return;
        }
        String feedbackId = EngramFeedbackIdSupport.resolveFeedbackId(webhookVo);
        if (StringUtils.isEmpty(feedbackId)) {
            return;
        }
        EngramTurnContext ctx = redisCache.getCacheObject(RedisConstants.getEngramTurnKey(feedbackId));
        if (ctx == null || !ctx.isAiBrainPath()) {
            return;
        }
        String authorization = tokenSupport.authorizationHeader(ctx.getDatasetToken());
        if (authorization == null) {
            return;
        }
        String assistantMsg = assistantReply == null ? "" : assistantReply;
        String userMsg = ctx.getUserMsg() == null ? "" : ctx.getUserMsg();
        long start = System.currentTimeMillis();
        log.info("[engram] completeTurn start backend={} feedbackId={} boId={} conversationId={} userMsgLen={} assistantLen={}",
            backendLabel(), feedbackId, ctx.getBoId(), ctx.getConversationId(), userMsg.length(), assistantMsg.length());
        try {
            if (properties.isAiBrainBackend()) {
                completeTurnAiBrain(webhookVo, ctx, authorization, userMsg, assistantMsg, feedbackId);
            } else {
                completeTurnEngram(ctx, authorization, userMsg, assistantMsg, feedbackId);
            }
            log.info("[engram] completeTurn ok backend={} elapsedMs={} boId={} feedbackId={} assistantLen={}",
                backendLabel(), System.currentTimeMillis() - start, ctx.getBoId(), feedbackId, assistantMsg.length());
        } catch (Exception ex) {
            log.warn("[engram] completeTurn failed backend={} elapsedMs={} feedbackId={} msg={}",
                backendLabel(), System.currentTimeMillis() - start, feedbackId, ex.getMessage());
        } finally {
            redisCache.deleteObject(RedisConstants.getEngramTurnKey(feedbackId));
        }
    }

    private void completeTurnEngram(EngramTurnContext ctx, String authorization, String userMsg,
        String assistantMsg, String feedbackId) throws Exception {
        log.info("[engram] completeTurn engram baseUrl={} sessionsUrl={}",
            properties.normalizedBaseUrl(), properties.apiUrl("/v1/sessions"));
        String sessionId = engramClient.openSession(authorization, ctx.getConversationId());
        if (StringUtils.isEmpty(sessionId)) {
            log.warn("[engram] completeTurn openSession empty sessionId, feedbackId={}", feedbackId);
            return;
        }
        engramClient.syncTurn(authorization, sessionId, userMsg, assistantMsg, 1);
        engramClient.closeSession(authorization, sessionId);
        refreshUserCacheAfterWriteEngram(ctx.getBoId(), authorization, userMsg);
    }

    private void completeTurnAiBrain(WebhookVo webhookVo, EngramTurnContext ctx, String authorization,
        String userMsg, String assistantMsg, String feedbackId) throws Exception {
        String messageId = StringUtils.isNotEmpty(ctx.getFeedbackId()) ? ctx.getFeedbackId() : feedbackId;
        JSONObject commitBody = buildCommitBody(webhookVo, ctx, messageId, userMsg, assistantMsg);
        log.info("[engram] completeTurn ai-brain commit url={}",
            properties.aiBrainApiUrl("/brain/external/turns/commit"));
        JSONObject commitData = aiBrainExternalMemoryClient.commitTurn(authorization, commitBody);
        if (commitData == null) {
            log.warn("[engram] completeTurn ai-brain commit empty data feedbackId={}", feedbackId);
            return;
        }
        persistBrainConversationId(ctx.getBoId(), ctx.getConversationId(), commitData.getJSONObject("conversation"));
        refreshUserCacheAfterWriteAiBrain(webhookVo, ctx, authorization, userMsg);
    }

    private EngramPrepareResult prepareCacheOnlyTurn(JSONObject agentData, String boId) {
        JSONObject cachedSoul = userCacheService.getUserSoul(boId);
        JSONObject cachedMemory = userCacheService.getUserMemory(boId);
        if (!hasInjectContent(cachedSoul, cachedMemory)) {
            return EngramPrepareResult.none();
        }
        promptInjector.applyToAgentData(agentData, cachedSoul, cachedMemory);
        return EngramPrepareResult.of(cachedSoul, cachedMemory);
    }

    private static boolean hasInjectContent(JSONObject cachedSoul, JSONObject cachedMemory) {
        return (cachedSoul != null && !cachedSoul.isEmpty()) || (cachedMemory != null && !cachedMemory.isEmpty());
    }

    private void saveTurnContext(String feedbackId, String boId, String conversationId,
        String userMsg, String datasetToken, String brainConversationId) {
        if (StringUtils.isEmpty(feedbackId)) {
            return;
        }
        EngramTurnContext ctx = new EngramTurnContext();
        ctx.setFeedbackId(feedbackId);
        ctx.setBoId(boId);
        ctx.setConversationId(conversationId);
        ctx.setUserMsg(userMsg);
        ctx.setDatasetToken(datasetToken);
        ctx.setBrainConversationId(brainConversationId);
        ctx.setAiBrainPath(true);
        redisCache.setCacheObject(RedisConstants.getEngramTurnKey(feedbackId), ctx,
            TURN_CONTEXT_TTL_MINUTES, TimeUnit.MINUTES);
    }

    private void refreshUserCacheAfterWriteEngram(String boId, String authorization, String userMsg) {
        try {
            if (properties.getRecall().isFetchSoulSnapshot()) {
                JSONObject soul = normalizeEngramSoul(engramClient.getSoul(authorization));
                soul.put("schema_version", MemorySchemaVersion.ENGRAM_V1);
                userCacheService.saveUserSoul(boId, soul);
            }
            String injectedText = "";
            if (StringUtils.isNotEmpty(userMsg)) {
                injectedText = engramClient.recall(authorization, userMsg, properties.getRecall().getK());
                if (injectedText == null) {
                    injectedText = "";
                }
            }
            JSONObject memory = promptInjector.userMemoryFromInjectedText(injectedText);
            memory.put("schema_version", MemorySchemaVersion.ENGRAM_V1);
            userCacheService.saveUserMemory(boId, memory);
        } catch (Exception ex) {
            log.warn("[engram] refreshUserCache engram failed boId={} msg={}", boId, ex.getMessage());
        }
    }

    private void refreshUserCacheAfterWriteAiBrain(WebhookVo webhookVo, EngramTurnContext ctx,
        String authorization, String userMsg) {
        try {
            JSONObject recallBody = buildRecallBody(webhookVo, ctx, userMsg, false);
            JSONObject recallData = aiBrainExternalMemoryClient.recall(authorization, recallBody);
            if (recallData == null) {
                log.warn("[engram] refreshUserCache ai-brain recall empty boId={}", ctx.getBoId());
                return;
            }
            persistBrainConversationId(ctx.getBoId(), ctx.getConversationId(), recallData.getJSONObject("conversation"));
            AiBrainAdaptedMemory adapted = aiBrainRecallAdapter.adapt(recallData);
            userCacheService.saveUserSoul(ctx.getBoId(), adapted.getUserSoul());
            userCacheService.saveUserMemory(ctx.getBoId(), adapted.getUserMemory());
        } catch (Exception ex) {
            log.warn("[engram] refreshUserCache ai-brain failed boId={} msg={}", ctx.getBoId(), ex.getMessage());
        }
    }

    private JSONObject buildRecallBody(WebhookVo webhookVo, EngramTurnContext ctx, String query,
        boolean createConversation) {
        JSONObject body = new JSONObject();
        body.put("source_system", resolveSourceSystem(webhookVo));
        body.put("external_conversation_id", ctx.getConversationId());
        if (StringUtils.isNotEmpty(ctx.getBrainConversationId())) {
            body.put("conversation_id", ctx.getBrainConversationId());
        }
        body.put("query", query);
        body.put("top_k", properties.getRecall().getK());
        body.put("min_score", properties.getRecall().getMinScore());
        body.put("include_profile", true);
        body.put("include_rules", true);
        body.put("include_history", properties.getRecall().isIncludeHistory());
        body.put("create_conversation", createConversation);
        body.put("record_usage", true);
        return body;
    }

    private JSONObject buildCommitBody(WebhookVo webhookVo, EngramTurnContext ctx, String messageId,
        String userMsg, String assistantMsg) {
        JSONObject body = new JSONObject();
        body.put("source_system", resolveSourceSystem(webhookVo));
        body.put("external_conversation_id", ctx.getConversationId());
        if (StringUtils.isNotEmpty(ctx.getBrainConversationId())) {
            body.put("conversation_id", ctx.getBrainConversationId());
        }
        body.put("title", titleFromUserMsg(userMsg));
        JSONObject userMessage = new JSONObject();
        userMessage.put("external_message_id", messageId);
        userMessage.put("content", userMsg);
        body.put("user_message", userMessage);
        JSONObject assistantMessage = new JSONObject();
        assistantMessage.put("external_message_id", messageId + ":a");
        assistantMessage.put("content", assistantMsg);
        body.put("assistant_message", assistantMessage);
        body.put("reflect", properties.getCommit().isReflect());
        return body;
    }

    private void persistBrainConversationId(String boId, String externalConversationId, JSONObject conversation) {
        if (StringUtils.isEmpty(boId) || StringUtils.isEmpty(externalConversationId) || conversation == null) {
            return;
        }
        String brainId = conversation.getString("id");
        if (StringUtils.isEmpty(brainId)) {
            return;
        }
        redisCache.setCacheObject(
            RedisConstants.getEngramBrainConversationKey(boId, externalConversationId),
            brainId, TURN_CONTEXT_TTL_MINUTES, TimeUnit.MINUTES);
    }

    private String loadBrainConversationId(String boId, String externalConversationId) {
        if (StringUtils.isEmpty(boId) || StringUtils.isEmpty(externalConversationId)) {
            return null;
        }
        return redisCache.getCacheObject(RedisConstants.getEngramBrainConversationKey(boId, externalConversationId));
    }

    private String resolveSourceSystem(WebhookVo webhookVo) {
        if (webhookVo != null && webhookVo.getResolvedRoleType() != null
            && RoleType.OPENCLAW.getId().equals(webhookVo.getResolvedRoleType().toString())) {
            return properties.getAiBrain().getSourceSystemOpenclaw();
        }
        return properties.getAiBrain().getSourceSystemZxh2();
    }

    private static String titleFromUserMsg(String userMsg) {
        if (StringUtils.isEmpty(userMsg)) {
            return "";
        }
        String trimmed = userMsg.trim();
        return trimmed.length() <= 20 ? trimmed : trimmed.substring(0, 20);
    }

    private JSONObject normalizeEngramSoul(JSONObject soul) {
        if (soul == null || soul.isEmpty()) {
            return promptInjector.emptyUserSoul();
        }
        JSONObject normalized = new JSONObject();
        normalized.put("narrative", soul.getString("narrative") == null ? "" : soul.getString("narrative"));
        normalized.put("guardrails", soul.getString("guardrails") == null ? "" : soul.getString("guardrails"));
        JSONArray engrams = soul.getJSONArray("engrams");
        normalized.put("engrams", engrams == null ? new JSONArray() : engrams);
        return normalized;
    }

    private String backendLabel() {
        return properties.isAiBrainBackend() ? "ai-brain" : "engram";
    }

    private boolean shouldHandleChannel(WebhookVo webhookVo) {
        if (webhookVo == null || webhookVo.getResolvedRoleType() == null) {
            return false;
        }
        String roleType = webhookVo.getResolvedRoleType().toString();
        if (RoleType.FAST_CHANNEL.getId().equals(roleType)) {
            return false;
        }
        if (RoleType.ZXH2.getId().equals(roleType)) {
            return properties.getChannel().isZxh2Enabled();
        }
        if (RoleType.OPENCLAW.getId().equals(roleType)) {
            return properties.getChannel().isOpenclawEnabled();
        }
        return false;
    }

    private static String resolveUserMessage(WebhookVo webhookVo) {
        Messages messages = webhookVo.getMessages();
        if (messages == null || messages.getTitle() == null) {
            return "";
        }
        return messages.getTitle().trim();
    }
}
