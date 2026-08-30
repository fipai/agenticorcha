package com.nxin.chatbot.engram.support;

import com.alibaba.fastjson2.JSONObject;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EngramPromptInjectorTest {

    private final EngramPromptInjector injector = new EngramPromptInjector();

    @Test
    void applyToAgentData_putsSoulAndMemory() {
        JSONObject agentData = new JSONObject();
        agentData.put("role_name", "test");

        JSONObject soul = new JSONObject();
        soul.put("narrative", "profile");
        JSONObject memory = new JSONObject();
        memory.put("injected_text", "remember me");

        injector.applyToAgentData(agentData, soul, memory);

        assertEquals("test", agentData.getString("role_name"));
        assertEquals("profile", agentData.getJSONObject("user_soul").getString("narrative"));
        assertEquals("remember me", agentData.getJSONObject("user_memory").getString("injected_text"));
    }

    @Test
    void applyToAgentData_putsSchemaVersionForAiBrain() {
        JSONObject agentData = new JSONObject();
        JSONObject soul = new JSONObject();
        soul.put("schema_version", "ai-brain-v1");
        soul.put("profile", "p");
        JSONObject memory = new JSONObject();
        memory.put("schema_version", "ai-brain-v1");

        injector.applyToAgentData(agentData, soul, memory);

        assertEquals("ai-brain-v1", agentData.getString("schema_version"));
        assertEquals("p", agentData.getJSONObject("user_soul").getString("profile"));
    }

    @Test
    void userMemoryFromInjectedText_null_returnsEmptyInjectedText() {
        JSONObject memory = injector.userMemoryFromInjectedText(null);
        assertEquals("", memory.getString("injected_text"));
    }

    @Test
    void buildOpenClawSoulMemoryBlock_containsHeaderAndJson() {
        JSONObject soul = new JSONObject();
        soul.put("narrative", "profile");
        JSONObject memory = injector.userMemoryFromInjectedText("recall text");

        String block = injector.buildOpenClawSoulMemoryBlock(soul, memory);

        assertTrue(block.startsWith("【用户 Soul 与记忆（agent_data 语义，仅供模型遵循）】"));
        assertTrue(block.contains("\"user_soul\""));
        assertTrue(block.contains("\"user_memory\""));
        assertTrue(block.contains("profile"));
        assertTrue(block.contains("recall text"));
    }

    @Test
    void buildOpenClawSoulMemoryBlock_nullBoth_returnsNull() {
        assertEquals(null, injector.buildOpenClawSoulMemoryBlock(null, null));
    }
}
