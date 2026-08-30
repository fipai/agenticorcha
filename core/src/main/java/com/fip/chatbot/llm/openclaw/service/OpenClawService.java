package com.nxin.chatbot.llm.openclaw.service;

import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.llm.service.channel.AbstractChannel;
import com.nxin.chatbot.llm.openclaw.vo.OpenClawPendingItem;
import com.nxin.chatbot.rasa.vo.WebhookVo;

public interface OpenClawService {

    void streamChat(AbstractChannel channel,
                    WebhookVo webhookVo,
                    DigitalHuman digitalHuman,
                    BotChannel botChannel,
                    String baseUrl,
                    String apiKey,
                    String gatewayUserId);

    void streamFromPending(AbstractChannel channel, OpenClawPendingItem pendingItem, String baseUrl, String apiKey, String gatewayUserId);
}
