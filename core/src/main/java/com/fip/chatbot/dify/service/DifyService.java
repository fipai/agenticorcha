package com.fip.chatbot.dify.service;

import com.fip.chatbot.bot.domain.BotChannel;
import com.fip.chatbot.dify.vo.MessageDify;
import com.fip.chatbot.digital.domain.DigitalHuman;
import com.fip.chatbot.rasa.vo.WebhookVo;
import com.fip.common.entity.SysResult;

public interface DifyService {
    /**
     * dify-对话
     *
     * @param messageDify messageDify
     * @return SysResult
     */
    SysResult<?> chatMessage(MessageDify messageDify) throws InterruptedException;

    /**
     * dify-核心对话
     *
     * @param webhookVo   webhookVo
     * @param messageDify 回话参数
     * @param botChannel  botChannel
     */
    void asyncChatMessage(WebhookVo webhookVo, MessageDify messageDify, BotChannel botChannel, DigitalHuman digitalHuman);
}
