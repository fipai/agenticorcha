package com.nxin.chatbot.sensitiveWord.support;

import com.nxin.chatbot.conversation.domain.ChatMessageConversation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

class ModerationConfigResolverTest {

    @Test
    void resolveBoIdFromConversation_shouldPreferEntityUserId() {
        ChatMessageConversation conversation = new ChatMessageConversation();
        conversation.setUserId(1787161L);
        Map<String, Object> params = new HashMap<>();
        params.put("userId", 99999L);
        conversation.setParams(params);

        Assertions.assertEquals("1787161", ModerationConfigResolver.resolveBoIdFromConversation(conversation));
    }

    @Test
    void resolveBoIdFromConversation_shouldFallbackToParamsUserId() {
        ChatMessageConversation conversation = new ChatMessageConversation();
        Map<String, Object> params = new HashMap<>();
        params.put("userId", 99999L);
        conversation.setParams(params);

        Assertions.assertEquals("99999", ModerationConfigResolver.resolveBoIdFromConversation(conversation));
    }
}
