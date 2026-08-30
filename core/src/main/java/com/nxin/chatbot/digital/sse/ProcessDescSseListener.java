package com.nxin.chatbot.digital.sse;

import jakarta.annotation.Resource;
import org.redisson.api.listener.MessageListener;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

/**
 * 订阅 Redis topic，将生成结果推送到本实例持有的 SSE 连接。
 */
@Component
public class ProcessDescSseListener implements MessageListener<ProcessDescSseEvent> {

    private static final Logger logger = LoggerFactory.getLogger(ProcessDescSseListener.class);

    @Resource
    @Lazy
    private SseEmitterRegistry sseEmitterRegistry;

    @Override
    public void onMessage(CharSequence channel, ProcessDescSseEvent event) {
        if (event == null || event.getFunctionId() == null) {
            return;
        }
        logger.info("[process-desc-sse] redis receive channel={}, functionId={}",
            channel, event.getFunctionId());
        sseEmitterRegistry.dispatchFromRedis(event);
    }
}
