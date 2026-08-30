package com.nxin.chatbot.engram.support;

import com.nxin.chatbot.conversation.enums.MessageChannel;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

class EngramFeedbackIdSupportTest {

    @Test
    void resolveFeedbackId_chatBotUsesConversationId() {
        WebhookVo vo = new WebhookVo();
        vo.setMessageChannel(MessageChannel.CHAT_BOT.getCode());
        vo.setConversationId("conv-1");
        vo.setQuestionId("q-1");
        vo.setMessageRound("round-ignored");

        String feedbackId = EngramFeedbackIdSupport.resolveFeedbackId(vo);
        assertTrue(feedbackId.contains("conv-1"));
        assertTrue(feedbackId.contains("q-1"));
    }

    @Test
    void resolveFeedbackId_bypassUsesMessageRound() {
        WebhookVo vo = new WebhookVo();
        vo.setMessageChannel("znt");
        vo.setConversationId("conv-1");
        vo.setMessageRound("round-1");
        vo.setQuestionId("q-2");

        String feedbackId = EngramFeedbackIdSupport.resolveFeedbackId(vo);
        assertTrue(feedbackId.contains("round-1"));
        assertTrue(feedbackId.contains("q-2"));
    }
}
