package com.nxin.chatbot.conversation.job;

import com.nxin.chatbot.llm.support.ChannelReplyTimingSupport;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 超时未 FINISH 的耗时上下文兜底落库（多实例各扫本地 Map，DB uk_question_id 幂等）。
 */
@Slf4j
@Component
public class ReplyTimingTimeoutJob {

    @Resource
    private ChannelReplyTimingSupport channelReplyTimingSupport;

    @Scheduled(fixedDelayString = "${chatbot.reply-timing.scan-interval-ms:300000}")
    public void scanExpiredContexts() {
        int expired = channelReplyTimingSupport.expireStaleContexts();
        if (expired > 0) {
            log.info("[reply-timing] expired stale contexts count={}", expired);
        }
    }
}
