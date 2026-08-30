package com.nxin.chatbot.conversation.support;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConversationTitleGenerateComponentTest {

    private final ConversationTitleGenerateComponent component = new ConversationTitleGenerateComponent();

    @Test
    void normalize_stripsMarkdownAndQuotes() {
        assertEquals("猪场出栏分析", component.normalize("```\n猪场出栏分析\n```"));
        assertEquals("今日猪价走势", component.normalize("\"今日猪价走势\""));
        assertEquals("闲聊天气", component.normalize("闲聊天气\n第二行不要"));
    }

    @Test
    void normalize_truncatesTo100() {
        String longTitle = "甲".repeat(120);
        String normalized = component.normalize(longTitle);
        assertEquals(100, normalized.length());
        assertTrue(normalized.startsWith("甲"));
    }
}
