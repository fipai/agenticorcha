package com.nxin.chatbot.engram.support;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EngramLogSupportTest {

    @Test
    void maskAuthorization_hidesMiddle() {
        String masked = EngramLogSupport.maskAuthorization("Bearer eyJhbGciOiJIUzI1NiJ9.abcdefgh");
        assertTrue(masked.startsWith("Bearer eyJhbGci"));
        assertFalse(masked.contains("abcdefgh"));
    }

    @Test
    void previewJsonBody_truncatesLongAssistantMsg() {
        String body = "{\"user_msg\":\"hi\",\"assistant_msg\":\"" + "x".repeat(400) + "\"}";
        String preview = EngramLogSupport.previewJsonBody(body);
        assertTrue(preview.contains("len=400"));
    }
}
