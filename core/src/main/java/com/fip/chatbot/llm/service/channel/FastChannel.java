package com.nxin.chatbot.llm.service.channel;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.llm.fastchannel.service.FastChannelService;
import com.nxin.chatbot.llm.domain.ReplyData;
import com.nxin.chatbot.llm.enums.CallbackType;
import com.nxin.chatbot.llm.service.LLMChannel;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Lazy;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Slf4j
@Service("fastChannel")
public class FastChannel extends AbstractChannel implements LLMChannel {

    @Resource
    private FastChannelService fastChannelService;
    @Resource
    @Lazy
    private FastChannel self;

    @Override
    public SysResult<?> webhook(WebhookVo webhookVo, DigitalHuman digitalHuman, BotChannel botChannel) {
        List<ReplyData> res = new ArrayList<>(1);
        ReplyData replyData = new ReplyData();
        JSONObject customs = getCustoms(webhookVo);
        replyData.setCustoms(customs);
        replyData.setRecipient_id(webhookVo.getSender());
        replyData.setType(CallbackType.CAPTION.getCode());
        replyData.setMessageRound(webhookVo.getMessageRound());
        replyData.setQuestionId(webhookVo.getQuestionId());
        replyData.setText("模型开始生成中....");
        res.add(replyData);
        self.webhookChatChannel(webhookVo, digitalHuman, botChannel);
        return SysResult.success(res);
    }

    @Async("asyncServiceExecutor")
    @Override
    public void webhookChatChannel(WebhookVo webhookVo, DigitalHuman digitalHuman, BotChannel botChannel) {
        markChannelRequestStart(webhookVo, botChannel);
        log.info("[fastchannel] 开始对话 questionId={}, userId={}", webhookVo.getQuestionId(), webhookVo.getBoId());
        fastChannelService.streamChat(this, webhookVo, digitalHuman, botChannel);
    }
}
