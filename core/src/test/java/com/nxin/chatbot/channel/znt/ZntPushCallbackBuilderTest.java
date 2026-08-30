package com.nxin.chatbot.channel.znt;

import com.nxin.chatbot.channel.znt.support.ZntPushCallbackBuilder;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.llm.domain.ReplyData;
import com.nxin.chatbot.llm.enums.ContentType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ZntPushCallbackBuilderTest {

    @Test
    void buildPushReply_defaultsTextTypeMarkdownAndStripsHtml() {
        DigitalHuman human = new DigitalHuman();
        human.setCode("dh-test");
        human.setAccountId(739L);
        human.setJid("jid-1");

        ReplyData reply = ZntPushCallbackBuilder.buildPushReply(
                human, 1787161L, "conv-1", "标题", "<p>hello</p>"
        );
        assertEquals(ContentType.MARKDOWN.getCode(), reply.getTextType());
        assertEquals("**标题**\n\nhello", reply.getText());
        assertEquals("conv-1", reply.getCustoms().getString("replyId"));
    }

    @Test
    void formatPushText_wrapsPlainContentAsMarkdown() {
        assertEquals("**标题**\n\nhello", ZntPushCallbackBuilder.formatPushText("标题", "hello"));
    }
}
