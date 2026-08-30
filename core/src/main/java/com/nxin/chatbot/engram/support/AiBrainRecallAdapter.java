package com.nxin.chatbot.engram.support;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.engram.config.EngramProperties;
import com.nxin.chatbot.engram.domain.AiBrainAdaptedMemory;
import com.nxin.chatbot.engram.domain.MemorySchemaVersion;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 将 AI Brain {@code POST /brain/external/memory/recall} 的 {@code data} 适配为 {@code ai-brain-v1} 结构。
 */
@Component
public class AiBrainRecallAdapter {

    private final EngramProperties properties;

    public AiBrainRecallAdapter(EngramProperties properties) {
        this.properties = properties;
    }

    public AiBrainAdaptedMemory adapt(JSONObject apiData) {
        if (apiData == null || apiData.isEmpty()) {
            return empty();
        }
        JSONObject recall = apiData.getJSONObject("recall");
        if (recall == null) {
            recall = new JSONObject();
        }
        JSONObject history = apiData.getJSONObject("history");
        JSONObject conversation = apiData.getJSONObject("conversation");
        String brainConversationId = conversation == null ? null : conversation.getString("id");

        JSONArray allBlocks = recall.getJSONArray("prompt_blocks");
        List<JSONObject> soulBlocks = new ArrayList<>();
        List<JSONObject> memoryBlocks = new ArrayList<>();
        partitionPromptBlocks(allBlocks, soulBlocks, memoryBlocks);

        JSONObject userSoul = new JSONObject();
        userSoul.put("schema_version", MemorySchemaVersion.AI_BRAIN_V1);
        userSoul.put("profile", recall.getString("profile"));
        userSoul.put("behavior_rules", copyArray(recall.getJSONArray("behavior_rules")));
        userSoul.put("prompt_blocks", toJsonArray(soulBlocks));

        JSONObject userMemory = new JSONObject();
        userMemory.put("schema_version", MemorySchemaVersion.AI_BRAIN_V1);
        userMemory.put("memory_prefix", nullToEmpty(recall.getString("memory_prefix")));
        userMemory.put("memories", copyArray(recall.getJSONArray("memories")));
        userMemory.put("prompt_blocks", toJsonArray(memoryBlocks));
        if (properties.getRecall().isIncludeHistory() && history != null && !history.isEmpty()) {
            userMemory.put("history", history);
        }

        return new AiBrainAdaptedMemory(userSoul, userMemory, brainConversationId);
    }

    private void partitionPromptBlocks(JSONArray allBlocks, List<JSONObject> soulBlocks, List<JSONObject> memoryBlocks) {
        if (allBlocks == null || allBlocks.isEmpty()) {
            return;
        }
        Set<String> soulKeys = new HashSet<>(properties.getAiBrain().getSoulPromptBlockKeys());
        List<JSONObject> sorted = new ArrayList<>();
        for (int i = 0; i < allBlocks.size(); i++) {
            JSONObject block = allBlocks.getJSONObject(i);
            if (block != null) {
                sorted.add(block);
            }
        }
        sorted.sort(Comparator.comparingInt(AiBrainRecallAdapter::blockPriority).reversed());
        for (JSONObject block : sorted) {
            String key = block.getString("key");
            if (key != null && soulKeys.contains(key)) {
                soulBlocks.add(block);
            } else {
                memoryBlocks.add(block);
            }
        }
    }

    private static int blockPriority(JSONObject block) {
        Integer priority = block.getInteger("priority");
        return priority == null ? 0 : priority;
    }

    private static JSONArray copyArray(JSONArray source) {
        if (source == null || source.isEmpty()) {
            return new JSONArray();
        }
        JSONArray copy = new JSONArray(source.size());
        copy.addAll(source);
        return copy;
    }

    private static JSONArray toJsonArray(List<JSONObject> blocks) {
        JSONArray array = new JSONArray(blocks.size());
        array.addAll(blocks);
        return array;
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private static AiBrainAdaptedMemory empty() {
        JSONObject soul = new JSONObject();
        soul.put("schema_version", MemorySchemaVersion.AI_BRAIN_V1);
        soul.put("profile", null);
        soul.put("behavior_rules", new JSONArray());
        soul.put("prompt_blocks", new JSONArray());

        JSONObject memory = new JSONObject();
        memory.put("schema_version", MemorySchemaVersion.AI_BRAIN_V1);
        memory.put("memory_prefix", "");
        memory.put("memories", new JSONArray());
        memory.put("prompt_blocks", new JSONArray());
        return new AiBrainAdaptedMemory(soul, memory, null);
    }
}
