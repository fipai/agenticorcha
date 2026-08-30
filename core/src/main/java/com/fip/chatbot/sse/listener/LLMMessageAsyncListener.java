package com.nxin.chatbot.sse.listener;

import com.nxin.chatbot.llm.enums.CallbackType;
import com.nxin.chatbot.sse.controller.SseEmitterAsyncServer;
import com.nxin.chatbot.sse.entity.PublishDTO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.listener.MessageListener;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * 异步消息通道监听
 *
 * @author slj
 * @date 2025/12/22 14:32
 **/
@Slf4j
@Component
@RequiredArgsConstructor
public class LLMMessageAsyncListener implements MessageListener<PublishDTO> {
    @Override
    public void onMessage(CharSequence channel, PublishDTO msg) {
//        log.info("LLMMessageListener------------》收到LLM消息：{}", msg);
        String target = msg.getTarget();
        // 如果目标发送用户存在于当前实例
        if (SseEmitterAsyncServer.onlineUserEmitters.containsKey(target)) {
            SseEmitter emitter = SseEmitterAsyncServer.onlineUserEmitters.get(target);
            try {
                emitter.send(msg.getContent());
//                log.info("[LLMMessageListener] SSE 发送信息成功！id = {} , message: {} ", msg.getTarget(), msg.getContent());
                if (msg.getContent().getEvent().equals(CallbackType.FINISH.getCode())){
                    Thread.sleep(300);
                    emitter.complete();
                }
//                Boolean res = SseEmitterServer.publicMsg(msg);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                log.info("[LLMMessageListener] 发送LLM信息被中断：{}", target, e);
            } catch (Exception e) {
                log.info("[LLMMessageListener] 发送LLM信息失败：{}，用户可能已下线", target);
            }
        }
    }
}
