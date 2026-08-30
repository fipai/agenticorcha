package com.nxin.chatbot.llm.service.channel.zxh.grpc.impl;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.alibaba.fastjson2.TypeReference;
import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.conversation.service.ChatMessageService;
import com.nxin.chatbot.conversation.support.StreamLogTags;
import com.nxin.chatbot.sensitiveWord.service.SensitiveWordService;
import com.nxin.chatbot.sensitiveWord.support.ModerationConfigResolver;
import com.nxin.chatbot.digital.domain.function.FunctionDetail;
import com.nxin.chatbot.llm.domain.LLMCallback;
import com.nxin.chatbot.llm.domain.ReplyData;
import com.nxin.chatbot.llm.enums.CallbackType;
import com.nxin.chatbot.llm.enums.ContentType;
import com.nxin.chatbot.llm.service.channel.zxh.grpc.Reply;
import com.nxin.chatbot.llm.service.channel.zxh.grpc.ZXHChatStreamResponse;
import com.nxin.chatbot.llm.service.AsyncLLMService;
import com.nxin.chatbot.llm.service.channel.zxh.ZXHChatStreamResponseBase;
import com.nxin.chatbot.llm.support.ReplyTimingIngressSupport;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.chatbot.sse.entity.ChatChannelEvent;
import com.nxin.chatbot.sse.entity.Scope;
import com.nxin.chatbot.sse.enums.SSEChannel;
import com.nxin.chatbot.sse.service.SsePushService;
import io.grpc.stub.StreamObserver;
import lombok.extern.slf4j.Slf4j;

import java.util.HashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

@Slf4j
public class CumStreamObserver implements StreamObserver<ZXHChatStreamResponse> {
    JSONObject customs = new JSONObject();
    SSEChannel sseChannel = SSEChannel.BYPASS;
    WebhookVo webhookVo = new WebhookVo();
    AtomicReference<String> completeReply = new AtomicReference<>("");
    AtomicReference<String> completeReplyContentType = new AtomicReference<>(ContentType.MARKDOWN.getCode());

//    AtomicReference<JSONArray> captions = new AtomicReference<>(new JSONArray());
//    AtomicReference<JSONArray> captionSearch = new AtomicReference<>(new JSONArray());
    RedisCache redisCache;
    SsePushService ssePushService;
    AsyncLLMService asyncLLMService;
    ChatMessageService chatMessageService;
    SensitiveWordService sensitiveWordService;
    ReplyTimingIngressSupport replyTimingIngressSupport;
    StreamObserver<Reply> responseObserver;

    public JSONObject getCustoms(String feedbackId) {
        String key = RedisConstants.getFeedbackIdKey(feedbackId);
        String value = redisCache.getCacheObject(key);
        log.info("[humanCode缓存-取]-{}-{}", key, value);
        // @逻辑补充humanCode
        JSONObject custom = new JSONObject();
        if (null != value) {
            String[] codeAndChannel = value.split("#");
            custom.put("humanCode", codeAndChannel[0]);
            custom.put("sseChannel", codeAndChannel[1]);
        }
        return custom;
    }

    public ChatChannelEvent sendSSEMessageByChannel(ZXHChatStreamResponseBase streamResponse, CallbackType callbackType, Scope scope, String contentType, String content, SSEChannel channel) {
        String questionId = resolveQuestionId(streamResponse);
        String conversationId = resolveConversationId(streamResponse);
        ChatChannelEvent channelEvent = new ChatChannelEvent(
                callbackType.getCode(),
                System.currentTimeMillis(),
                questionId,
                conversationId,
                streamResponse.getHumanCode(),
                contentType,
                content,
                0,
                resolveEventTimeMs(streamResponse),
                webhookVo != null ? webhookVo.getHasSensitive() : null
        );
        if (streamResponse.getType().equals(CallbackType.CAPTION_SEARCH.getCode()) && null != streamResponse.getSearch_result()) {
            channelEvent.setSearchResult(streamResponse.getSearch_result());
        }
        // 与 AbstractChannel 一致：经 SsePushService 推送并触发 reply-timing（MsgSendService 仅 Redis 发布，无耗时打点）
        ssePushService.push(channel, questionId, channelEvent);
        return channelEvent;
    }

    private static String resolveQuestionId(ZXHChatStreamResponseBase streamResponse) {
        if (streamResponse != null && StringUtils.isNotBlank(streamResponse.getQuestion_id())) {
            return streamResponse.getQuestion_id().trim();
        }
        if (streamResponse != null && StringUtils.isNotBlank(streamResponse.getFeedback_id())) {
            return LLMCallback.getQuestionId(streamResponse.getFeedback_id());
        }
        return "";
    }

    private static String resolveConversationId(ZXHChatStreamResponseBase streamResponse) {
        if (streamResponse != null && StringUtils.isNotBlank(streamResponse.getConversation_id())) {
            return streamResponse.getConversation_id().trim();
        }
        if (streamResponse != null && StringUtils.isNotBlank(streamResponse.getFeedback_id())) {
            return LLMCallback.getRoundId(streamResponse.getFeedback_id());
        }
        return "";
    }

    private static long resolveEventTimeMs(ZXHChatStreamResponseBase streamResponse) {
        if (streamResponse == null || StringUtils.isBlank(streamResponse.getTime())) {
            return System.currentTimeMillis();
        }
        try {
            double seconds = Double.parseDouble(streamResponse.getTime().trim());
            if (seconds > 1_000_000_000_000D) {
                return (long) seconds;
            }
            return (long) (seconds * 1000D);
        } catch (NumberFormatException ignored) {
            return System.currentTimeMillis();
        }
    }

    /**
     * @param zxhChatStreamResponse grpc 回调数据
     */
    @Override
    public void onNext(ZXHChatStreamResponse zxhChatStreamResponse) {
        log.info("{}[ZXH2.0流式回调数据] data:{}, time:{}", StreamLogTags.PREFIX, zxhChatStreamResponse, System.currentTimeMillis());
        ZXHChatStreamResponseBase streamResponse = new ZXHChatStreamResponseBase();
        streamResponse.setContent(zxhChatStreamResponse.getContent());
        streamResponse.setType(zxhChatStreamResponse.getType());
        streamResponse.setContent_type(zxhChatStreamResponse.getContentType());
        streamResponse.setFeedback_id(zxhChatStreamResponse.getFeedbackId());
        streamResponse.setConversation_id(zxhChatStreamResponse.getConversationId());
        streamResponse.setQuestion_id(zxhChatStreamResponse.getQuestionId());
        // 使用 TypeReference 确保正确解析为 HashMap<String,Long>，避免 Integer 类型转换错误
        if (StringUtils.isNotEmpty(zxhChatStreamResponse.getTokenTotal())) {
            streamResponse.setToken_total(JSONObject.parseObject(zxhChatStreamResponse.getTokenTotal(), 
                    new TypeReference<HashMap<String, Long>>() {}));
        }

        if (streamResponse.getType().equals(CallbackType.START.getCode())) {
            customs = getCustoms(streamResponse.getFeedback_id());
            log.info("{}[ZXH2.0 GRPC-流式回调数据-start] sustoms:{}", StreamLogTags.PREFIX, customs);
            if (null != customs && !customs.isEmpty()) {
                streamResponse.setHumanCode(customs.getString("humanCode"));
                if (customs.containsKey("sseChannel")) {
                    //获取sse通道
                    sseChannel = SSEChannel.getChannel(customs.getString("sseChannel"));
                    log.info("{}[ZXH2.0 GRPC-流式回调数据] sse :{}", StreamLogTags.PREFIX, sseChannel.getName());
                }
            }
            this.webhookVo = redisCache.getCacheObject(RedisConstants.getWebhookVoByFeedbackIdKey(streamResponse.getFeedback_id()));
            log.info("{}[ZXH2.0 GRPC-流式回调数据]Feedback_id{}， webhookVo:{}", StreamLogTags.PREFIX, streamResponse.getFeedback_id(), webhookVo);
            // 如果主数字人 配置显示caption则保存caption
            if (null != webhookVo && null != webhookVo.getCaptionShow() && webhookVo.getCaptionShow()) {
                if (StringUtils.isNotEmpty(streamResponse.getContent())) {
                    completeReply.set(completeReply.get()+ streamResponse.getContent());
                }
            }
        }
        if (streamResponse.getType().equals(CallbackType.CAPTION_SEARCH.getCode())) {
            if (null != customs) {
                streamResponse.setHumanCode(customs.getString("humanCode"));
            }
            // caption_search 发送
            sendSSEMessageByChannel(streamResponse, CallbackType.CAPTION_SEARCH, Scope.USER, ContentType.TEXT.getCode(), streamResponse.getContent(), sseChannel);
            JSONArray captionSearch = redisCache.getCacheObject((RedisConstants.getCaptionSearchListKey(webhookVo.getQuestionId())));
            if (captionSearch == null) {
                captionSearch = new JSONArray();
            }
            if (StringUtils.isNotEmpty(streamResponse.getSearch_result())) {
                captionSearch = streamResponse.getSearch_result();
            }
            redisCache.setCacheObject(RedisConstants.getCaptionSearchListKey(webhookVo.getQuestionId()), captionSearch,60, TimeUnit.MINUTES);
        }
        if (streamResponse.getType().equals(CallbackType.CAPTION.getCode())) {
            if (null != customs) {
                streamResponse.setHumanCode(customs.getString("humanCode"));
            }
            // caption 发送
            sendSSEMessageByChannel(streamResponse, CallbackType.CAPTION, Scope.USER, ContentType.TEXT.getCode(), streamResponse.getContent(), sseChannel);
            JSONArray captions = redisCache.getCacheObject((RedisConstants.getCaptionListKey(webhookVo.getQuestionId())));
            if (captions == null) {
                captions = new JSONArray();
            }
            captions.add(streamResponse.getContent());
            redisCache.setCacheObject(RedisConstants.getCaptionListKey(webhookVo.getQuestionId()), captions,60, TimeUnit.MINUTES);
        }
        if (streamResponse.getType().equals(CallbackType.GENERATING.getCode())) {
            if (null != customs) {
                streamResponse.setHumanCode(customs.getString("humanCode"));
            }
            ContentType replyContentType = ContentType.getInstance(streamResponse.getContent_type());
            completeReplyContentType.set(replyContentType.getCode());
            // 生成信息发送
            sendSSEMessageByChannel(streamResponse, CallbackType.GENERATING, Scope.USER, replyContentType.getCode(), streamResponse.getContent(), sseChannel);
            completeReply.set(completeReply.get() + streamResponse.getContent());
        }
        if (streamResponse.getType().equals(CallbackType.END.getCode())) {
            if (null != customs) {
                streamResponse.setHumanCode(customs.getString("humanCode"));
            }
            log.info("{}[ZXH2.0 GRPC-流式回调数据] end : {}", StreamLogTags.PREFIX, streamResponse);
            if (ContentType.TEXT.getCode().equals(completeReplyContentType.get())) {
                completeReplyContentType.set(ContentType.MARKDOWN.getCode());
            }
            // GRPC 无独立 reply 流式包时，仅在推送 reply 事件前审核（不对 generating 分片审核）
            String agentCode = customs != null ? customs.getString("humanCode") : null;
            agentCode = ModerationConfigResolver.resolveAgentCode(agentCode, webhookVo);
            String publishedReply = sensitiveWordService.filterAnswerBeforePublish(completeReply.get(), webhookVo, agentCode);
            if (sseChannel.equals(SSEChannel.BYPASS) || sseChannel.equals(SSEChannel.ZNT)) {
                LLMCallback llmCallback = new LLMCallback();
                llmCallback.setFeedback_id(streamResponse.getFeedback_id());
                llmCallback.setType(CallbackType.REPLY.getCode());
                llmCallback.setContent(publishedReply);
                llmCallback.setContent_type(completeReplyContentType.get());
                llmCallback.setWebhookVo(webhookVo);
                llmCallback.setId(LLMCallback.getQuestionId(streamResponse.getFeedback_id())+"_1");
                asyncLLMService.handleCallBackReplyToZNT(llmCallback);
            }
            //2.4 一次问答结束入库
            chatMessageService.asyncUpdateReplyToChatMessageHistory(
                    webhookVo,
                    publishedReply,
                    completeReplyContentType.get(),
                    streamResponse.getToken_total(),
                    null
            );
            // END信息发送
            sendSSEMessageByChannel(streamResponse, CallbackType.END, Scope.USER, ContentType.TEXT.getCode(), null, sseChannel);
            sendSSEMessageByChannel(streamResponse, CallbackType.REPLY, Scope.USER, completeReplyContentType.get(), publishedReply, sseChannel);
            try {
                Thread.sleep(300);
                sendSSEMessageByChannel(streamResponse, CallbackType.FINISH, Scope.USER, ContentType.TEXT.getCode(), null, sseChannel);
            } catch (InterruptedException e) {
                log.error("线程休眠异常，阶段={},异常信息={}", "finish", e.getLocalizedMessage());
            }

            // 处理功能状态
            if (null != webhookVo && null != webhookVo.getMsgInput()) {
                JSONObject msgInput = JSONObject.parseObject(webhookVo.getMsgInput());
                if (msgInput.containsKey("functionCode")) {
                    FunctionDetail functionWorking = redisCache.getCacheObject(RedisConstants.getRoundFunctionKey(webhookVo.getMessageRound()));
                    if (null != functionWorking && msgInput.getString("functionCode").equals(functionWorking.getCode())) {
                        log.info("[ZXH2.0 GRPC-流式回调数据][轮次功能状态清理]roundId:{}", webhookVo.getMessageRound());
                        redisCache.deleteObject(RedisConstants.getRoundFunctionKey(webhookVo.getMessageRound()));
                    }
                }
            }
        }
    }

    /**
     * @param throwable
     */
    @Override
    public void onError(Throwable throwable) {
        log.error("[ZXH2.0 GRPC-流式回调] onError questionId={}", webhookVo != null ? webhookVo.getQuestionId() : null, throwable);
        if (webhookVo != null && replyTimingIngressSupport != null) {
            replyTimingIngressSupport.recordAbort(webhookVo, "grpc-error");
        }
    }

    /**
     *
     */
    @Override
    public void onCompleted() {
        log.info("{}[ZXH2.0 GRPC-流式回调数据] 结束。webhookVo:{}", StreamLogTags.PREFIX, webhookVo);
        if (null != webhookVo && !webhookVo.getSseChannel().equals(SSEChannel.CHAT_BOT.getId())) {
            runStepReplyZnt(webhookVo, "finish", 500, 6, CallbackType.CAPTION.getCode(), "ZXH2.0");
        }
        responseObserver.onNext(Reply.newBuilder().setCode("0").setData("ok").buildPartial());
        responseObserver.onCompleted();
    }

    public CumStreamObserver() {
    }

    public CumStreamObserver(RedisCache redisCache, SsePushService ssePushService, AsyncLLMService asyncLLMService,
                             ChatMessageService chatMessageService, SensitiveWordService sensitiveWordService) {
        this.redisCache = redisCache;
        this.ssePushService = ssePushService;
        this.asyncLLMService = asyncLLMService;
        this.chatMessageService = chatMessageService;
        this.sensitiveWordService = sensitiveWordService;
    }

    public CumStreamObserver(RedisCache redisCache, SsePushService ssePushService, AsyncLLMService asyncLLMService,
                             ChatMessageService chatMessageService, SensitiveWordService sensitiveWordService,
                             ReplyTimingIngressSupport replyTimingIngressSupport) {
        this(redisCache, ssePushService, asyncLLMService, chatMessageService, sensitiveWordService);
        this.replyTimingIngressSupport = replyTimingIngressSupport;
    }

    public CumStreamObserver(RedisCache redisCache, SsePushService ssePushService, AsyncLLMService asyncLLMService,
                             ChatMessageService chatMessageService, SensitiveWordService sensitiveWordService,
                             ReplyTimingIngressSupport replyTimingIngressSupport,
                             StreamObserver<Reply> responseObserver) {
        this(redisCache, ssePushService, asyncLLMService, chatMessageService, sensitiveWordService, replyTimingIngressSupport);
        this.responseObserver = responseObserver;
    }

    public CumStreamObserver(RedisCache redisCache, SsePushService ssePushService, AsyncLLMService asyncLLMService,
                             ChatMessageService chatMessageService, SensitiveWordService sensitiveWordService,
                             StreamObserver<Reply> responseObserver) {
        this(redisCache, ssePushService, asyncLLMService, chatMessageService, sensitiveWordService);
        this.responseObserver = responseObserver;
    }

    public void runStepReplyZnt(WebhookVo webhookVo, String text, long sleepTime, int step, String backType, String from) {
        try {
            Thread.sleep(sleepTime);
        } catch (InterruptedException e) {
            log.error("线程休眠异常，阶段={},异常信息={}", step, e.getLocalizedMessage());
        }
        ReplyData replyData = ReplyData.handleReplyData(webhookVo, text, backType);
        log.info("{}【{}】step:{},问题：{},time:{}", StreamLogTags.PREFIX, from, step, webhookVo.getMessages().getTitle(), System.currentTimeMillis());
        asyncLLMService.sendModelReplyToZnt(replyData);
    }
}
