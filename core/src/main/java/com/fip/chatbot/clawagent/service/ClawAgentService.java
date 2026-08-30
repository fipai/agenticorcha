package com.nxin.chatbot.clawagent.service;

import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.llm.service.channel.AbstractChannel;
import com.nxin.chatbot.rasa.vo.WebhookVo;

public interface ClawAgentService {

    void streamChat(
            AbstractChannel channel,
            WebhookVo webhookVo,
            DigitalHuman digitalHuman,
            BotChannel botChannel
    );
}
