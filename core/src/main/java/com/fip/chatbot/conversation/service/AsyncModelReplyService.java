package com.nxin.chatbot.conversation.service;

import com.nxin.chatbot.llm.domain.ReplyData;
import com.nxin.chatbot.rasa.vo.WebhookVo;

import java.util.List;

public interface AsyncModelReplyService {
    void replyModel(WebhookVo webhookVo);

    void replyStreamModel(WebhookVo webhookVo);

    void replyStreamModelWithText(WebhookVo webhookVo);
}
