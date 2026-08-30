package com.fip.chatbot.conversation.service;

import com.fip.chatbot.llm.support.ReplyTimingContext;
import com.fip.chatbot.rasa.vo.WebhookVo;

public interface ReplyTimingRecorder {

    void recordFinish(ReplyTimingContext context, long finishMs, String endEvent, String sseChannel, int timingStatus);

    void recordAbort(WebhookVo webhookVo, ReplyTimingContext context, long abortMs, int timingStatus);
}
