package com.nxin.chatbot.digital.support;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.nxin.chatbot.conversation.domain.ChatMessageHistory;
import com.nxin.chatbot.conversation.domain.ChatMessageToken;
import com.nxin.chatbot.digital.vo.ReplyTimingDetailVo;
import com.nxin.chatbot.llm.support.ReplyTimingContext;
import org.junit.jupiter.api.Test;

class ReplyTimingChannelEnrichSupportTest {

    @Test
    void enrichContext_fromHistoryRoleTypeAndTokenModel() {
        ReplyTimingContext ctx = new ReplyTimingContext("q1");

        ChatMessageHistory history = new ChatMessageHistory();
        history.setRoleType(6);

        ChatMessageToken token = new ChatMessageToken();
        token.setChannelSource("zxh2");
        token.setModelName("deep-think-model");

        ReplyTimingChannelEnrichSupport.enrichContext(ctx, history, token);

        assertEquals("zxh2", ctx.getChannelSource());
        assertEquals("deep-think-model", ctx.getChannelName());
    }

    @Test
    void enrichDetail_fillsMissingChannelFields() {
        ReplyTimingDetailVo vo = new ReplyTimingDetailVo();
        vo.setQuestionId("q2");

        ChatMessageHistory history = new ChatMessageHistory();
        history.setRoleType(6);

        ChatMessageToken token = new ChatMessageToken();
        token.setModelName("glm-4");

        ReplyTimingChannelEnrichSupport.enrichDetail(vo, history, token);

        assertEquals("zxh2", vo.getChannelSource());
        assertEquals("glm-4", vo.getChannelName());
    }
}
