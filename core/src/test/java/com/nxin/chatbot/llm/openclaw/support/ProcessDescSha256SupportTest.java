package com.nxin.chatbot.llm.openclaw.support;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Date;
import org.junit.jupiter.api.Test;

class ProcessDescSha256SupportTest {

    @Test
    void resolveSourceUpdatedAt_usesMaxDetailAndProperty() {
        Date detail = new Date(1_000L);
        Date property = new Date(2_000L);
        assertEquals(property, ProcessDescSha256Support.resolveSourceUpdatedAt(detail, property));
    }

    @Test
    void resolveSourceUpdatedAt_fallsBackWhenOneSideNull() {
        Date detail = new Date(3_000L);
        assertEquals(detail, ProcessDescSha256Support.resolveSourceUpdatedAt(detail, null));
        assertEquals(detail, ProcessDescSha256Support.resolveSourceUpdatedAt(null, detail));
    }

    @Test
    void resolveSourceUpdatedAt_bothNullUsesEpoch() {
        assertEquals(ProcessDescSha256Support.epochSourceUpdatedAt(),
            ProcessDescSha256Support.resolveSourceUpdatedAt(null, null));
    }

    @Test
    void isSourceNotAdvanced_whenUnchanged() {
        Date ts = new Date(5_000L);
        assertTrue(ProcessDescSha256Support.isSourceNotAdvanced(ts, ts));
    }

    @Test
    void isSourceNotAdvanced_whenAdvanced() {
        Date oldTs = new Date(1_000L);
        Date newTs = new Date(2_000L);
        assertFalse(ProcessDescSha256Support.isSourceNotAdvanced(newTs, oldTs));
    }

    @Test
    void sha256Hex_isDeterministic() {
        String first = ProcessDescSha256Support.sha256Hex("abc");
        String second = ProcessDescSha256Support.sha256Hex("abc");
        assertEquals(first, second);
        assertEquals(64, first.length());
    }
}
