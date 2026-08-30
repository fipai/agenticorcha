package com.nxin.chatbot.dify.listener;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.constants.ConstantDify;
import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.dify.vo.MessageDify;
import com.nxin.chatbot.digital.domain.function.FunctionDetail;
import com.nxin.chatbot.llm.domain.LLMCallback;
import com.nxin.chatbot.llm.domain.ReplyData;
import com.nxin.chatbot.llm.enums.CallbackType;
import com.nxin.chatbot.llm.enums.ContentType;
import com.nxin.chatbot.llm.service.AsyncLLMService;
import com.nxin.chatbot.llm.service.channel.DifyChannel;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import okhttp3.Response;
import okhttp3.sse.EventSource;
import okhttp3.sse.EventSourceListener;
import org.jetbrains.annotations.NotNull;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * 2024-06-14
 * 存在多线程不安全问题弃用
 */
@EqualsAndHashCode(callSuper = true)
@Slf4j
@Data
public class DifySSEListener extends EventSourceListener {

    @Getter
    private CountDownLatch countDownLatch = new CountDownLatch(1);
    private AsyncLLMService asyncLLMService;
    private MessageDify messageDify;
    private WebhookVo webhookVo;
    private RedisCache redisCache;

    public DifySSEListener() {
    }
    public DifySSEListener(WebhookVo webhookVo, MessageDify messageDify, AsyncLLMService asyncLLMService, RedisCache redisCache) {
        this.webhookVo = webhookVo;
        this.messageDify = messageDify;
        this.asyncLLMService = asyncLLMService;
        this.redisCache = redisCache;
    }

    /**
     * {@inheritDoc}
     * 建立sse连接
     */
    @Override
    public void onOpen(@NotNull final EventSource eventSource, @NotNull final Response response) {
        log.info("response={}", response);
//        if (rp != null) {
//            rp.setContentType("text/event-stream");
//            rp.setCharacterEncoding("UTF-8");
//            rp.setStatus(200);
//            log.info("建立sse连接..." + JSON.toJSONString(messageDify));
//        } else {
//            log.info("客户端非sse推送" + JSON.toJSONString(messageDify));
//        }
    }

    /**
     * 事件
     *
     * @param eventSource eventSource
     * @param id          id
     * @param type        type
     * @param data        data
     */
    @Override
    public void onEvent(@NotNull EventSource eventSource, String id, String type, @NotNull String data) {
        try {

            log.info("data={}", data);
            JSONObject eventData = JSONObject.parseObject(data);
            JSONObject customs = getCustoms(webhookVo);
            // workflow
            if (ConstantDify.NODE_FINISHED.equals(eventData.getString(ConstantDify.EVENT))) {
                String text = eventData.getJSONObject(ConstantDify.DATA).getString(ConstantDify.TITLE);
                if (!ConstantDify.START.equals(text)) {
                    // caption 回调
                    asyncLLMService.sendModelReplyToZnt(ReplyData.handleReplyData(webhookVo, text, CallbackType.CAPTION.getCode(), ContentType.MARKDOWN, customs));
                }
            }
            if (ConstantDify.WORKFLOW_FINISHED.equals(eventData.getString(ConstantDify.EVENT))) {
                String text = "";
                //"status": "succeeded" answer
                if (ConstantDify.SUCCEEDED.equals(eventData.getJSONObject(ConstantDify.DATA).getString(ConstantDify.STATUS))) {
                    text = eventData.getJSONObject(ConstantDify.DATA).getJSONObject(ConstantDify.OUTPUTS).getString(ConstantDify.ANSWER);
                }

                //"status": "failed" error
                if (ConstantDify.FAILED.equals(eventData.getJSONObject(ConstantDify.DATA).getString(ConstantDify.STATUS))) {
                    text = eventData.getJSONObject(ConstantDify.DATA).getString(ConstantDify.ERROR);
                }
                // reply 回调
                asyncLLMService.sendModelReplyToZnt(ReplyData.handleReplyData(webhookVo, text, CallbackType.REPLY.getCode(), ContentType.MARKDOWN, customs));
                String conversationId = eventData.getString(ConstantDify.CONVERSATION_ID);
                // coversation_id 有效时长
                String key = DifyChannel.getKey(webhookVo);
                redisCache.setCacheObject(key, conversationId, 10, TimeUnit.MINUTES);
                log.info("coversation_id:{}<---->key:{},", conversationId, key);
            }
            //agent
            if (ConstantDify.AGENT_THOUGHT.equals(eventData.getString(ConstantDify.EVENT))) {
                String tool = eventData.getString(ConstantDify.TOOL);
                if (StringUtils.isNotEmpty(tool)) {
                    asyncLLMService.sendModelReplyToZnt(ReplyData.handleReplyData(webhookVo, tool, CallbackType.CAPTION.getCode(), ContentType.MARKDOWN, customs));
                }
                String thought = eventData.getString(ConstantDify.THOUGHT);
                if (StringUtils.isNotEmpty(thought)) {
                    // reply 回调
                    asyncLLMService.sendModelReplyToZnt(ReplyData.handleReplyData(webhookVo, thought, CallbackType.REPLY.getCode(), ContentType.MARKDOWN, customs));
                    String conversationId = eventData.getString(ConstantDify.CONVERSATION_ID);
                    // coversation_id 有效时长
                    String key = RedisConstants.DIFY_CONVERSATION_ID_KEY + webhookVo.getMessageRound() + ":" + webhookVo.getBoId();
                    redisCache.setCacheObject(key, conversationId, 10, TimeUnit.MINUTES);
                    log.info("coversation_id:{}<---->key:{},", conversationId, key);
                }
            }

        } catch (RuntimeException e) {
            log.error("消息错误[" + JSON.toJSONString(data) + "]", e);
            countDownLatch.countDown();
            throw new RuntimeException(e);
        }

    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void onClosed(@NotNull final EventSource eventSource) {
        log.info("sse连接关闭:{}", messageDify.getConversation_id());
        // finish 回调
        runStep(webhookVo, "finish", 600, 6, CallbackType.CAPTION.getCode());
        countDownLatch.countDown();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void onFailure(@NotNull final EventSource eventSource, final Throwable t, final Response response) {
        log.error("使用事件源时出现异常... [参数：{}]...异常：{},Response={}", messageDify, t, response);
        runStep(webhookVo, "finish", 300, 6, CallbackType.CAPTION.getCode());
        countDownLatch.countDown();
    }


    private void runStep(WebhookVo webhookVo, String text, long sleepTime, int step, String backType) {
        try {
            Thread.sleep(sleepTime);
        } catch (InterruptedException e) {
            log.error("线程休眠异常，阶段={},异常信息={}", step, e.getLocalizedMessage());
        }

        ReplyData replyData = ReplyData.handleReplyData(webhookVo, text, backType);
        log.info("【dify】step:{},问题：{},time:{}", step, webhookVo.getMessages().getTitle(), System.currentTimeMillis());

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

    private JSONObject getCustoms(WebhookVo webhookVo) {
        String key = RedisConstants.getFeedbackIdKey(LLMCallback.concatFeedbackId(webhookVo.getMessageRound(), webhookVo.getQuestionId()));
        String value = redisCache.getCacheObject(key);
        log.info("[humanCode缓存-取]-{}-{}", key, value);
        // @逻辑补充humanCode
        JSONObject custom = new JSONObject();
        if (null != value) {
            String[] codeAndChannel= value.split("#");
            custom.put("humanCode", codeAndChannel[0]);
            custom.put("sseChannel", codeAndChannel[1]);
        }
        return custom;
    }

}

