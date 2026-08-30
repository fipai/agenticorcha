package com.nxin.chatbot.sse.support;

import com.nxin.chatbot.llm.enums.CallbackType;
import com.nxin.chatbot.sse.entity.PublishDTO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Map;

@Slf4j
public final class SseMessageDispatchSupport {

    private SseMessageDispatchSupport() {
    }

    public static void dispatch(Map<String, SseEmitter> emitters, PublishDTO msg, String logTag) {
        String target = msg.getTarget();
        if (!emitters.containsKey(target)) {
            return;
        }
        SseEmitter emitter = emitters.get(target);
        try {
            emitter.send(msg.getContent());
            if (CallbackType.FINISH.getCode().equals(msg.getContent().getEvent())) {
                Thread.sleep(300);
                emitter.complete();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.info("[{}] 发送LLM信息被中断：{}", logTag, target, e);
        } catch (Exception e) {
            log.info("[{}] 发送LLM信息失败：{}，用户可能已下线", logTag, target);
        }
    }
}
