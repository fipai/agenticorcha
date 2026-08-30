package com.nxin.chatbot.llm.service.channel.zxh;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.chatbot.sse.enums.SSEChannel;

public interface ZXH2Service {

    void getAsyncStreamChatChannel(WebhookVo webhookVo, JSONObject params, BotChannel botChannel, DigitalHuman digitalHuman, SSEChannel sseChannel);
}
