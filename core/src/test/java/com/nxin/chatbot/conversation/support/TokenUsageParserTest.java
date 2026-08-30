package com.nxin.chatbot.conversation.support;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.conversation.dto.TokenUsageDetail;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TokenUsageParserTest {

    private static final String ZXH2_PAYLOAD = """
            {
              "thread_id": "demo:bob:207f7ed6-7492-4e05-befc-8e8ce22e9d44",
              "model": "deepseek-v4-flash",
              "request": {
                "input_tokens": 7372,
                "output_tokens": 38,
                "total_tokens": 7410,
                "cache_hit_tokens": 7296,
                "cache_miss_tokens": 76,
                "cache_write_tokens": 0
              },
              "session": {
                "input_tokens": 9999,
                "output_tokens": 9999,
                "total_tokens": 19998
              }
            }
            """;

    @Test
    void parseTokenUsageEvent_zxh2FlatRoot_usesRequestOnlyAndIgnoresSession() {
        JSONObject root = JSONObject.parseObject("""
                {
                  "type": "token_usage",
                  "request": {
                    "input_tokens": 4936,
                    "output_tokens": 326,
                    "total_tokens": 5262,
                    "cache_hit_tokens": 3200,
                    "cache_miss_tokens": 1736,
                    "cache_write_tokens": 0
                  },
                  "session": {
                    "input_tokens": 11651,
                    "output_tokens": 1355,
                    "total_tokens": 13006
                  },
                  "model": "deepseek-v4-flash",
                  "thread_id": "1282123:message-round:test"
                }
                """);
        TokenUsageDetail detail = TokenUsageParser.parseTokenUsageEvent(root, "fallback-model", "zxh2");
        assertNotNull(detail);
        assertEquals("deepseek-v4-flash", detail.getModelName());
        assertEquals("1282123:message-round:test", detail.getThreadId());
        assertEquals(4936L, detail.getInputTokens());
        assertEquals(326L, detail.getOutputTokens());
        assertEquals(5262L, detail.getTotalTokens());
        assertEquals(3200L, detail.getCacheHitTokens());
        assertEquals(1736L, detail.getCacheMissTokens());
        assertEquals(0L, detail.getCacheWriteTokens());
        assertEquals("zxh2", detail.getChannelSource());
    }

    @Test
    void parsePayload_zxh2_usesRequestOnlyAndModelField() {
        TokenUsageDetail detail = TokenUsageParser.parsePayload(ZXH2_PAYLOAD, "fallback-model", "zxh2");
        assertNotNull(detail);
        assertEquals("deepseek-v4-flash", detail.getModelName());
        assertEquals("demo:bob:207f7ed6-7492-4e05-befc-8e8ce22e9d44", detail.getThreadId());
        assertEquals(7372L, detail.getInputTokens());
        assertEquals(38L, detail.getOutputTokens());
        assertEquals(7410L, detail.getTotalTokens());
        assertEquals(7296L, detail.getCacheHitTokens());
        assertEquals(76L, detail.getCacheMissTokens());
        assertEquals(0L, detail.getCacheWriteTokens());
        assertEquals("zxh2", detail.getChannelSource());
    }

    @Test
    void parsePayload_fastChannel_usesModelNameAlias() {
        String payload = """
                {
                  "model_name": "qwen3.7-max",
                  "thread_id": "cf413705-2155-448d-a932-ccae595da4a1",
                  "request": {"input_tokens": 1027, "output_tokens": 13, "total_tokens": 1040}
                }
                """;
        TokenUsageDetail detail = TokenUsageParser.parsePayload(payload, "breeding", "fast");
        assertNotNull(detail);
        assertEquals("qwen3.7-max", detail.getModelName());
        assertEquals(1027L, detail.getInputTokens());
        assertEquals(13L, detail.getOutputTokens());
        assertEquals(1040L, detail.getTotalTokens());
        assertEquals(0L, detail.getCacheHitTokens());
    }

    @Test
    void parsePayload_blankPayload_returnsNull() {
        assertNull(TokenUsageParser.parsePayload("", "m", "zxh2"));
        assertNull(TokenUsageParser.parsePayload(null, "m", "zxh2"));
    }

    @Test
    void fromLegacyTokenTotal_mapsModelToTotal() {
        Map<String, Long> legacy = new HashMap<>();
        legacy.put("glm-4", 100L);
        List<TokenUsageDetail> list = TokenUsageParser.fromLegacyTokenTotal(legacy, "zxh2");
        assertEquals(1, list.size());
        assertEquals("glm-4", list.get(0).getModelName());
        assertEquals(100L, list.get(0).getTotalTokens());
    }

    @Test
    void fromOpenClawUsage_parsesFlatUsageObject() {
        JSONObject usage = new JSONObject();
        usage.put("input_tokens", 81633);
        usage.put("output_tokens", 2077);
        usage.put("total_tokens", 23756);
        TokenUsageDetail detail = TokenUsageParser.fromOpenClawUsage(usage, "openclaw", "conv-1");
        assertNotNull(detail);
        assertEquals("openclaw", detail.getModelName());
        assertEquals("conv-1", detail.getThreadId());
        assertEquals(81633L, detail.getInputTokens());
        assertEquals(2077L, detail.getOutputTokens());
        assertEquals(23756L, detail.getTotalTokens());
        assertEquals("openclaw", detail.getChannelSource());
    }

    @Test
    void isTokenUsageEvent_acceptsTypeOrEvent() {
        assertTrue(TokenUsageParser.isTokenUsageEvent("token_usage", null));
        assertTrue(TokenUsageParser.isTokenUsageEvent(null, "token_usage"));
    }
}
