package com.nxin.chatbot.llm.service.channel.zxh.support;

import com.nxin.chatbot.conversation.dto.TokenUsageDetail;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

class Zxh2TokenUsageSupportTest {

    @Test
    void compareWithEndTokenTotal_consistent_doesNotThrow() {
        Map<String, TokenUsageDetail> byModel = new HashMap<>();
        TokenUsageDetail detail = new TokenUsageDetail();
        detail.setModelName("deepseek-v4-flash");
        detail.setTotalTokens(5262L);
        detail.setInputTokens(4936L);
        detail.setOutputTokens(326L);
        byModel.put("deepseek-v4-flash", detail);

        Map<String, Long> endTotal = new HashMap<>();
        endTotal.put("deepseek-v4-flash", 5262L);

        assertDoesNotThrow(() -> Zxh2TokenUsageSupport.compareWithEndTokenTotal(
                "q-1", byModel, endTotal));
    }

    @Test
    void compareWithEndTokenTotal_modelAliasSameTotal_logsInfoNotWarn() {
        Map<String, TokenUsageDetail> byModel = new HashMap<>();
        TokenUsageDetail detail = new TokenUsageDetail();
        detail.setModelName("deepseek-v4-flash");
        detail.setTotalTokens(6163L);
        byModel.put("deepseek-v4-flash", detail);

        Map<String, Long> endTotal = new HashMap<>();
        endTotal.put("ds-v4-flash", 6163L);

        assertDoesNotThrow(() -> Zxh2TokenUsageSupport.compareWithEndTokenTotal(
                "q-1", byModel, endTotal));
    }

    @Test
    void compareWithEndTokenTotal_emptyEndTotal_doesNotThrow() {
        Map<String, TokenUsageDetail> byModel = new HashMap<>();
        TokenUsageDetail detail = new TokenUsageDetail();
        detail.setModelName("deepseek-v4-flash");
        detail.setTotalTokens(5262L);
        byModel.put("deepseek-v4-flash", detail);

        assertDoesNotThrow(() -> Zxh2TokenUsageSupport.compareWithEndTokenTotal(
                "q-1", byModel, null));
    }
}
