package com.nxin.chatbot.conversation.support;

import com.nxin.chatbot.conversation.domain.ChatMessageConversation;
import com.nxin.chatbot.conversation.domain.ChatMessageHistory;
import com.nxin.chatbot.conversation.domain.ChatMessageToken;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConversationOrgAttrsSupportTest {

    @Test
    void applyFromWebhook_writesEnterpriseAndGroupId() {
        ChatMessageHistory history = new ChatMessageHistory();
        WebhookVo vo = new WebhookVo();
        vo.setEnterpriseId(" 10001 ");
        vo.setGroupId("99");

        ConversationOrgAttrsSupport.applyFromWebhook(history, vo);

        assertEquals("10001", history.getEnterpriseId());
        assertEquals("99", history.getGroupId());
    }

    @Test
    void applyFromWebhook_blankBecomesZero() {
        ChatMessageHistory history = new ChatMessageHistory();
        WebhookVo vo = new WebhookVo();
        vo.setEnterpriseId("");
        vo.setGroupId(null);

        ConversationOrgAttrsSupport.applyFromWebhook(history, vo);

        assertEquals("0", history.getEnterpriseId());
        assertEquals("0", history.getGroupId());
    }

    @Test
    void applyFromConversation_setsEnterpriseOnly() {
        ChatMessageHistory history = new ChatMessageHistory();
        ChatMessageConversation conversation = new ChatMessageConversation();
        conversation.setEnterpriseId("20002");

        ConversationOrgAttrsSupport.applyFromConversation(history, conversation);

        assertEquals("20002", history.getEnterpriseId());
        assertEquals("0", history.getGroupId());
    }

    @Test
    void applyToToken_prefersWebhookOverHistory() {
        ChatMessageToken row = new ChatMessageToken();
        WebhookVo vo = new WebhookVo();
        vo.setEnterpriseId("e-vo");
        vo.setGroupId("g-vo");
        ChatMessageHistory history = new ChatMessageHistory();
        history.setEnterpriseId("e-his");
        history.setGroupId("g-his");

        ConversationOrgAttrsSupport.applyToToken(row, vo, history, true);

        assertEquals("e-vo", row.getEnterpriseId());
        assertEquals("g-vo", row.getGroupId());
    }

    @Test
    void applyToToken_updateOnlyFillsUnset() {
        ChatMessageToken row = new ChatMessageToken();
        row.setEnterpriseId("keep");
        row.setGroupId("0");
        WebhookVo vo = new WebhookVo();
        vo.setEnterpriseId("new-e");
        vo.setGroupId("new-g");

        ConversationOrgAttrsSupport.applyToToken(row, vo, null, false);

        assertEquals("keep", row.getEnterpriseId());
        assertEquals("new-g", row.getGroupId());
    }

    @Test
    void fillHistoryIfBlank_onlyWhenUnset() {
        ChatMessageHistory history = new ChatMessageHistory();
        history.setEnterpriseId("0");
        history.setGroupId("already");
        WebhookVo vo = new WebhookVo();
        vo.setEnterpriseId("e1");
        vo.setGroupId("g1");

        assertTrue(ConversationOrgAttrsSupport.fillHistoryIfBlank(history, vo));
        assertEquals("e1", history.getEnterpriseId());
        assertEquals("already", history.getGroupId());
        assertFalse(ConversationOrgAttrsSupport.fillHistoryIfBlank(history, vo));
    }
}
