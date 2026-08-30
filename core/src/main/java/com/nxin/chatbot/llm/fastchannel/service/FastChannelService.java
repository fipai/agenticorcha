package com.nxin.chatbot.llm.fastchannel.service;

import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.llm.service.channel.AbstractChannel;
import com.nxin.chatbot.rasa.vo.WebhookVo;

public interface FastChannelService {

    void streamChat(AbstractChannel channel, WebhookVo webhookVo, DigitalHuman digitalHuman, BotChannel botChannel);
}
