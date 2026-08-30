package com.fip.chatbot.llm.service.channel.zxh;

import com.alibaba.fastjson2.JSONObject;
import com.fip.chatbot.bot.domain.BotChannel;
import com.fip.chatbot.digital.domain.DigitalHuman;
import com.fip.chatbot.rasa.vo.WebhookVo;
import com.fip.chatbot.sse.enums.SSEChannel;

public interface ZXH2Service {

    void getAsyncStreamChatChannel(WebhookVo webhookVo, JSONObject params, BotChannel botChannel, DigitalHuman digitalHuman, SSEChannel sseChannel);
}
