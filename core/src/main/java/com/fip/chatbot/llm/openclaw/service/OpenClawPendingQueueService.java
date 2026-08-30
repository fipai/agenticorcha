package com.fip.chatbot.llm.openclaw.service;

import com.fip.chatbot.bot.domain.BotChannel;
import com.fip.chatbot.digital.domain.DigitalHuman;
import com.fip.chatbot.llm.openclaw.vo.OpenClawPendingItem;
import com.fip.chatbot.rasa.vo.WebhookVo;

import java.util.function.Consumer;

public interface OpenClawPendingQueueService {

    void enqueue(String userDomainKey, String gatewayUserId, WebhookVo webhookVo, DigitalHuman digitalHuman, BotChannel botChannel);

    void consumeSequential(String userDomainKey, Consumer<OpenClawPendingItem> handler);

    Integer resolveSystemIdFromPending(String userDomainKey);
}
