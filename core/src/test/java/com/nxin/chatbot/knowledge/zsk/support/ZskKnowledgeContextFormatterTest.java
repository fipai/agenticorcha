package com.nxin.chatbot.knowledge.zsk.support;

import com.nxin.chatbot.knowledge.zsk.model.ZskRetrieveChunk;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ZskKnowledgeContextFormatterTest {

    @Test
    void format_labelsChunksWithScoreAndSectionMarkers() {
        String text = ZskKnowledgeContextFormatter.format(List.of(
                ZskRetrieveChunk.of("kb-uuid", "doc-uuid", "退款须在7日内申请", 0.91, "embedding")
        ), 8000);

        assertTrue(text.contains(ZskKnowledgeContextFormatter.SECTION_HEADER));
        assertTrue(text.contains(ZskKnowledgeContextFormatter.SECTION_FOOTER));
        assertTrue(text.contains("[片段-1 | 相关度 0.91]"));
        assertTrue(text.contains("退款须在7日内申请"));
        assertTrue(text.contains("请勿向用户罗列来源编号"));
        assertFalse(text.contains("kb-uuid"));
    }

    @Test
    void format_respectsMaxChars() {
        String longContent = "A".repeat(500);
        String text = ZskKnowledgeContextFormatter.format(List.of(
                ZskRetrieveChunk.of("kb", "d1", longContent, 0.9, "embedding"),
                ZskRetrieveChunk.of("kb", "d2", longContent, 0.8, "embedding")
        ), 200);

        assertTrue(text.length() <= 250);
        assertTrue(text.contains("长度限制已省略") || text.contains("…"));
    }
}
