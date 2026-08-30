package com.nxin.chatbot.sse.listener;

import com.nxin.chatbot.sse.controller.SseEmitterServer;
import com.nxin.chatbot.sse.entity.PublishDTO;
import com.nxin.chatbot.sse.support.SseMessageDispatchSupport;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.listener.MessageListener;
import org.springframework.stereotype.Component;

/**
 * 签到监听
 *
 * @author slj
 * @date 2022/09/26 16:17
 **/
@Slf4j
@Component
@RequiredArgsConstructor
public class LLMMessageListener implements MessageListener<PublishDTO> {
    @Override
    public void onMessage(CharSequence channel, PublishDTO msg) {
        SseMessageDispatchSupport.dispatch(SseEmitterServer.onlineUserEmitters, msg, "LLMMessageListener");
    }
}
