package com.nxin.chatbot.conversation.service;

import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.common.entity.UserVo;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

public interface ConversationBypassService {

    /**
     * 1 核心对话接口-旁路通道
     */
    SseEmitter bypassWebhook(WebhookVo webhookVo, UserVo userVo);
}
