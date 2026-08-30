package com.nxin.chatbot.conversation.service;

import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.common.entity.SysResult;
import com.nxin.common.entity.UserVo;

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
