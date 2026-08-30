package com.nxin.chatbot.engram.support;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.utils.StringUtils;
import org.springframework.stereotype.Component;

/**
 * 将 Soul/Memory 写入 {@code agent_data.user_soul} / {@code user_memory}，
 * 或格式化为 OpenClaw {@code instructions} 文本块。
 */
@Component
public class EngramPromptInjector {

    private static final String OPENCLAW_SOUL_MEMORY_HEADER =
        "【用户 Soul 与记忆（agent_data 语义，仅供模型遵循）】";

    public void applyToAgentData(JSONObject agentData, JSONObject userSoul, JSONObject userMemory) {
        if (agentData == null) {
            return;
        }
        if (userSoul != null) {
            agentData.put("user_soul", userSoul);
        }
        if (userMemory != null) {
            agentData.put("user_memory", userMemory);
        }
        String schemaVersion = resolveSchemaVersion(userSoul, userMemory);
        if (StringUtils.isNotEmpty(schemaVersion)) {
            agentData.put("schema_version", schemaVersion);
        }
    }

    /**
     * OpenClaw instructions 前缀块；无参与内容时返回 {@code null}。
     */
    public String buildOpenClawSoulMemoryBlock(JSONObject userSoul, JSONObject userMemory) {
        JSONObject json = buildOpenClawSoulMemoryJson(userSoul, userMemory);
        if (json == null) {
            return null;
        }
        return OPENCLAW_SOUL_MEMORY_HEADER + "\n" + json.toJSONString() + "\n\n";
    }

    /** {@code {"user_soul":{...},"user_memory":{...}}}，字段语义与 ZXH2 agent_data 一致。 */
    public JSONObject buildOpenClawSoulMemoryJson(JSONObject userSoul, JSONObject userMemory) {
        if (userSoul == null && userMemory == null) {
            return null;
        }
        JSONObject wrapper = new JSONObject(2);
        wrapper.put("user_soul", userSoul != null ? userSoul : emptyUserSoul());
        wrapper.put("user_memory", userMemory != null ? userMemory : userMemoryFromInjectedText(""));
        String schemaVersion = resolveSchemaVersion(userSoul, userMemory);
        if (StringUtils.isNotEmpty(schemaVersion)) {
            wrapper.put("schema_version", schemaVersion);
        }
        return wrapper;
    }

    private static String resolveSchemaVersion(JSONObject userSoul, JSONObject userMemory) {
        if (userSoul != null && StringUtils.isNotEmpty(userSoul.getString("schema_version"))) {
            return userSoul.getString("schema_version");
        }
        if (userMemory != null && StringUtils.isNotEmpty(userMemory.getString("schema_version"))) {
            return userMemory.getString("schema_version");
        }
        return null;
    }

    public JSONObject emptyUserSoul() {
        return new JSONObject();
    }

    public JSONObject userMemoryFromInjectedText(String injectedText) {
        JSONObject memory = new JSONObject();
        memory.put("injected_text", injectedText == null ? "" : injectedText);
        return memory;
    }
}
