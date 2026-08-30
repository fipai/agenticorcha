package com.nxin.chatbot.llm.service.channel.zxh.impl;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.action.enums.ChannelWebDisplayEnum;
import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.chatbot.bot.support.BotChannelAuthHttpSupport;
import com.nxin.chatbot.channel.znt.support.ZntTaskSessionCallbackSupport;
import com.nxin.chatbot.common.properties.ZntServiceProperties;
import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.conversation.enums.ConversationType;
import com.nxin.chatbot.conversation.openim.OpenImDeliverySupport;
import com.nxin.chatbot.conversation.dto.TokenUsageDetail;
import com.nxin.chatbot.conversation.support.TokenUsageParser;
import com.nxin.chatbot.conversation.service.ChatMessageService;
import com.nxin.chatbot.conversation.service.TokenUsageRecorder;
import com.nxin.chatbot.conversation.support.StreamLogTags;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.domain.function.FunctionDetail;
import com.nxin.chatbot.llm.domain.LLMCallback;
import com.nxin.chatbot.llm.enums.CallbackType;
import com.nxin.chatbot.llm.enums.ContentType;
import com.nxin.chatbot.llm.service.ChatStageDetailService;
import com.nxin.chatbot.llm.service.channel.AbstractChannel;
import com.nxin.chatbot.llm.service.channel.zxh.ZXH2Service;
import com.nxin.chatbot.llm.support.ResolvedChannelSupport;
import com.nxin.chatbot.sensitiveWord.support.ModerationConfigResolver;
import com.nxin.chatbot.llm.service.channel.zxh.ZXHChatStreamResponseBase;
import com.nxin.chatbot.llm.service.channel.zxh.support.Zxh2TokenUsageSupport;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.chatbot.sse.entity.Scope;
import com.nxin.chatbot.sse.enums.SSEChannel;
import com.nxin.common.utils.OkHttpUtil;
import io.reactivex.rxjava3.core.BackpressureStrategy;
import io.reactivex.rxjava3.core.Flowable;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import okhttp3.*;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;


@Slf4j
@Service
public class ZXH2ServiceImpl extends AbstractChannel implements ZXH2Service {
    @Resource
    private ChatMessageService chatMessageService;
    @Resource
    private TokenUsageRecorder tokenUsageRecorder;
    @Resource
    private ChatStageDetailService chatStageDetailService;
    @Resource
    private RedisCache redisCache;
    @Resource
    private ZntServiceProperties zntServiceProperties;
    @Resource
    private OpenImDeliverySupport openImDeliverySupport;
    @Async("asyncServiceExecutor")
    @Override
    public void getAsyncStreamChatChannel(WebhookVo webhookVo, JSONObject params, BotChannel botChannel, DigitalHuman digitalHuman, SSEChannel sseChannel) {
        //1
        /**
         * <plugin>
         * <caption_search>
         * </caption_search>
         * <caption>
         * <caption_item>
         * aasdasd
         * </caption_item>
         * <caption_item>
         * ssss
         * </caption_item>
         * </caption>
         * <think_deeply>
         * aaaaa
         * </think_deeply>
         * 回复内容--f
         * </plugin>
         *
         * 内容-g
         * <file_url>url</file_url>
         */
        CountDownLatch countDownLatch = new CountDownLatch(1);
        AtomicReference<Boolean> reply = new AtomicReference<>(false);
        AtomicReference<ZXHChatStreamResponseBase> captionSearchAtomic = new AtomicReference<>(null);
        AtomicReference<JSONArray> caption = new AtomicReference<>(new JSONArray());
        AtomicReference<String> plugin = new AtomicReference<>("");
        AtomicReference<String> reasoning = new AtomicReference<>("");
        AtomicReference<String> callbackReply = new AtomicReference<>("");
        AtomicReference<String> completeReply = new AtomicReference<>("");
        AtomicReference<String> replyId = new AtomicReference<>(webhookVo.getQuestionId()+"_1");
        AtomicReference<String> completeReplyContentType = new AtomicReference<>(ContentType.MARKDOWN.getCode());
        AtomicReference<JSONArray> tools = new AtomicReference<>(new JSONArray());
        AtomicReference<Boolean> tokenUsageRecorded = new AtomicReference<>(false);
        Map<String, TokenUsageDetail> tokenUsageByModel = new HashMap<>();
        try {
            chatCompletionStream(params, botChannel.getHost() + botChannel.getPath(), botChannel).subscribe(
                    streamResponse -> {
                        log.info("{}[zxh2.0流式]streamResponse: {}", StreamLogTags.PREFIX, streamResponse);
                        if (null == streamResponse ) {
                            log.info("{}[zxh2.0流式]finish  空: {}", StreamLogTags.PREFIX, streamResponse);
                        }
                        if (null != streamResponse && streamResponse.getType().equals(CallbackType.START.getCode())) {
                            if (null != streamResponse.getId()) {
                                replyId.set(streamResponse.getId());
                            }
                            log.info("{}[zxh2.0流式]start : {}", StreamLogTags.PREFIX, streamResponse);
                            if (null != webhookVo && null != webhookVo.getCaptionShow() && webhookVo.getCaptionShow()) {
                                if (StringUtils.isNotEmpty(streamResponse.getContent())) {
                                    completeReply.set(completeReply.get()+ streamResponse.getContent());
                                }
                            }
                        }
                        if (streamResponse.getType().equals(CallbackType.CAPTION_SEARCH.getCode())) {
                            // caption_search 信息发送
                            runNextStepMessageByChannel2(getPublishDTO(webhookVo, CallbackType.CAPTION_SEARCH, Scope.USER, streamResponse), sseChannel, 0);
                            JSONArray captionSearch = redisCache.getCacheObject((RedisConstants.getCaptionSearchListKey(webhookVo.getQuestionId())));
                            if (captionSearch == null) {
                                captionSearch = new JSONArray();
                            }
                            if (StringUtils.isNotEmpty(streamResponse.getSearch_result())) {
                                captionSearch.addAll(streamResponse.getSearch_result());
                            }
                            captionSearchAtomic.set(streamResponse);
                            redisCache.setCacheObject(RedisConstants.getCaptionSearchListKey(webhookVo.getQuestionId()), captionSearch,60, TimeUnit.MINUTES);
                        }
                        if (streamResponse.getType().equals(CallbackType.CAPTION.getCode())) {
                            // caption 信息发送
                            runNextStepMessageByChannel2(getPublishDTO(webhookVo, CallbackType.CAPTION, Scope.USER, streamResponse), sseChannel, 0);
                            JSONArray captions = redisCache.getCacheObject(RedisConstants.getCaptionListKey(webhookVo.getQuestionId()));
                            if (captions == null) {
                                captions = new JSONArray();
                            }
                            caption.get().add(streamResponse.getContent());
                            captions.add(streamResponse.getContent());
                            redisCache.setCacheObject(RedisConstants.getCaptionListKey(webhookVo.getQuestionId()), captions,60, TimeUnit.MINUTES);
                        }
                        if (streamResponse.getType().equals(CallbackType.PLUGIN.getCode())) {
                            completeReplyContentType.set(streamResponse.getContent_type());
                            // 生成信息发送
                            runNextStepMessageByChannel2(getPublishDTO(webhookVo, CallbackType.PLUGIN, Scope.USER, streamResponse), sseChannel, 0);
                            plugin.set(plugin.get() + streamResponse.getContent()) ;
                        }
                        if (streamResponse.getType().equals(CallbackType.GENERATING.getCode())) {
                            completeReplyContentType.set(streamResponse.getContent_type());
                            // 生成信息发送
                            runNextStepMessageByChannel2(getPublishDTO(webhookVo, CallbackType.GENERATING, Scope.USER, streamResponse), sseChannel, 0);
                            completeReply.set(completeReply.get()+ streamResponse.getContent()) ;
                        }
                        if (streamResponse.getType().equals(CallbackType.CAPTION_GENERATING.getCode())) {
                            completeReplyContentType.set(streamResponse.getContent_type());
                            // 生成信息发送
                            runNextStepMessageByChannel2(getPublishDTO(webhookVo, CallbackType.CAPTION_GENERATING, Scope.USER, streamResponse), sseChannel, 0);
                        }
                        if (streamResponse.getType().equals(CallbackType.REASONING.getCode())) {
                            if (StringUtils.isNotEmpty(streamResponse.getContent())) {
                                reasoning.set(reasoning.get() + streamResponse.getContent());
                            }
                            runNextStepMessageByChannel2(getPublishDTO(webhookVo, CallbackType.REASONING, Scope.USER, streamResponse), sseChannel, 0);
                        }
                        if (streamResponse.getType().equals(CallbackType.CAPTION_REASONING.getCode())) {
                            completeReplyContentType.set(streamResponse.getContent_type());
                            runNextStepMessageByChannel2(getPublishDTO(webhookVo, CallbackType.CAPTION_REASONING, Scope.USER, streamResponse), sseChannel, 0);
                        }
                        if (streamResponse.getType().equals(CallbackType.TOOL_RESULT.getCode())) {
                            tools.get().add(streamResponse);
                            // 生成信息发送
                            runNextStepMessageByChannel2(getPublishDTO(webhookVo, CallbackType.TOOL_RESULT, Scope.USER, streamResponse), sseChannel, 0);
                        }
                        if (streamResponse.getType().equals(CallbackType.REPLY.getCode())) {
                            completeReplyContentType.set(streamResponse.getContent_type());
                            // reply 为完整回复，仅此事件做敏感词审核
                            String agentCode = ModerationConfigResolver.resolveDigitalHumanCode(digitalHuman, webhookVo);
                            String publishedReplyChunk = filterAnswerForChannel(webhookVo, streamResponse.getContent(), agentCode);
                            streamResponse.setContent(publishedReplyChunk);
                            runNextStepMessageByChannel2(getPublishDTO(webhookVo, CallbackType.REPLY, Scope.USER, streamResponse), sseChannel, 0);
                            callbackReply.set(publishedReplyChunk);
                            reply.set(true);
                        }
                        if (TokenUsageParser.isTokenUsageEvent(streamResponse.getType(), streamResponse.getEvent())) {
                            TokenUsageDetail detail = TokenUsageParser.parseTokenUsageEvent(
                                    streamResponse.getPayload(),
                                    streamResponse.getRequest(),
                                    streamResponse.getModel(),
                                    streamResponse.getThread_id(),
                                    digitalHuman.getModelName(),
                                    ResolvedChannelSupport.effectiveChannelSource(webhookVo, "zxh2"));
                            if (detail != null) {
                                tokenUsageRecorder.recordRequestUsage(webhookVo, detail);
                                tokenUsageRecorded.set(true);
                                tokenUsageByModel.put(detail.getModelName(), detail);
                            } else {
                                log.warn("[token-usage] zxh2 事件无可用 request 明细 questionId={} payloadPresent={} requestPresent={}",
                                        webhookVo.getQuestionId(),
                                        StringUtils.isNotBlank(streamResponse.getPayload()),
                                        streamResponse.getRequest() != null && !streamResponse.getRequest().isEmpty());
                            }
                            return;
                        }
                        if (streamResponse.getType().equals(CallbackType.END.getCode())) {
                            if (ContentType.TEXT.getCode().equals(completeReplyContentType.get())) {
                                completeReplyContentType.set(ContentType.MARKDOWN.getCode());
                            }
                            if (StringUtils.isEmpty(callbackReply.get())) {
                                JSONArray captions = caption.get();
                                StringBuilder captionItems = new StringBuilder("");
                                if (captions != null && !captions.isEmpty()) {
                                    captionItems.append("\n\n<caption>\n");
                                    for (int i = 0; i < captions.size(); i++) {
                                        String item = captions.getString(i);
                                        captionItems.append(String.format("\n<caption_item>\n%s\n</caption_item>\n", item));
                                    }
                                    captionItems.append("\n</caption>\n\n");
                                }
                                String searchCaptionStr = "";
//                                if (null != captionSearchAtomic.get() && StringUtils.isNotEmpty(captionSearchAtomic.get().getContent())) {
//                                    searchCaptionStr = String.format("\\n<caption_search>\\n%s\\n<caption_search>\\n", captionSearchAtomic.get().getContent());
//                                }
                                String allStr = "";
                                if (StringUtils.isNotEmpty(plugin.get())) {
                                    allStr = String.format("\n\n<plugin>\n\n %s \n\n %s \n\n %s \n\n</plugin>\n\n %s \n\n",
                                            searchCaptionStr,
                                            captionItems,
                                            plugin.get(),
                                            completeReply.get());
                                } else {
                                    allStr = String.format("%s%s%s",
                                            searchCaptionStr,
                                            captionItems,
                                            completeReply.get());
                                }
                                log.info("拼接znt聊天记录 : {}", allStr);
                                callbackReply.set(allStr);
                            }

                            // 无独立 reply 流式包时，在落库/回调前对最终回复做一次审核
                            String publishedReply = callbackReply.get();
                            if (!reply.get()) {
                                String agentCode = ModerationConfigResolver.resolveDigitalHumanCode(digitalHuman, webhookVo);
                                publishedReply = filterAnswerForChannel(webhookVo, publishedReply, agentCode);
                                callbackReply.set(publishedReply);
                            }
                            if (Integer.valueOf(ConversationType.TASK.getCode()).equals(webhookVo.getConversationType())) {
                                ZntTaskSessionCallbackSupport.pushTaskSessionEndReply(
                                        zntServiceProperties,
                                        webhookVo,
                                        digitalHuman,
                                        publishedReply
                                );
                            }
                            if (sseChannel.equals(SSEChannel.BYPASS)) {
                                LLMCallback llmCallback = new LLMCallback();
                                llmCallback.setFeedback_id(streamResponse.getFeedback_id());
                                llmCallback.setType(CallbackType.REPLY.getCode());
                                llmCallback.setContent(publishedReply);
                                llmCallback.setContent_type(completeReplyContentType.get());
                                llmCallback.setWebhookVo(webhookVo);
                                llmCallback.setId(replyId.get());
                                asyncLLMService.handleCallBackReplyToZNT(llmCallback);
                            } else {
                                LLMCallback llmCallback = new LLMCallback();
                                llmCallback.setFeedback_id(streamResponse.getFeedback_id());
                                llmCallback.setType(CallbackType.REPLY.getCode());
                                llmCallback.setContent(publishedReply);
                                llmCallback.setContent_type(completeReplyContentType.get());
                                llmCallback.setConversation_id(streamResponse.getConversation_id());
                                llmCallback.setId(replyId.get());
                                chatStageDetailService.pushThoughtProcessToQueue(llmCallback, ChannelWebDisplayEnum.REPORT.getChannelIndex());
                                // openIm 投递与 SSE 通道无关：门户直连也需推送到 im-hook
                                openImDeliverySupport.deliverReplyIfPresent(webhookVo, publishedReply);
                            }
                            //2.4 一次问答结束入库
                            JSONObject extraParams = new JSONObject();
                            extraParams.put("reply", publishedReply);
                            extraParams.put("contentSearch", captionSearchAtomic.get());
                            extraParams.put("plugin", plugin.get());
                            extraParams.put("caption", caption.get());
                            extraParams.put("id", replyId.get());
                            extraParams.put("tools", tools.get());
                            if (StringUtils.isNotEmpty(reasoning.get())) {
                                extraParams.put("reasoning", reasoning.get());
                            }
                            HashMap<String, Long> endTokenTotal = streamResponse.getToken_total();
                            if (tokenUsageRecorded.get()) {
                                Zxh2TokenUsageSupport.compareWithEndTokenTotal(
                                        webhookVo.getQuestionId(), tokenUsageByModel, endTokenTotal);
                            }
                            // END.token_total 始终下发：history 未就绪时 token_usage 只暂存，
                            // saveLegacyIfAbsent 对已有非 0 行不会覆盖，可补 0 值行与控额。
                            HashMap<String, Long> tokensForHistory = endTokenTotal;
                            chatMessageService.asyncUpdateReplyToChatMessageHistory(
                                    webhookVo,
                                    publishedReply,
                                    completeReplyContentType.get(),
                                    tokensForHistory,
                                    extraParams
                            );
                            countDownLatch.countDown();
                        }
                        if (streamResponse.getType().equals(CallbackType.ASYNC_CREATE.getCode())) {
                            // 1、创建用户异步任务缓存数据池
                            // key: async_task_{boId}, value: {questionId: [asyncTask数组]}
                            String boId = webhookVo.getBoId();
                            String questionId = webhookVo.getQuestionId();
                            JSONArray asyncTaskList = streamResponse.getAsyncTask();

                            if (StringUtils.isNotEmpty(boId) && null != asyncTaskList && !asyncTaskList.isEmpty()) {
                                try {
                                    String cacheKey = RedisConstants.getAsyncTaskUserKey(boId);
                                    JSONObject taskCache = redisCache.getCacheObject(cacheKey);

                                    // 如果缓存不存在，创建新的缓存对象
                                    if (null == taskCache) {
                                        taskCache = new JSONObject();
                                    }
                                    for (int i = 0; i < asyncTaskList.size(); i++) {
                                        asyncTaskList.getJSONObject(i).put("replyId", replyId);
                                    }
                                    // 将当前问题的异步任务列表放入缓存
                                    taskCache.put(questionId, asyncTaskList);

                                    // 保存到Redis，设置过期时间为5小时（与异步通道连接时长一致）
                                    redisCache.setCacheObject(cacheKey, taskCache, 5L, TimeUnit.HOURS);

                                    // 2、异步保存异步任务状态数据到数据库
                                    // 将异步任务数据保存到对应questionId的聊天记录content内匹配的数字人回复数据内
                                    // 通过回复 ID精确匹配对应的回复（支持多回复场景）
                                    chatMessageService.updateAsyncTaskToChatMessageHistory(CallbackType.ASYNC_CREATE, questionId, replyId.get(), asyncTaskList);
                                    runNextStepMessageByChannel2(getPublishDTO(webhookVo, CallbackType.ASYNC_CREATE, Scope.USER, streamResponse), sseChannel, 0);
                                    if (sseChannel.equals(SSEChannel.BYPASS)) {
                                        LLMCallback llmCallback = new LLMCallback();
                                        llmCallback.setFeedback_id(streamResponse.getFeedback_id());
                                        llmCallback.setType(CallbackType.ASYNC_CREATE.getCode());
                                        llmCallback.setContent("");
                                        llmCallback.setContent_type(ContentType.TEXT.getCode());
                                        llmCallback.setWebhookVo(webhookVo);
                                        llmCallback.setAsyncTask(asyncTaskList);
                                        llmCallback.setAsyncCount(taskCache.size());
                                        llmCallback.setId(replyId.get());
                                        asyncLLMService.handleCallBackReplyToZNT(llmCallback);
                                    }
                                    log.info("[异步任务创建] boId={}, questionId={}, asyncTaskCount={}", boId, questionId, asyncTaskList.size());
                                } catch (Exception e) {
                                    log.error("[异步任务创建失败] boId={}, questionId={}, error={}", boId, questionId, e.getMessage(), e);
                                }
                            } else {
                                log.warn("[异步任务创建] 参数异常: boId={}, questionId={}, asyncTaskList为空", boId, questionId);
                            }
                        }

                    },
                    error -> {
                        log.info("【ZXH2.0】流式返回错误：{}", error.toString());
                        runNextError(webhookVo, ERROR_CONTENT);
                        countDownLatch.countDown();
                    }
//                    () -> {
//                        log.info("【ZXH2.0】流式返回结束-complete");
//                        countDownLatch.countDown();
//                    }
            );
        } catch (Exception e) {
            log.error("【ZXH2.0】流式请求异常 feedback_id={} conversation_id={} url={}",
                    params.getString("feedback_id"), params.getString("conversation_id"),
                    botChannel.getHost() + botChannel.getPath(), e);
            runNextError(webhookVo, ERROR_CONTENT);
            countDownLatch.countDown();
        }
        try {
            countDownLatch.await();
        } catch (InterruptedException e) {
            log.error("【ZXH2.0】线程异常：{}", e.getMessage());
        }

        //end 信息发送  --待去除2025-04-22
        if (!reply.get()) {
            runNextStepMessageByChannel(webhookVo, CallbackType.REPLY, Scope.USER, completeReplyContentType.get(), callbackReply.get(), 0, sseChannel);
        }
        runNextStepMessageByChannel(webhookVo,CallbackType.END, Scope.USER, ContentType.TEXT.getCode(), null,0, sseChannel);
        runNextStepMessageByChannel(webhookVo,CallbackType.FINISH, Scope.USER, ContentType.TEXT.getCode(), null,300, sseChannel);

        if (sseChannel.equals(SSEChannel.BYPASS)) {
            //finish 信息发送
            LLMCallback llmCallback = new LLMCallback();
            llmCallback.setFeedback_id(LLMCallback.concatFeedbackId(webhookVo.getMessageRound(), webhookVo.getQuestionId()));
            llmCallback.setType(CallbackType.FINISH.getCode());
            llmCallback.setContent("finish");
            llmCallback.setContent_type(completeReplyContentType.get());
            llmCallback.setWebhookVo(webhookVo);
            asyncLLMService.handleCallBackReplyToZNT(llmCallback);
        }
        if (null != webhookVo.getMsgInput()) {
            JSONObject msgInput = JSONObject.parseObject(webhookVo.getMsgInput());
            if (msgInput.containsKey("functionCode")) {
                FunctionDetail functionWorking = redisCache.getCacheObject(RedisConstants.getRoundFunctionKey(webhookVo.getMessageRound()));
                if (null != functionWorking && msgInput.getString("functionCode").equals(functionWorking.getCode())) {
                    log.info("【轮次功能状态清理】roundId:[{}]", webhookVo.getMessageRound());
                    redisCache.deleteObject(RedisConstants.getRoundFunctionKey(webhookVo.getMessageRound()));
                }
            }
        }

    }

    /**
     * 核心：
     * return a stream of ZXHChatCompletionStreamResponse
     */
    public static Flowable<ZXHChatStreamResponseBase> chatCompletionStream(JSONObject params, String url, BotChannel botChannel) throws IOException {
        String feedbackId = params.getString("feedback_id");
        String conversationId = params.getString("conversation_id");
        String paramsJson = params.toJSONString();
        OkHttpClient client = OkHttpUtil.getInstance();
        MediaType mediaType = okhttp3.MediaType.parse("application/json");
        RequestBody body = okhttp3.RequestBody.create(paramsJson, mediaType);
        Request.Builder requestBuilder = new okhttp3.Request.Builder()
                .url(url)
                .addHeader("Content-Type", "application/json");
        BotChannelAuthHttpSupport.applyAuthHeaders(requestBuilder, botChannel);
        Request httpRequest = requestBuilder.post(body).build();
        Response response = client.newCall(httpRequest).execute();
        if (response.code() != 200) {
            String errorBody = "";
            ResponseBody responseBody = response.body();
            if (responseBody != null) {
                errorBody = responseBody.string();
            }
            log.error("【ZXH2.0】流式请求 HTTP 非 200 url={} httpStatus={} feedback_id={} conversation_id={} responseBody={}",
                    url, response.code(), feedbackId, conversationId, errorBody);
            throw new RuntimeException(String.format("Failed to start stream: httpStatus=%s, body=%s", response.code(), errorBody));
        }

        // get response body line by line
        return Flowable.create(emitter -> {
            okhttp3.ResponseBody responseBody = response.body();
            if (responseBody == null) {
                emitter.onError(new RuntimeException("Response body is null"));
                return;
            }
            String line;
            while ((line = responseBody.source().readUtf8Line()) != null) {
                if (line.startsWith("data:")) {
                    line = line.substring(5);
                    line = line.trim();
                }
                if (Objects.equals(line, "[DONE]")) {
                    emitter.onComplete();
                    return;
                }
                line = line.trim();
                if (line.isEmpty()) {
                    continue;
                }
                ZXHChatStreamResponseBase streamResponse = JSONObject.parseObject(line, ZXHChatStreamResponseBase.class);
                if (streamResponse != null && StringUtils.isBlank(streamResponse.getType())
                        && StringUtils.isNotBlank(streamResponse.getEvent())) {
                    streamResponse.setType(streamResponse.getEvent());
                }
                emitter.onNext(streamResponse);
            }
            emitter.onComplete();
        }, BackpressureStrategy.BUFFER);
    }

    public void runNextError(WebhookVo webhookVo, String content) {
        //"异常回复"
        runNextStepMessageByChannel(webhookVo,CallbackType.GENERATING, Scope.USER, ContentType.TEXT.getCode(), content,0, SSEChannel.CHAT_BOT);
    }
}
