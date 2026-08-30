package com.fip.chatbot.conversation.service;

import com.fip.chatbot.rasa.vo.WebhookVo;
import com.fip.common.entity.SysResult;
import com.fip.common.entity.UserVo;

/**
 * 会话服务 2023-7-13
 *
 * @author slj
 */
public interface ConversationService {


    /**
     * 1 核心会话
     * @param webhookVo 参数
     * @return 会话结果
     */
    SysResult<?> webhookConversation(WebhookVo webhookVo);



}
