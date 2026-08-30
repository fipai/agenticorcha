package com.nxin.chatbot.conversation.service;

import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.common.entity.UserVo;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

public interface ConversationChatChannelService {

    /**
     * 1 核心对话接口-chatBot 通道
     * @param webhookVo 对话参数
     * @param userVo 用户信息
     * @return 对话信息
     */
    SseEmitter chatChannelWebhookConversation(WebhookVo webhookVo, UserVo userVo);
}
