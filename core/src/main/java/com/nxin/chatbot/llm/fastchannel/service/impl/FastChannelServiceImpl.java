package com.nxin.chatbot.llm.fastchannel.service.impl;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.chatbot.conversation.dto.TokenUsageDetail;
import com.nxin.chatbot.conversation.service.ChatMessageService;
import com.nxin.chatbot.conversation.service.TokenUsageRecorder;
import com.nxin.chatbot.conversation.support.TokenUsageParser;
import com.nxin.chatbot.conversation.support.StreamLogTags;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.service.DigitalHumanKnowledgeService;
import com.nxin.chatbot.knowledge.support.EnterpriseKbScopeFilter;
import com.nxin.chatbot.llm.fastchannel.service.FastChannelService;
import com.nxin.chatbot.llm.fastchannel.support.FastChannelRequestBuilder;
import com.nxin.chatbot.llm.fastchannel.support.FastChannelStreamState;
import com.nxin.chatbot.llm.fastchannel.support.FastChannelSupport;
import com.nxin.chatbot.llm.support.ResolvedChannelSupport;
import com.nxin.chatbot.llm.enums.CallbackType;
import com.nxin.chatbot.llm.enums.ContentType;
import com.nxin.chatbot.llm.service.channel.AbstractChannel;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.chatbot.sse.entity.ChatChannelEvent;
import com.nxin.chatbot.sse.entity.Scope;
import com.nxin.chatbot.sse.enums.SSEChannel;
import com.nxin.common.utils.OkHttpUtil;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;

@Service
@Slf4j
public class FastChannelServiceImpl implements FastChannelService {

    @Resource
    private FastChannelRequestBuilder fastChannelRequestBuilder;
    @Resource
    private DigitalHumanKnowledgeService digitalHumanKnowledgeService;
    @Resource
    private ChatMessageService chatMessageService;
    @Resource
    private TokenUsageRecorder tokenUsageRecorder;

    @Override
    public void streamChat(AbstractChannel channel, WebhookVo webhookVo, DigitalHuman digitalHuman, BotChannel botChannel) {
        String userToken = fastChannelRequestBuilder.resolveUserToken(webhookVo.getMsgInput());
        if (userToken == null || userToken.isBlank()) {
            log.warn("[fastchannel] datasetToken 缺失, questionId={}", webhookVo.getQuestionId());
            channel.runNextFinish(webhookVo, "未获取到用户令牌，请重新登录后再试", SSEChannel.getChannel(webhookVo.getSseChannel()), digitalHuman);
            return;
        }
        String endpoint = FastChannelSupport.normalizeEndpoint(botChannel.getHost(), botChannel.getPath());
        webhookVo.setMsgInput(digitalHumanKnowledgeService.mergeBoundZskIntoMsgInputString(
                digitalHuman, EnterpriseKbScopeFilter.parseEnterpriseId(webhookVo.getEnterpriseId()),
                webhookVo.getMsgInput()));
        JSONObject requestBody = fastChannelRequestBuilder.buildRequestBody(webhookVo, botChannel);
        log.info("{}[fastchannel] 请求体 questionId={}, body={}", StreamLogTags.PREFIX, webhookVo.getQuestionId(), requestBody.toJSONString());
        FastChannelStreamState streamState = new FastChannelStreamState();
        SSEChannel sseChannel = SSEChannel.getChannel(webhookVo.getSseChannel());
        try (Response response = executeRequest(endpoint, userToken, requestBody)) {
            if (!response.isSuccessful()) {
                String errBody = response.body() == null ? "" : response.body().string();
                log.warn("[fastchannel] 请求失败 endpoint={}, questionId={}, code={}, body={}",
                        endpoint, webhookVo.getQuestionId(), response.code(), errBody);
                channel.runNextFinish(webhookVo, AbstractChannel.ERROR_CONTENT, sseChannel, digitalHuman);
                return;
            }
            ResponseBody body = Objects.requireNonNull(response.body());
            String line;
            while ((line = body.source().readUtf8Line()) != null) {
                String dataLine = extractDataLine(line);
                if (dataLine == null) {
                    continue;
                }
                if ("[DONE]".equals(dataLine)) {
                    break;
                }
                JSONObject chunk;
                try {
                    chunk = JSONObject.parseObject(dataLine);
                } catch (RuntimeException ex) {
                    log.warn("[fastchannel] 跳过非JSON流片段 questionId={}, line={}", webhookVo.getQuestionId(), dataLine);
                    continue;
                }
                if (chunk.containsKey("event") && "token_usage".equals(chunk.getString("event"))) {
                    TokenUsageDetail detail = TokenUsageParser.parsePayload(
                            chunk.getString("payload"), botChannel.getModelName(),
                            ResolvedChannelSupport.effectiveChannelSource(webhookVo, "fast"));
                    if (detail != null) {
                        tokenUsageRecorder.recordRequestUsage(webhookVo, detail);
                    }
                    continue;
                }
                int contentLenBefore = streamState.getFullContent().length();
                int reasoningLenBefore = streamState.getFullReasoning().length();
                streamState.applyChunk(chunk);
                flushAuxEvents(channel, webhookVo, sseChannel, streamState.drainPendingAuxEvents());
                String delta = streamState.getFullContent().substring(contentLenBefore);
                if (!delta.isEmpty()) {
                    pushStep(channel, webhookVo, digitalHuman, CallbackType.GENERATING, ContentType.TEXT.getCode(), delta, 0);
                }
                String reasoningDelta = streamState.getFullReasoning().substring(reasoningLenBefore);
                if (!reasoningDelta.isEmpty()) {
                    pushStep(channel, webhookVo, digitalHuman, CallbackType.REASONING, ContentType.TEXT.getCode(), reasoningDelta, 0);
                }
            }
            if (streamState.getFullContent().isEmpty()) {
                log.warn("[fastchannel] SSE 无正文 questionId={}", webhookVo.getQuestionId());
                channel.runNextFinish(webhookVo, AbstractChannel.ERROR_CONTENT, sseChannel, digitalHuman);
                return;
            }
            finishReply(channel, webhookVo, digitalHuman, streamState.getFullContent().toString(), streamState.buildHistoryExtra());
            log.info("[fastchannel] 对话完成 questionId={}, replyBytes={}", webhookVo.getQuestionId(), streamState.getFullContent().length());
        } catch (Exception e) {
            log.error("[fastchannel] 流式请求异常 questionId={}, msg={}", webhookVo.getQuestionId(), e.getMessage(), e);
            channel.runNextFinish(webhookVo, AbstractChannel.ERROR_CONTENT, sseChannel, digitalHuman);
        }
    }

    private static void flushAuxEvents(
            AbstractChannel channel,
            WebhookVo webhookVo,
            SSEChannel sseChannel,
            List<ChatChannelEvent> auxEvents
    ) {
        for (ChatChannelEvent auxEvent : auxEvents) {
            channel.pushAuxChannelEvent(webhookVo, sseChannel, auxEvent);
        }
    }

    private void finishReply(AbstractChannel channel, WebhookVo webhookVo, DigitalHuman digitalHuman,
                             String fullContent, JSONObject extra) {
        pushStep(channel, webhookVo, digitalHuman, CallbackType.END, ContentType.TEXT.getCode(), null, 0);
        pushStep(channel, webhookVo, digitalHuman, CallbackType.REPLY, ContentType.MARKDOWN.getCode(), fullContent, 0);
        pushStep(channel, webhookVo, digitalHuman, CallbackType.FINISH, ContentType.TEXT.getCode(), null, 200);
        chatMessageService.asyncUpdateReplyToChatMessageHistory(
                webhookVo,
                fullContent,
                ContentType.MARKDOWN.getCode(),
                null,
                extra
        );
    }

    private static void pushStep(
            AbstractChannel channel,
            WebhookVo webhookVo,
            DigitalHuman digitalHuman,
            CallbackType event,
            String contentType,
            String content,
            long sleepMs
    ) {
        channel.runNextStepWithZntBypass(
                webhookVo,
                event,
                Scope.USER,
                contentType,
                content,
                sleepMs,
                SSEChannel.getChannel(webhookVo.getSseChannel()),
                digitalHuman
        );
    }

    private static String extractDataLine(String rawLine) {
        if (rawLine == null) {
            return null;
        }
        String line = rawLine.trim();
        if (line.isEmpty() || !line.startsWith("data:")) {
            return null;
        }
        return line.substring(5).trim();
    }

    private static Response executeRequest(String endpoint, String userToken, JSONObject requestBody) throws Exception {
        OkHttpClient client = OkHttpUtil.getInstance();
        String authHeader = userToken.startsWith("Bearer ") ? userToken : "Bearer " + userToken;
        Request request = new Request.Builder()
                .url(endpoint)
                .addHeader("Authorization", authHeader)
                .addHeader("Content-Type", "application/json")
                .addHeader("Accept", "text/event-stream")
                .post(RequestBody.create(requestBody.toJSONString(), MediaType.parse("application/json")))
                .build();
        return client.newCall(request).execute();
    }
}
