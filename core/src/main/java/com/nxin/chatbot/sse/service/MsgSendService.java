package com.nxin.chatbot.sse.service;


import com.nxin.chatbot.sse.entity.PublishDTO;
import com.nxin.chatbot.sse.enums.SSEChannel;

/**
 * 消息推送
 *
 * @author slj
 */
public interface MsgSendService {
    /**
     * 消息推送
     *
     * @param publishDTO 消息体
     */
    void publishMessage(PublishDTO publishDTO, SSEChannel channel);
}
