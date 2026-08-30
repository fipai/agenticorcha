package com.nxin.chatbot.digital.support;

import org.junit.jupiter.api.Test;

import java.util.Base64;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProcessDescTarSupportTest {

    private static final int MAX_BYTES = 20 * 1024 * 1024;

    @Test
    void validateForManageImport_okForValidBase64() {
        String base64Tar = Base64.getEncoder().encodeToString("demo-tar".getBytes());
        Optional<String> err = ProcessDescTarSupport.validateForManageImport(base64Tar, MAX_BYTES);
        assertTrue(err.isEmpty());
    }

    @Test
    void validateForManageImport_failWhenBlank() {
        Optional<String> err = ProcessDescTarSupport.validateForManageImport("  ", MAX_BYTES);
        assertTrue(err.isPresent());
        assertEquals("技能包不能为空", err.get());
    }

    @Test
    void validateForManageImport_failWhenInvalidBase64() {
        Optional<String> err = ProcessDescTarSupport.validateForManageImport("not-base64!!!", MAX_BYTES);
        assertTrue(err.isPresent());
        assertEquals("技能包格式无效", err.get());
    }

    @Test
    void validateForManageImport_failWhenExceedsMaxBytes() {
        byte[] large = new byte[MAX_BYTES + 1];
        String base64Tar = Base64.getEncoder().encodeToString(large);
        Optional<String> err = ProcessDescTarSupport.validateForManageImport(base64Tar, MAX_BYTES);
        assertTrue(err.isPresent());
        assertEquals("技能包大小不能超过20MB", err.get());
    }
}
