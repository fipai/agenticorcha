package com.nxin.chatbot.enterprise.support;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EnterpriseChannelDesensitizeSupportTest {

    @Test
    void shortSecretFullyMasked() {
        assertEquals("********", EnterpriseChannelDesensitizeSupport.maskSecret("abc"));
        assertEquals("********", EnterpriseChannelDesensitizeSupport.maskSecret("12345678"));
    }

    @Test
    void longSecretKeepsPrefixSuffix() {
        String masked = EnterpriseChannelDesensitizeSupport.maskSecret("abcdefghijklmnop");
        assertTrue(masked.startsWith("abcd"));
        assertTrue(masked.endsWith("mnop"));
        assertTrue(masked.contains("*"));
    }

    @Test
    void blankPassthrough() {
        assertNull(EnterpriseChannelDesensitizeSupport.maskSecret(null));
        assertEquals("", EnterpriseChannelDesensitizeSupport.maskSecret(""));
    }
}
