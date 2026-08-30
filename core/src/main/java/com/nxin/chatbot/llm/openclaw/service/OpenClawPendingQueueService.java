package com.nxin.chatbot.llm.openclaw.service;

import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.llm.openclaw.vo.OpenClawPendingItem;
import com.nxin.chatbot.rasa.vo.WebhookVo;

import java.util.function.Consumer;

public interface OpenClawPendingQueueService {

    void enqueue(String userDomainKey, String gatewayUserId, WebhookVo webhookVo, DigitalHuman digitalHuman, BotChannel botChannel);

    void consumeSequential(String userDomainKey, Consumer<OpenClawPendingItem> handler);

    Integer resolveSystemIdFromPending(String userDomainKey);
}
