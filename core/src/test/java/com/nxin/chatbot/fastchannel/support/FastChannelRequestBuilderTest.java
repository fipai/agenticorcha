package com.nxin.chatbot.fastchannel.support;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.chatbot.llm.fastchannel.support.FastChannelRequestBuilder;
import com.nxin.chatbot.llm.fastchannel.support.FastChannelSkillResolver;
import com.nxin.chatbot.rasa.vo.Messages;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FastChannelRequestBuilderTest {

    @Mock
    private FastChannelSkillResolver fastChannelSkillResolver;

    @InjectMocks
    private FastChannelRequestBuilder builder;

    @Test
    void buildRequestBody_mapsCoreFieldsAndKnowledge() {
        FastChannelTestLog.printCase("知识库字段映射");

        WebhookVo webhookVo = new WebhookVo();
        webhookVo.setConversationId("conv-1");
        webhookVo.setBoId("1673225");
        Messages messages = new Messages();
        messages.setTitle("如何学习文字");
        webhookVo.setMessages(messages);
        webhookVo.setMsgInput("""
                {"datasetToken":"token","knowledge_base_ids":["kb1"],"knowledge_ids":["k1"],"deepThinking":1}
                """);

        BotChannel botChannel = new BotChannel();
        botChannel.setModelName("breeding");

        JSONObject body = builder.buildRequestBody(webhookVo, botChannel);
        FastChannelTestLog.printBuiltMapping(webhookVo, botChannel, body, builder.resolveUserToken(webhookVo.getMsgInput()));

        assertEquals("如何学习文字", body.getString("message"));
        assertEquals("conv-1", body.getString("conversation_id"));
        assertEquals("1673225", body.getString("user_id"));
        assertTrue(body.getBoolean("thinking"));
        assertTrue(body.getBoolean("use_kb"));
        assertEquals(10, body.getIntValue("match_count"));
        assertEquals("breeding", body.getString("agent_id"));
        assertFalse(body.containsKey("skills"));
    }

    @Test
    void buildRequestBody_resolvesSkillFromAtSkillId() {
        FastChannelTestLog.printCase("@技能 atSkillId → skills 映射");

        when(fastChannelSkillResolver.resolveSkillParamByAtSkillId("116"))
                .thenReturn(Optional.of("perm-skill-external-id"));

        WebhookVo webhookVo = new WebhookVo();
        Messages messages = new Messages();
        messages.setTitle("问题");
        webhookVo.setMessages(messages);
        webhookVo.setMsgInput("{\"atSkillId\":\"116\"}");

        JSONObject body = builder.buildRequestBody(webhookVo, new BotChannel());
        System.out.println("[返回] requestBody=" + body.toJSONString());

        assertEquals(1, body.getJSONArray("skills").size());
        assertEquals("perm-skill-external-id", body.getJSONArray("skills").getString(0));
    }

    @Test
    void buildRequestBody_thinkingFromDeepThinking() {
        WebhookVo on = new WebhookVo();
        on.setMessages(new Messages());
        on.getMessages().setTitle("q");
        on.setMsgInput("{\"deepThinking\":1}");
        assertTrue(builder.buildRequestBody(on, new BotChannel()).getBooleanValue("thinking"));

        WebhookVo off = new WebhookVo();
        off.setMessages(new Messages());
        off.getMessages().setTitle("q");
        off.setMsgInput("{\"deepThinking\":0}");
        assertFalse(builder.buildRequestBody(off, new BotChannel()).getBooleanValue("thinking"));
    }

    @Test
    void buildRequestBody_imageOnlyForImageAttachments() {
        WebhookVo imageVo = new WebhookVo();
        Messages imageMsg = new Messages();
        imageMsg.setFileType("image");
        imageMsg.setFileUrl("https://example.com/a.jpg");
        imageMsg.setTitle("q");
        imageVo.setMessages(imageMsg);
        assertEquals("https://example.com/a.jpg", builder.buildRequestBody(imageVo, new BotChannel()).getString("image"));

        WebhookVo pdfVo = new WebhookVo();
        Messages pdfMsg = new Messages();
        pdfMsg.setFileType("pdf");
        pdfMsg.setFileUrl("https://example.com/a.pdf");
        pdfMsg.setTitle("q");
        pdfVo.setMessages(pdfMsg);
        assertFalse(builder.buildRequestBody(pdfVo, new BotChannel()).containsKey("image"));
    }

    @Test
    void resolveUserToken_readsDatasetToken() {
        assertEquals("abc", builder.resolveUserToken("{\"datasetToken\":\"abc\"}"));
        assertNull(builder.resolveUserToken("{}"));
    }
}
