package com.fip.chatbot.digital.service;

import com.fip.chatbot.digital.domain.DigitalHuman;
import com.fip.chatbot.digital.domain.DigitalHumanData;
import com.fip.chatbot.rasa.vo.WebhookVo;

/**
 * 异步数字人服务
 *
 * @author slj
 * @date 2023/08/31 15:06
 **/

public interface AsyncDigitalHumanService {

    void addChatNumByHumanId(DigitalHumanData digitalHumanData);


    /**
     * 緩存用戶聊天的机器人
     * @param webhookVo
     * @param digitalHuman
     */
    void cacheUserChatDigitalHuman(WebhookVo webhookVo, DigitalHuman digitalHuman);
}
