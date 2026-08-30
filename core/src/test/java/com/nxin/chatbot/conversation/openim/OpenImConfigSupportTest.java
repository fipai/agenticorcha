package com.nxin.chatbot.conversation.openim;

import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OpenImConfigSupportTest {

    @Test
    void parse_whenMsgInputHasConsultGroupAi_returnsConfig() {
        String msgInput = "{\"openIm\":{\"appId\":4,\"bizType\":\"consult_group_ai\",\"bizId\":\"C-006\",\"target\":{\"kind\":\"im_group\",\"id\":\"4_g1\"}}}";
        Optional<OpenImConfig> cfg = OpenImConfigSupport.parse(msgInput);
        assertTrue(cfg.isPresent());
        assertEquals(4, cfg.get().getAppId());
        assertEquals("consult_group_ai", cfg.get().getBizType());
        assertEquals("C-006", cfg.get().getBizId());
        assertEquals("4_g1", cfg.get().getTarget().getId());
    }

    @Test
    void parse_whenMsgInputBlank_returnsEmpty() {
        assertTrue(OpenImConfigSupport.parse(null).isEmpty());
        assertTrue(OpenImConfigSupport.parse("").isEmpty());
        assertTrue(OpenImConfigSupport.parse("{}").isEmpty());
    }
}
