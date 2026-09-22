package com.fip.chatbot.llm.openclaw.service;

import com.fip.chatbot.bot.domain.BotChannel;
import com.fip.chatbot.digital.domain.DigitalHuman;
import com.fip.chatbot.llm.service.channel.AbstractChannel;
import com.fip.chatbot.llm.openclaw.vo.OpenClawPendingItem;
import com.fip.chatbot.rasa.vo.WebhookVo;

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
