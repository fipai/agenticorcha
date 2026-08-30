package com.nxin.chatbot.llm.kimi.service.impl;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.common.utils.FilesUtils;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.conversation.service.ChatMessageService;
import com.nxin.chatbot.conversation.support.StreamLogTags;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.domain.function.FunctionDetail;
import com.nxin.chatbot.digital.service.DigitalHumanService;
import com.nxin.chatbot.llm.kimi.dao.DigitalHumanKimiFileDao;
import com.nxin.chatbot.llm.kimi.domain.DigitalHumanKimiFile;
import com.nxin.chatbot.llm.kimi.service.KimiService;
import com.nxin.chatbot.llm.kimi.tools.*;
import com.nxin.chatbot.llm.kimi.tools.*;
import com.nxin.chatbot.llm.domain.ChatHistory;
import com.nxin.chatbot.llm.domain.ReplyData;
import com.nxin.chatbot.llm.enums.CallbackType;
import com.nxin.chatbot.llm.enums.ContentType;
import com.nxin.chatbot.llm.kimi.tools.*;
import com.nxin.chatbot.llm.service.AsyncLLMService;
import com.nxin.chatbot.llm.service.ChatHistoryService;
import com.nxin.chatbot.llm.service.channel.AbstractChannel;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.chatbot.sse.entity.Scope;
import com.nxin.chatbot.sse.enums.SSEChannel;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * kimi  moonshot 模型通道服务
 */
@Slf4j
@Service
public class KimiServiceImpl extends AbstractChannel implements KimiService {
    private static final String DEFAULT_API_KEY = "";

    private static volatile String runtimeApiKey = DEFAULT_API_KEY;

    @Value("${chatbot.llm.kimi.api-key:${KIMI_API_KEY:}}")
    private String kimiApiKey;

    @Resource
    private ChatHistoryService chatHistoryService;
    @Resource
    private ChatMessageService chatMessageService;
    @Resource
    private AsyncLLMService asyncLLMService;
    @Resource
    private DigitalHumanService digitalHumanService;
    @Resource
    private RedisCache redisCache;
    @Resource
    private DigitalHumanKimiFileDao digitalHumanKimiFileDao;

    @PostConstruct
    public void validateKimiConfigAtStartup() {
        runtimeApiKey = StringUtils.isEmpty(kimiApiKey) ? DEFAULT_API_KEY : kimiApiKey;
        if (StringUtils.isEmpty(runtimeApiKey)) {
            log.warn("[kimi] 未配置 chatbot.llm.kimi.api-key（或环境变量 KIMI_API_KEY），Kimi 通道将不可用");
            return;
        }
        log.info("[kimi] Kimi API Key 配置加载完成");
    }

    private static String requireApiKey() {
        if (StringUtils.isEmpty(runtimeApiKey)) {
            throw new IllegalStateException("Kimi API Key 未配置，请设置 chatbot.llm.kimi.api-key 或环境变量 KIMI_API_KEY");
        }
        return runtimeApiKey;
    }

    public static ChatCompletionResponse getAsyncStream(ChatCompletionRequest messageRequest) {
        KimiClient client = new KimiClient(requireApiKey());
        AtomicReference<ChatCompletionResponse> chatCompletionResponse = new AtomicReference<>(new ChatCompletionResponse());
        CountDownLatch countDownLatch = new CountDownLatch(1);
        try {
            client.chatCompletionStream(messageRequest).subscribe(
                    streamResponse -> {
                        if (streamResponse.getChoices().isEmpty()) {
                            log.info("{}finish getChoices 空: {}", StreamLogTags.PREFIX, streamResponse);
                            return;
                        }
                        for (ChatCompletionStreamChoice choice : streamResponse.getChoices()) {
                            if ("-1".equals(chatCompletionResponse.get().getId())) {
                                chatCompletionResponse.get().setId(streamResponse.getId());
                                chatCompletionResponse.get().setObject("chat.completion");
                                chatCompletionResponse.get().setCreated(streamResponse.getCreated());
                                chatCompletionResponse.get().setModel(streamResponse.getModel());
                                ChatCompletionMessage message = new ChatCompletionMessage(choice.getDelta().getRole(), choice.getDelta().getContent());
                                List<ChatCompletionChoice> choices = List.of(new ChatCompletionChoice(choice.getIndex(), message, choice.getFinishReason()));
                                chatCompletionResponse.get().setChoices(choices);
                            }
                            if (null != choice.getDelta() && null != choice.getDelta().getContent()) {
                                chatCompletionResponse.get().getChoices().getFirst().getMessage().setContent(chatCompletionResponse.get().getChoices().getFirst().getMessage().getContent().concat(choice.getDelta().getContent()));
                            }
                            String finishReason = choice.getFinishReason();
                            if (finishReason != null) {
                                log.info("{}finish reason: {},{}", StreamLogTags.PREFIX, finishReason, streamResponse);
                                chatCompletionResponse.get().getChoices().getFirst().setFinishReason(finishReason);
                                chatCompletionResponse.get().setUsage(choice.getUsage());
                                continue;
                            }
                            log.info("{}【kimi】返回：{}", StreamLogTags.PREFIX, choice.getDelta().getContent());
                        }
                    },
                    error -> {
                        log.info("【kimi】流式返回错误：{}", error.toString());
                        countDownLatch.countDown();
                    },
                    () -> {
                        log.info("{}【kimi】流式返回结束-complete", StreamLogTags.PREFIX);
                        countDownLatch.countDown();
                    }
            );
        } catch (Exception e) {
            log.error("【kimi】流式请求异常：{}", e.getMessage());
            countDownLatch.countDown();
        }
        try {
            countDownLatch.await();
        } catch (InterruptedException e) {
            log.error("【kimi】线程异常：{}", e.getMessage());
        }
        log.info("{}【kimi】最后返回：{}", StreamLogTags.PREFIX, chatCompletionResponse.get());
        return chatCompletionResponse.get();
    }

    public static ChatCompletionResponse chatCompletion(ChatCompletionRequest messageRequest) {
        KimiClient client = new KimiClient(requireApiKey());
        try {
            ChatCompletionResponse chatCompletionResponse = client.chatCompletion(messageRequest);
//            log.info("【kimi】整体返回：{}", chatCompletionResponse.toString());
            log.info("【kimi】整体返回结束");
            return chatCompletionResponse;
        } catch (Exception e) {
            log.error("【kimi】请求异常:{}", e.getMessage());
        }
        return null;
    }

    @Override
    @Async("asyncServiceExecutor")
    public void getAsyncStreamByChatChannel(WebhookVo webhookVo, ChatCompletionRequest chatCompletionRequest, BotChannel botChannel, DigitalHuman digitalHuman) {
        //1 校验api_key 为配置
        log.info("【Kimi模型流式调用-chatChannel】:时间【{}】：通道名：{},轮次：{}, digitalHumanAppKey:{}", webhookVo.getTs(), botChannel.getName(), webhookVo.getMessageRound(), digitalHuman.getAppKey());
        if (StringUtils.isEmpty(digitalHuman.getAppKey())) {
            String content = "请为数字人配置好，独立的API_KEY后继续使用！";
            //"异常回复"
            runNextStepMessageByChannel(webhookVo, CallbackType.GENERATING, Scope.USER, ContentType.TEXT.getCode(), content, 0, SSEChannel.CHAT_BOT);
            runNextStepMessageByChannel(webhookVo, CallbackType.END, Scope.USER, ContentType.TEXT.getCode(),null, 0, SSEChannel.CHAT_BOT);
            runNextStepMessageByChannel(webhookVo, CallbackType.FINISH, Scope.USER, ContentType.TEXT.getCode(),null, 300, SSEChannel.CHAT_BOT);
            return;
        }
        KimiClient client = new KimiClient(digitalHuman.getAppKey());
        AtomicReference<ChatCompletionResponse> chatCompletionResponse = new AtomicReference<>(new ChatCompletionResponse());
        AtomicReference<Long> kimiTokens = new AtomicReference<>(0L);
        CountDownLatch countDownLatch = new CountDownLatch(1);
        try {
            client.chatCompletionStream(chatCompletionRequest).subscribe(
                    streamResponse -> {
                        if (streamResponse.getChoices().isEmpty()) {
                            log.info("{}finish getChoices 空: {}", StreamLogTags.PREFIX, streamResponse);
                            return;
                        }
                        for (ChatCompletionStreamChoice choice : streamResponse.getChoices()) {
                            if ("-1".equals(chatCompletionResponse.get().getId())) {
                                chatCompletionResponse.get().setId(streamResponse.getId());
                                chatCompletionResponse.get().setObject("chat.completion");
                                chatCompletionResponse.get().setCreated(streamResponse.getCreated());
                                chatCompletionResponse.get().setModel(streamResponse.getModel());
                                ChatCompletionMessage message = new ChatCompletionMessage(choice.getDelta().getRole(), choice.getDelta().getContent());
                                List<ChatCompletionChoice> choices = List.of(new ChatCompletionChoice(choice.getIndex(), message, choice.getFinishReason()));
                                chatCompletionResponse.get().setChoices(choices);
                            }
                            if (null != choice.getDelta() && null != choice.getDelta().getContent()) {
                                chatCompletionResponse.get().getChoices().getFirst().getMessage().setContent(chatCompletionResponse.get().getChoices().getFirst().getMessage().getContent().concat(choice.getDelta().getContent()));
                            }
                            String finishReason = choice.getFinishReason();
                            if (finishReason != null) {
                                log.info("{}finish reason: {},{}", StreamLogTags.PREFIX, finishReason, streamResponse);
                                chatCompletionResponse.get().getChoices().getFirst().setFinishReason(finishReason);
                                chatCompletionResponse.get().setUsage(choice.getUsage());
                                log.info("{}【kimi】返回-appkey:{}-token消耗：{}", StreamLogTags.PREFIX, digitalHuman.getAppKey(), choice.getUsage().toString());
                                if (null != choice.getUsage()) {
                                    kimiTokens.set(kimiTokens.get() + choice.getUsage().getTotalTokens());
                                }
                                continue;
                            }

                            // 生成信息发送
                            runNextStepMessageByChannel(webhookVo, CallbackType.GENERATING, Scope.USER, ContentType.MARKDOWN.getCode(), choice.getDelta().getContent(), 0, SSEChannel.CHAT_BOT);
                        }
                    },
                    error -> {
                        log.info("【kimi】流式返回错误：{}", error.toString());
                        countDownLatch.countDown();
                    },
                    () -> {
                        log.info("{}【kimi】流式返回结束-complete", StreamLogTags.PREFIX);
                        countDownLatch.countDown();
                    }
            );
        } catch (Exception e) {
            log.error("【kimi】流式请求异常：{}", e.getMessage());
            countDownLatch.countDown();
        }
        try {
            countDownLatch.await();
        } catch (InterruptedException e) {
            log.error("【kimi】线程异常：{}", e.getMessage());
        }
        //end 信息发送
        runNextStepMessageByChannel(webhookVo, CallbackType.END, Scope.USER, ContentType.TEXT.getCode(), null,0, SSEChannel.CHAT_BOT);
        //reply
        runNextStepMessageByChannel(webhookVo, CallbackType.REPLY, Scope.USER, ContentType.MARKDOWN.getCode(), chatCompletionResponse.get().getChoices().getFirst().getMessage().getContent(), 0, SSEChannel.CHAT_BOT);
        //finish
        runNextStepMessageByChannel(webhookVo, CallbackType.FINISH, Scope.USER, ContentType.TEXT.getCode(), null, 300, SSEChannel.CHAT_BOT);
        // 处理功能状态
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
        //2.3 回话消息处理、存储
        List<ChatCompletionMessage> history = redisCache.getCacheObject(RedisConstants.getKimiConversationKey(webhookVo.getConversationId()));
        if (null != chatCompletionResponse.get().getChoices()) {

        }
        if (null != history && !history.isEmpty()) {
            history.add(chatCompletionResponse.get().getChoices().getFirst().getMessage());
        } else {
            //补充问题及回复
            history = List.of(chatCompletionRequest.getMessages().getLast(), chatCompletionResponse.get().getChoices().getFirst().getMessage());
        }
        //缓存有效期10分钟
        redisCache.setCacheObject(RedisConstants.getKimiConversationKey(webhookVo.getConversationId()), history, 10L, TimeUnit.MINUTES);
        //2.4 一次问答结束入库
        HashMap<String, Long> tokens = new HashMap<>();
        tokens.put("kimi-" + digitalHuman.getAppKey(), kimiTokens.get());
        chatMessageService.asyncUpdateReplyToChatMessageHistory(webhookVo,
                chatCompletionResponse.get().getChoices().getFirst().getMessage().getContent(),
                ContentType.MARKDOWN.getCode(),
                tokens,
                null
        );
    }

    /**
     * kimi-核心对话1
     *
     * @param webhookVo             webhookVo
     * @param chatCompletionRequest 会话参数
     * @param botChannel            botChannel
     * @param digitalHuman          digitalHuman
     */
    @Override
    @Async("asyncServiceExecutor")
    public void asyncChatMessage(WebhookVo webhookVo, ChatCompletionRequest chatCompletionRequest, BotChannel botChannel, DigitalHuman digitalHuman) {
        log.info("【Kimi模型调用】:时间【{}】：通道名：{},轮次：{}, digitalHumanAppKey:{}", webhookVo.getTs(), botChannel.getName(), webhookVo.getMessageRound(), digitalHuman.getAppKey());
        // @逻辑补充humanCode
        JSONObject customs = webhookVo.getCustoms();
        customs.put("replyId", webhookVo.getQuestionId()+"_1");
        //1 校验api_key 为配置
        if (StringUtils.isEmpty(digitalHuman.getAppKey())) {
            // caption 回调
            String text = "请为数字人配置好，独立的API_KEY后继续使用！";
            asyncLLMService.sendModelReplyToZnt(ReplyData.handleReplyData(webhookVo, text, CallbackType.REPLY.getCode(), ContentType.MARKDOWN, customs));
            runStep(webhookVo, CallbackType.FINISH.getCode(), 600, 6, CallbackType.CAPTION.getCode());
            return;
        }
        //2.0 回复模式：
        if (!digitalHuman.getFlowReply()) {
            //完整回复
            completionCallBack(webhookVo, chatCompletionRequest, botChannel, digitalHuman, customs);
        } else {
            //流式回复
            streamCallBack(webhookVo, chatCompletionRequest, botChannel, digitalHuman, customs);
        }


    }

    /**
     * 完整回复 2024-12-24 09:51
     *
     * @param webhookVo             webhookVo
     * @param chatCompletionRequest chatCompletionRequest
     * @param botChannel            botChannel
     * @param digitalHuman          digitalHuman
     */
    public void completionCallBack(WebhookVo webhookVo, ChatCompletionRequest chatCompletionRequest, BotChannel botChannel, DigitalHuman digitalHuman, JSONObject customs) {
        //2 kimi 通道
        KimiClient client = new KimiClient(digitalHuman.getAppKey());
        try {
            //2.1 通道请求
            ChatCompletionResponse chatCompletionResponse = client.chatCompletion(chatCompletionRequest);
//            log.info("【kimi】整体返回：{}", chatCompletionResponse.toString());
            if (null != chatCompletionResponse
                    && null != chatCompletionResponse.getChoices()
                    && null != chatCompletionResponse.getChoices().getFirst()
                    && null != chatCompletionResponse.getChoices().getFirst().getMessage()
                    && StringUtils.isNotEmpty(chatCompletionResponse.getChoices().getFirst().getMessage().getContent())) {
                String reply = chatCompletionResponse.getChoices().getFirst().getMessage().getContent();
                //2.2 znt消息回调
                asyncLLMService.sendModelReplyToZnt(ReplyData.handleReplyData(webhookVo, reply, CallbackType.REPLY.getCode(), ContentType.MARKDOWN, customs));

                //reply
                runNextStepMessageByChannel(webhookVo, CallbackType.REPLY, Scope.USER, ContentType.MARKDOWN.getCode(), reply, 0, SSEChannel.CHAT_BOT);
                //finish
                runNextStepMessageByChannel(webhookVo, CallbackType.FINISH, Scope.USER, ContentType.TEXT.getCode(), null, 300, SSEChannel.CHAT_BOT);

                //2.3 回话消息处理、存储
                List<ChatCompletionMessage> histry = redisCache.getCacheObject(RedisConstants.getKimiRoundKey(webhookVo.getMessageRound(), webhookVo.getBoId()));
                if (null != histry) {
                    histry.add(chatCompletionResponse.getChoices().getFirst().getMessage());
                } else {
                    //补充问题及回复
                    histry = List.of(chatCompletionRequest.getMessages().getLast(), chatCompletionResponse.getChoices().getFirst().getMessage());
                }
                //2.4 一次问答结束入库
                List<ChatCompletionMessage> cur = List.of(chatCompletionRequest.getMessages().getLast(), chatCompletionResponse.getChoices().getFirst().getMessage());
                ChatHistory chatHistory = new ChatHistory(webhookVo.getMessageRound(), JSONObject.toJSONString(cur), digitalHuman.getRoleType());
                chatHistoryService.addChatHistory(chatHistory);
                //缓存有效期5分钟
                redisCache.setCacheObject(RedisConstants.getKimiRoundKey(webhookVo.getMessageRound(), webhookVo.getBoId()), histry, 5L, TimeUnit.MINUTES);
                log.info("【kimi】整体返回结束");
            } else {
                String text = "对不起，没能理解您的问题，请稍后再试！";
                asyncLLMService.sendModelReplyToZnt(ReplyData.handleReplyData(webhookVo, text, CallbackType.REPLY.getCode(), ContentType.MARKDOWN, customs));
                log.info("【kimi】整体返回内容异常");
            }

        } catch (Exception e) {
            log.error("【kimi】请求异常:{}", e.getMessage());
            String text = "对不起，没能理解您的问题，请稍后再试！";
            asyncLLMService.sendModelReplyToZnt(ReplyData.handleReplyData(webhookVo, text, CallbackType.REPLY.getCode(), ContentType.MARKDOWN, customs));
        }
        runStep(webhookVo, CallbackType.FINISH.getCode(), 600, 6, CallbackType.CAPTION.getCode());
    }

    /**
     * 2024-12-24 09:48
     * bypass 流式调用
     *
     * @param webhookVo             webhookVo
     * @param chatCompletionRequest chatCompletionRequest
     * @param botChannel            botChannel
     * @param digitalHuman          digitalHuman
     */
    public void streamCallBack(WebhookVo webhookVo, ChatCompletionRequest chatCompletionRequest, BotChannel botChannel, DigitalHuman digitalHuman, JSONObject customs) {
        //1 校验api_key 为配置
        log.info("【Kimi模型流式调用-chatChannel】:时间【{}】：通道名：{},轮次：{}, digitalHumanAppKey:{}", webhookVo.getTs(), botChannel.getName(), webhookVo.getMessageRound(), digitalHuman.getAppKey());
        KimiClient client = new KimiClient(digitalHuman.getAppKey());
        AtomicReference<ChatCompletionResponse> chatCompletionResponse = new AtomicReference<>(new ChatCompletionResponse());
        CountDownLatch countDownLatch = new CountDownLatch(1);
        try {
            client.chatCompletionStream(chatCompletionRequest).subscribe(
                    streamResponse -> {
                        if (streamResponse.getChoices().isEmpty()) {
                            log.info("{}finish getChoices 空: {}", StreamLogTags.PREFIX, streamResponse);
                            return;
                        }
                        for (ChatCompletionStreamChoice choice : streamResponse.getChoices()) {
                            if ("-1".equals(chatCompletionResponse.get().getId())) {
                                chatCompletionResponse.get().setId(streamResponse.getId());
                                chatCompletionResponse.get().setObject("chat.completion");
                                chatCompletionResponse.get().setCreated(streamResponse.getCreated());
                                chatCompletionResponse.get().setModel(streamResponse.getModel());
                                ChatCompletionMessage message = new ChatCompletionMessage(choice.getDelta().getRole(), choice.getDelta().getContent());
                                List<ChatCompletionChoice> choices = List.of(new ChatCompletionChoice(choice.getIndex(), message, choice.getFinishReason()));
                                chatCompletionResponse.get().setChoices(choices);
                            }
                            if (null != choice.getDelta() && null != choice.getDelta().getContent()) {
                                chatCompletionResponse.get().getChoices().getFirst().getMessage().setContent(chatCompletionResponse.get().getChoices().getFirst().getMessage().getContent().concat(choice.getDelta().getContent()));
                            }
                            String finishReason = choice.getFinishReason();
                            if (finishReason != null) {
                                log.info("{}finish reason: {},{}", StreamLogTags.PREFIX, finishReason, streamResponse);
                                chatCompletionResponse.get().getChoices().getFirst().setFinishReason(finishReason);
                                chatCompletionResponse.get().setUsage(choice.getUsage());
                                continue;
                            }
                            log.info("{}【kimi】返回：{}", StreamLogTags.PREFIX, choice.getDelta().getContent());
                            // 生成信息发送
                            runNextStepMessageByChannel(webhookVo, CallbackType.GENERATING, Scope.USER, ContentType.TEXT.getCode(), choice.getDelta().getContent(), 0, SSEChannel.BYPASS);
                        }
                    },
                    error -> {
                        log.info("【kimi】流式返回错误：{}", error.toString());
                        countDownLatch.countDown();
                    },
                    () -> {
                        log.info("{}【kimi】流式返回结束-complete", StreamLogTags.PREFIX);
                        countDownLatch.countDown();
                    }
            );
        } catch (Exception e) {
            log.error("【kimi】流式请求异常：{}", e.getMessage());
            countDownLatch.countDown();
        }
        try {
            countDownLatch.await();
        } catch (InterruptedException e) {
            log.error("【kimi】线程异常：{}", e.getMessage());
        }
        //end 信息发送
        runNextStepMessageByChannel(webhookVo, CallbackType.END, Scope.USER, ContentType.TEXT.getCode(), null, 0, SSEChannel.CHAT_BOT);
        runNextStepMessageByChannel(webhookVo, CallbackType.REPLY, Scope.USER, ContentType.MARKDOWN.getCode(), chatCompletionResponse.get().getChoices().getFirst().getMessage().getContent(), 0, SSEChannel.CHAT_BOT);
        runNextStepMessageByChannel(webhookVo, CallbackType.FINISH, Scope.USER, ContentType.TEXT.getCode(), null, 300, SSEChannel.CHAT_BOT);
        //2.3 回话消息处理、存储
        List<ChatCompletionMessage> history = redisCache.getCacheObject(RedisConstants.getKimiConversationKey(webhookVo.getConversationId()));
        if (null != history) {
            history.add(chatCompletionResponse.get().getChoices().getFirst().getMessage());
        } else {
            //补充问题及回复
            history = List.of(chatCompletionRequest.getMessages().getLast(), chatCompletionResponse.get().getChoices().getFirst().getMessage());
        }
        //缓存有效期10分钟
        redisCache.setCacheObject(RedisConstants.getKimiConversationKey(webhookVo.getConversationId()), history, 10L, TimeUnit.MINUTES);

    }

    /**
     * kimi-测试对话
     *
     * @param chatCompletionRequest chatCompletionRequest
     * @return SysResult
     */
    @Override
    public SysResult<?> chatMessage(ChatCompletionRequest chatCompletionRequest) {
        log.info("【kimi】模型调用:chatCompletionRequest-{}", chatCompletionRequest.toString());
        KimiClient client = new KimiClient(requireApiKey());
        String content = redisCache.getCacheObject("cplq79ucp7f3ocdtfpgg");
        if (null == content) {
            content = JSONObject.toJSONString(client.getFileContent("cplq79ucp7f3ocdtfpgg"));
            if (null != content) {
                redisCache.setCacheObject("cplq79ucp7f3ocdtfpgg", content);
            }
        }
        if (null != content) {
            chatCompletionRequest.getMessages().add(1, new ChatCompletionMessage(RoleEnum.system.name(), content));
        }
        return SysResult.success(getAsyncStream(chatCompletionRequest));
    }

    /**
     * 上传文件至kimi
     * {"id":"cpojaghkqq4g2lrv5fmg","object":"file","bytes":21641,"created_at":1718695234,"filename":"售前知识库问题清单.docx","purpose":"file-extract","status":"ok","status_details":""}
     * 逻辑：
     * 1、文件上传后 --->数字人文件新增或替换 一个数字人仅绑定一份文件
     * 2、替换：需旧文件删除
     *
     * @param file file
     * @param code code
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysResult<?> uploadFileToKimi(MultipartFile file, String code) {
        //0 校验数字人
        DigitalHuman digitalHuman = digitalHumanService.getPortalDigitalHumanByCode(code);
        if (null == digitalHuman || StringUtils.isEmpty(digitalHuman.getAppKey())) {
            return SysResult.fail("数字人不存在 || appkey未正确配置");
        }
        //1、文件校验 非pdf doc 图片的不可以上传 --现阶段主要是doc
        if (FilesUtils.isDoc(file) || FilesUtils.isPdf(file) || FilesUtils.isImage(file)) {
            KimiClient client = new KimiClient(digitalHuman.getAppKey());
            File localFile = FilesUtils.multipartFileToFile(file);
            String res = client.uploadFile(localFile);
            log.info("【kimi】上传文件-返回：{}", res);
            //错误：{"error":{"message":"The requested resource was not found","type":"resource_not_found_error"}}
            JSONObject v = JSONObject.parseObject(res);
            //删除本地文件
            boolean del = FilesUtils.deleteLocalFile(localFile.getPath());
            log.info("kimi上传本地文件删除:文件名={}，删除状态={}",file.getOriginalFilename(), del);
            if (v.containsKey("error")) {
                log.info("【kimi】上传错误：{}", res);
                return SysResult.fail(v.getJSONObject("error").getString("message"));
            }
            //正确：{"id":"cpojaghkqq4g2lrv5fmg","object":"file","bytes":21641,"created_at":1718695234,"filename":"售前知识库问题清单.docx","purpose":"file-extract","status":"ok","status_details":""}
            KimiFile kimiFile = JSONObject.parseObject(res, KimiFile.class);
            if (null != kimiFile) {
                // 数字人-kimi文件入库
                DigitalHumanKimiFile exist = digitalHumanKimiFileDao.selectByPrimaryKey(code);
                // 处理已有关系
                if (null != exist) {
                    //先删除业务库
                    digitalHumanKimiFileDao.deleteByPrimaryKey(code);
                    //再删除kimi 及 缓存
                    client.deleteFile(exist.getId());
                    redisCache.deleteObject(RedisConstants.getKimiFileContentKey(kimiFile.getId()));
                }
                //之后插入新关系
                DigitalHumanKimiFile cur = new DigitalHumanKimiFile();
                cur.setCode(code);
                cur.setId(kimiFile.getId());
                cur.setFilename(kimiFile.getFilename());
                cur.setFileinfo(res);
                int num = digitalHumanKimiFileDao.insertSelective(cur);
                if (num > 0) {
                    //缓存 content
                    String resContent = client.getFileContent(kimiFile.getId());
                    if (null != resContent) {
                        redisCache.setCacheObject(RedisConstants.getKimiFileContentKey(kimiFile.getId()), resContent, 180, TimeUnit.DAYS);
                    }
                    log.info("【kimi】文件-数字人关系新增成功：数字人code:{}，文件id:{}", code, kimiFile.getId());
                }
                return SysResult.success(kimiFile);
            }
            return SysResult.fail("【kimi】上传文件解析异常" + res);
        }
        return SysResult.fail("文件格式不正确！限定：pdf/doc/jpg");
    }

    /**
     * kimi 文件内容
     *
     * @param id kimi文件id
     */
    @Override
    public String getKimiFileContent(String id, String apiKey) {
        String content = redisCache.getCacheObject(RedisConstants.getKimiFileContentKey(id));
        if (null != content) {
            return content;
        }
        KimiClient client = new KimiClient(apiKey);
        String res = client.getFileContent(id);
        if (null == res) {
            return null;
        }
        redisCache.setCacheObject(RedisConstants.getKimiFileContentKey(id), res, 180, TimeUnit.DAYS);
        return res;
    }

    /**
     * kimi 文件详情
     *
     * @param id kimi文件id
     */
    @Override
    public KimiFile getKimiFileDetail(String id, String apiKey) {
        return null;
    }

    /**
     * kimi 文件列表
     */
    @Override
    public KimiFiles getKimiFilesList(String apiKey) {
        return null;
    }

    /**
     * kimi 删除文件
     *
     * @param id String id
     */
    @Override
    public String deleteKimiFile(String id, String apiKey) {
        KimiClient client = new KimiClient(apiKey);
        String res = client.deleteFile(id);
        redisCache.deleteObject(RedisConstants.getKimiFileContentKey(id));
        return res;
    }

    /**
     * 与数字人相关---------------------------------------开始-------------------------
     * kimi 删除数字人绑定的kimi文件
     *
     * @param code 数字人code
     */
    @Override
    public SysResult<?> getHumanKimiFile(String code) {
        DigitalHumanKimiFile res = digitalHumanKimiFileDao.selectByPrimaryKey(code);
        if (null != res) {
            return SysResult.success(res);
        }
        return SysResult.fail("此数字人没有绑定的已上传kimi的文件");
    }

    private void runStep(WebhookVo webhookVo, String text, long sleepTime, int step, String backType) {
        if (sleepTime > 0) {
            try {
                Thread.sleep(sleepTime);
            } catch (InterruptedException e) {
                log.error("线程休眠异常，阶段={},异常信息={}", step, e.getLocalizedMessage());
            }
        }
        ReplyData replyData = ReplyData.handleReplyData(webhookVo, text, backType);
        log.info("{}【kimi】step:{},问题：{},time:{}", StreamLogTags.PREFIX, step, webhookVo.getMessages().getTitle(), System.currentTimeMillis());
        if (CallbackType.FINISH.getCode().equals(text)) {
            //清理功能状态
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
        asyncLLMService.sendModelReplyToZnt(replyData);
    }

    /**
     * kimi 删除数字人kimi文件
     *
     * @param code 数字人code
     */
    @Override
    public SysResult<?> deleteDigitalHumanKimiFile(String code) {
        //0 校验数字人
        DigitalHuman digitalHuman = digitalHumanService.getPortalDigitalHumanByCode(code);
        if (null == digitalHuman || StringUtils.isEmpty(digitalHuman.getAppKey())) {
            return SysResult.fail("数字人不存在 || appkey未正确配置");
        }
        // 数字人-kimi文件入库
        DigitalHumanKimiFile exist = digitalHumanKimiFileDao.selectByPrimaryKey(code);
        // 处理已有关系
        if (null != exist) {
            //先删除业务库
            digitalHumanKimiFileDao.deleteByPrimaryKey(code);
            KimiClient client = new KimiClient(digitalHuman.getAppKey());
            //再删除kimi 及 缓存
            client.deleteFile(exist.getId());
            redisCache.deleteObject(RedisConstants.getKimiFileContentKey(exist.getId()));
        }
        return SysResult.success("已删除Kimi文件");
    }
}
