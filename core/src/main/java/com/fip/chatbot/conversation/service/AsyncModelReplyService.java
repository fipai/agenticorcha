package com.fip.chatbot.conversation.service;

import com.fip.chatbot.llm.domain.ReplyData;
import com.fip.chatbot.rasa.vo.WebhookVo;

import java.util.List;

public interface AsyncModelReplyService {
    void replyModel(WebhookVo webhookVo);

    void replyStreamModel(WebhookVo webhookVo);

    void replyStreamModelWithText(WebhookVo webhookVo);
}
