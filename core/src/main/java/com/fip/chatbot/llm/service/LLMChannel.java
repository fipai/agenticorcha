package com.fip.chatbot.llm.service;

import com.fip.chatbot.bot.domain.BotChannel;
import com.fip.chatbot.digital.domain.DigitalHuman;
import com.fip.chatbot.digital.domain.function.FunctionSkillMetaInfo;
import com.fip.chatbot.rasa.vo.WebhookVo;
import com.fip.common.entity.SysResult;

/**
 * 模型通道
 *
 * @author slj
 * @date 2023/08/25 09:45
 **/
public interface LLMChannel {

    public static final String DEEP_THINK_TAG = "\\n\\n<think_deeply>\\n\\n";
    public static final String DEEP_THINK_TAG_END = "\\n\\n</think_deeply>\\n\\n";



    /**
     * 核心：会话接口
     *
     * @param webhookVo webhookVo
     * @return SysResult
     */
    SysResult<?> webhook(WebhookVo webhookVo, DigitalHuman digitalHuman, BotChannel botChannel);

    /**
     * 核心：  会话接口 -ChatChannel 聊天通道
     * @param webhookVo     webhookVo
     * @param digitalHuman  digitalHuman
     * @param botChannel    botChannel
     */
    void webhookChatChannel(WebhookVo webhookVo, DigitalHuman digitalHuman, BotChannel botChannel);


}
