package com.nxin.chatbot.engram.support;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.engram.config.EngramProperties;
import com.nxin.chatbot.engram.domain.AiBrainAdaptedMemory;
import com.nxin.chatbot.engram.domain.MemorySchemaVersion;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class AiBrainRecallAdapterTest {

    private AiBrainRecallAdapter adapter;

    @BeforeEach
    void setUp() {
        EngramProperties properties = new EngramProperties();
        properties.getAiBrain().setSoulPromptBlockKeys(List.of("behavior_rules"));
        adapter = new AiBrainRecallAdapter(properties);
    }

    @Test
    void adapt_mapsRecallToAiBrainV1Structure() {
        JSONObject data = JSONObject.parseObject("""
            {
              "conversation": {"id": "brain-conv-1"},
              "recall": {
                "profile": "经营负责人",
                "behavior_rules": ["- 先说明数据口径"],
                "memory_prefix": "【长期记忆】",
                "memories": [{"text": "用户负责三个猪场", "kind": "identity"}],
                "prompt_blocks": [
                  {"key": "behavior_rules", "title": "准则", "content": "- 先说明数据口径", "priority": 90},
                  {"key": "long_term_memory", "title": "长期记忆", "content": "【长期记忆】", "priority": 70}
                ]
              }
            }
            """);

        AiBrainAdaptedMemory adapted = adapter.adapt(data);

        assertEquals("brain-conv-1", adapted.getBrainConversationId());
        assertEquals(MemorySchemaVersion.AI_BRAIN_V1, adapted.getUserSoul().getString("schema_version"));
        assertEquals("经营负责人", adapted.getUserSoul().getString("profile"));
        assertEquals(1, adapted.getUserSoul().getJSONArray("behavior_rules").size());
        assertEquals(1, adapted.getUserSoul().getJSONArray("prompt_blocks").size());
        assertEquals("behavior_rules", adapted.getUserSoul().getJSONArray("prompt_blocks").getJSONObject(0).getString("key"));

        assertEquals(MemorySchemaVersion.AI_BRAIN_V1, adapted.getUserMemory().getString("schema_version"));
        assertEquals("【长期记忆】", adapted.getUserMemory().getString("memory_prefix"));
        assertEquals(1, adapted.getUserMemory().getJSONArray("memories").size());
        assertEquals(1, adapted.getUserMemory().getJSONArray("prompt_blocks").size());
        assertEquals("long_term_memory",
            adapted.getUserMemory().getJSONArray("prompt_blocks").getJSONObject(0).getString("key"));
    }

    @Test
    void adapt_nullData_returnsEmptyStructure() {
        AiBrainAdaptedMemory adapted = adapter.adapt(null);
        assertNotNull(adapted.getUserSoul());
        assertNotNull(adapted.getUserMemory());
        assertEquals(MemorySchemaVersion.AI_BRAIN_V1, adapted.getUserSoul().getString("schema_version"));
        assertEquals(0, adapted.getUserMemory().getJSONArray("prompt_blocks").size());
    }
}
