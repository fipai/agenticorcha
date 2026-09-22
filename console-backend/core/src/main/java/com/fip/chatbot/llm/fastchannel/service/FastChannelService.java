package com.fip.chatbot.llm.fastchannel.service;

import com.fip.chatbot.bot.domain.BotChannel;
import com.fip.chatbot.digital.domain.DigitalHuman;
import com.fip.chatbot.llm.service.channel.AbstractChannel;
import com.fip.chatbot.rasa.vo.WebhookVo;

public interface FastChannelService {

    void streamChat(AbstractChannel channel, WebhookVo webhookVo, DigitalHuman digitalHuman, BotChannel botChannel);
}
