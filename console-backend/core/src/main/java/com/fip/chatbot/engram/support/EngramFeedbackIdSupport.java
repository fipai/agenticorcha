package com.fip.chatbot.engram.support;

import com.fip.chatbot.common.utils.StringUtils;
import com.fip.chatbot.conversation.enums.MessageChannel;
import com.fip.chatbot.llm.domain.LLMCallback;
import com.fip.chatbot.rasa.vo.WebhookVo;

/**
 * 与 {@link com.fip.chatbot.llm.service.channel.Zxh2Channel} 一致的 feedback_id 口径。
 */
public final class EngramFeedbackIdSupport {

    private EngramFeedbackIdSupport() {
    }

    public static String resolveFeedbackId(WebhookVo webhookVo) {
        if (webhookVo == null) {
            return null;
        }
        if (MessageChannel.CHAT_BOT.getCode().equals(webhookVo.getMessageChannel())
            && StringUtils.isNotEmpty(webhookVo.getConversationId())) {
            return LLMCallback.concatFeedbackId(webhookVo.getConversationId(), webhookVo.getQuestionId());
        }
        return LLMCallback.concatFeedbackId(webhookVo.getMessageRound(), webhookVo.getQuestionId());
    }
}
