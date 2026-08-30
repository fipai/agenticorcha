package com.nxin.chatbot.rasa.vo;

import lombok.Data;

import java.util.List;

/**
 * Rasa对话参数类
 *
 * @author slj
 * @date 2023/07/24 15:47
 **/
@Data
public class Webhook {

    /**
     * 发送者
     */
    String sender;
    /**
     * 对话信息
     */
    String message;
    /**
     * events 参数
     * https://rasa.com/docs/rasa/pages/http-api#operation/addConversationTrackerEvents
     */
    List<Event> events;

    @Override
    public String toString() {
        return "Webhook{" +
                "sender='" + sender + '\'' +
                ", message='" + message + '\'' +
                ", events=" + events +
                '}';
    }
}
