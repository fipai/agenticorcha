package com.nxin.chatbot.conversation.service.impl;

import com.nxin.chatbot.conversation.enums.MessageChannel;
import com.nxin.chatbot.conversation.service.AsyncModelReplyService;
import com.nxin.chatbot.conversation.service.ChatMessageService;
import com.nxin.chatbot.llm.domain.ReplyData;
import com.nxin.chatbot.llm.enums.CallbackType;
import com.nxin.chatbot.llm.enums.ContentType;
import com.nxin.chatbot.llm.service.AsyncLLMService;
import com.nxin.chatbot.llm.service.ModelDataService;
import com.nxin.chatbot.llm.service.channel.AbstractChannel;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.chatbot.sse.entity.Scope;
import com.nxin.chatbot.sse.enums.SSEChannel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import jakarta.annotation.Resource;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 异步模板回复
 *
 * @author slj
 * @date 2023/11/06 15:33
 **/
@Service
public class AsyncModelReplyServiceImpl extends AbstractChannel implements AsyncModelReplyService {

    private static final Logger logger = LoggerFactory.getLogger(AsyncModelReplyServiceImpl.class);
    @Resource
    private AsyncLLMService asyncLLMService;
    @Resource
    private ModelDataService modelDataService;
    @Resource
    private ChatMessageService chatMessageService;

    /**
     * 模板回复
     *
     * @param webhookVo webhookVo
     */
    @Override
    @Async("asyncServiceExecutor")
    public void replyModel(WebhookVo webhookVo) {
        //1.问题解析中....
        runStep(webhookVo, "问题解析中....", 500, 1, CallbackType.CAPTION.getCode());
        //2.方案执行中...
        runStep(webhookVo, "方案执行中...", 1000, 2, CallbackType.CAPTION.getCode());
        //3.信息检索中...
        runStep(webhookVo, "信息检索中...", 1300, 3, CallbackType.CAPTION.getCode());
        //4.回复生成中...
        runStep(webhookVo, "回复生成中...", 1500, 4, CallbackType.CAPTION.getCode());
        //5. reply
        runStep(webhookVo, "...", 500, 5, CallbackType.REPLY.getCode());
        //6. finish
        runStep(webhookVo, "finish", 600, 6, CallbackType.CAPTION.getCode());
    }

    /**
     * 流式 模版回复 2025-05-16
     *
     * @param webhookVo webhookVo
     */
    @Override
    @Async("asyncServiceExecutor")
    public void replyStreamModel(WebhookVo webhookVo) {
        //1、获取问题答案
        String text = modelDataService.getStreamModelCacheData().getString(webhookVo.getMessages().getTitle());
        if (null == text) {
            text = "服务繁忙，请稍后再试！";
        }
        doReply(webhookVo, text);
    }



    @Override
    @Async("asyncServiceExecutor")
    public void replyStreamModelWithText(WebhookVo webhookVo) {
        doReply(webhookVo, webhookVo.getMessages().getTitle());
    }

    private void doReply(WebhookVo webhookVo, String text) {
        SSEChannel sseChannel = SSEChannel.getChannel(webhookVo.getSseChannel());
        //2、流式回复
        if (text.length() > 25) {
            //切割发送
            split(text, 25).forEach(item -> {
                runNextStepMessageByChannel(webhookVo, CallbackType.GENERATING, Scope.USER, ContentType.TEXT.getCode(), item, 300, sseChannel);
            });
        } else {
            runNextStepMessageByChannel(webhookVo, CallbackType.GENERATING, Scope.USER, ContentType.TEXT.getCode(), text, 300, sseChannel);
        }
        runNextStepMessageByChannel(webhookVo, CallbackType.END, Scope.USER, ContentType.TEXT.getCode(), null, 300, sseChannel);
        runNextStepMessageByChannel(webhookVo, CallbackType.REPLY, Scope.USER, ContentType.MARKDOWN.getCode(), text, 300, sseChannel);
        runNextStepMessageByChannel(webhookVo, CallbackType.FINISH, Scope.USER, ContentType.TEXT.getCode(), null, 300, sseChannel);

        chatMessageService.asyncUpdateReplyToChatMessageHistory(webhookVo, text, ContentType.MARKDOWN.getCode(), null, null);
        if (sseChannel.equals(SSEChannel.BYPASS)) {
            runStepReplyZnt(webhookVo, text, 300, 6, CallbackType.REPLY.getCode(), "ZXH2.0");
            runStepReplyZnt(webhookVo, CallbackType.FINISH.getCode(), 300, 6, CallbackType.CAPTION.getCode(), "ZXH2.0");
        }
    }

    /**
     * 将字符串按指定长度分割
     *
     * @param input     需要分割的原始字符串
     * @param chunkSize 每个分块的长度（必须为正数）
     * @return 分割后的字符串列表，如果输入为空返回空列表
     */
    public static List<String> split(String input, int chunkSize) {
        if (input == null || input.isEmpty() || chunkSize <= 0) {
            return Collections.emptyList();
        }

        List<String> chunks = new ArrayList<>();
        int totalLength = input.length();

        for (int i = 0; i < totalLength; i += chunkSize) {
            int endIndex = Math.min(i + chunkSize, totalLength);
            chunks.add(input.substring(i, endIndex));
        }

        return chunks;
    }

    private void runStep(WebhookVo webhookVo, String text, long sleepTime, int step, String backType) {
        try {
            Thread.sleep(sleepTime);
        } catch (InterruptedException e) {
            logger.error("线程休眠异常，阶段={},异常信息={}", step, e.getLocalizedMessage());
        }
        if (backType.equals(CallbackType.REPLY.getCode())) {
            text = modelDataService.getModelCacheData().getString(webhookVo.getMessages().getTitle());
        }
        ReplyData replyData = ReplyData.handleReplyData(webhookVo, text, backType);
        logger.info("【模板回复】step:{},问题：{},time:{}", step, webhookVo.getMessages().getTitle(), System.currentTimeMillis());
        if (webhookVo.getMessageChannel().equals(MessageChannel.CHAT_BOT.getCode())) {
            logger.info("text:{}", text);
//            PublishDTO publishDTO = new PublishDTO();
//            publishDTO.setTitle(webhookVo.getMessages().getTitle());
//            publishDTO.setContent(JSONObject.toJSONString(replyData));

        } else if (webhookVo.getMessageChannel().equals(MessageChannel.ZNT.getCode())) {
            asyncLLMService.sendModelReplyToZnt(replyData);
        }

    }

}
