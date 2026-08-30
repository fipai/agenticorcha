package com.nxin.chatbot.llm.service.channel;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.chatbot.common.properties.ZntChatProperties;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.llm.domain.*;
import com.nxin.chatbot.llm.enums.CallbackType;
import com.nxin.chatbot.llm.service.LLMChannel;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.common.entity.SysResult;
import com.nxin.common.utils.HttpClientService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import jakarta.annotation.Resource;

import java.util.ArrayList;
import java.util.List;

/**
 * 解答型-通道直接对接大模型
 *
 * @author slj
 * @date 2023/08/25 09:50
 **/
@Service
@Slf4j
public class AnswerChannel extends AbstractChannel implements LLMChannel {

    @Resource
    private ZntChatProperties zntChatProperties;


    /**
     * 核心：会话接口
     *
     * @param webhookVo webhookVo
     * @return SysResult
     */
    @Override
    public SysResult<?> webhook(WebhookVo webhookVo, DigitalHuman digitalHuman, BotChannel botChannel) {
        //1、组合参数
        AnswerParams answerParams = handleParams(webhookVo, digitalHuman);
        //2、发送请求
        String host = botChannel.getHost();
        String path = botChannel.getPath();
        String result = HttpClientService.doPostJson(host + path, null, JSON.toJSONString(answerParams));
        log.info("【webhook】:【{}】：通道名：{},参数：{}", webhookVo.getTs(), botChannel.getName(), answerParams);
        //3、组合结果
        List<ReplyData> res = handleResult(result, webhookVo);
        return SysResult.success(res);
    }

    /**
     * 处理返回结果
     *
     * @param result    回复
     * @param webhookVo 参数
     * @return 结果
     */
    public List<ReplyData> handleResult(String result, WebhookVo webhookVo) {
        List<ReplyData> res = new ArrayList<>(1);
        ReplyData replyData = new ReplyData();
        JSONObject custom = getCustoms(webhookVo);
        replyData.setCustoms(custom);
        replyData.setRecipient_id(webhookVo.getSender());
        replyData.setType(CallbackType.REPLY.getCode());
        replyData.setMessageRound(webhookVo.getMessageRound());
        replyData.setQuestionId(webhookVo.getQuestionId());
        if (StringUtils.isNotEmpty(result)) {
            /**
             * {"model":"chatllama2-6b","object":"chat.completion","choices":[{"index":0,"message":{"role":"assistant","content":"很抱歉，作为人工智能助手，我无法直接访问或查看您的考勤数据。考勤数据通常是由您的雇主或雇主授权的第三方公司进行管理和跟踪的。您可以咨询您的雇主或同事，以获取有关考勤数据的更多信息。"},"finish_reason":"stop"}],"created":1693989617}
             */
            AnswerResult answerResult = JSONObject.parseObject(result, AnswerResult.class);
            replyData.setText(answerResult.getChoices().get(0).getMessage().getContent());
        } else {
            replyData.setText("模型正在努力生成.....请稍后在试！");
        }
        res.add(replyData);
        return res;
    }

    private AnswerParams handleParams(WebhookVo webhookVo, DigitalHuman digitalHuman) {
        AnswerParams answerParams = new AnswerParams();
        // 1、聊天记录
        List<UserChats> userChats = zntChatProperties.getChatHistory(webhookVo, 2);
        // 2、组合数据
        answerParams.setMessages(userChats);
        answerParams.setModel(digitalHuman.getModelName());
        answerParams.setTemperature(digitalHuman.getTemperature());
        answerParams.setMax_length("500");
        return answerParams;
    }

    /**
     * 2 核心接口-chatbot 通道
     * @param webhookVo    入参
     * @param digitalHuman 数字人参数
     * @param botChannel   通道参数
     */
    @Override
    public void webhookChatChannel(WebhookVo webhookVo, DigitalHuman digitalHuman, BotChannel botChannel) {
        log.info(this.getClass().getName());
    }
}
