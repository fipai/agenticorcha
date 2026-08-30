package com.nxin.chatbot.conversation.support;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.conversation.dto.TokenUsageDetail;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 统一解析上游 token_usage（payload 字符串或顶层 request）与旧版 token_total。
 */
public final class TokenUsageParser {

    private TokenUsageParser() {
    }

    /**
     * 解析 token_usage 事件 JSON。兼容：
     * <ul>
     *   <li>旧版：{@code payload} 字符串内嵌 {@code request}</li>
     *   <li>新版：顶层 {@code request}/{@code model}/{@code thread_id}（session 忽略）</li>
     * </ul>
     */
    public static TokenUsageDetail parseTokenUsageEvent(
            JSONObject root, String fallbackModelName, String channelSource) {
        if (root == null || root.isEmpty()) {
            return null;
        }
        String payloadJson = root.getString("payload");
        if (StringUtils.isNotBlank(payloadJson)) {
            TokenUsageDetail fromPayload = parsePayload(payloadJson, fallbackModelName, channelSource);
            if (fromPayload != null) {
                return fromPayload;
            }
        }
        JSONObject request = root.getJSONObject("request");
        if (request == null || request.isEmpty()) {
            return null;
        }
        TokenUsageDetail detail = fromRequestJson(request);
        if (!hasTokenUsage(detail)) {
            return null;
        }
        detail.setModelName(resolveModelName(root, fallbackModelName));
        detail.setThreadId(StringUtils.trimToEmpty(root.getString("thread_id")));
        detail.setChannelSource(StringUtils.trimToEmpty(channelSource));
        return detail;
    }

    /**
     * 从已反序列化的 token_usage 字段解析（SSE 流对象字段映射）。
     */
    public static TokenUsageDetail parseTokenUsageEvent(
            String payloadJson,
            JSONObject request,
            String model,
            String threadId,
            String fallbackModelName,
            String channelSource) {
        JSONObject root = new JSONObject();
        if (StringUtils.isNotBlank(payloadJson)) {
            root.put("payload", payloadJson);
        }
        if (request != null && !request.isEmpty()) {
            root.put("request", request);
        }
        if (StringUtils.isNotBlank(model)) {
            root.put("model", model);
        }
        if (StringUtils.isNotBlank(threadId)) {
            root.put("thread_id", threadId);
        }
        return parseTokenUsageEvent(root, fallbackModelName, channelSource);
    }

    /**
     * 解析 token_usage 的 payload 字符串；仅取 request 层，忽略 session。
     */
    public static TokenUsageDetail parsePayload(String payloadJson, String fallbackModelName, String channelSource) {
        if (StringUtils.isBlank(payloadJson)) {
            return null;
        }
        JSONObject payload;
        try {
            payload = JSONObject.parseObject(payloadJson.trim());
        } catch (RuntimeException e) {
            return null;
        }
        return parseTokenUsageEvent(payload, fallbackModelName, channelSource);
    }

    /**
     * 旧版 END.token_total：Map&lt;modelName, total&gt;，仅总量。
     */
    public static List<TokenUsageDetail> fromLegacyTokenTotal(Map<String, Long> tokenTotal, String channelSource) {
        if (tokenTotal == null || tokenTotal.isEmpty()) {
            return List.of();
        }
        List<TokenUsageDetail> list = new ArrayList<>(tokenTotal.size());
        for (Map.Entry<String, Long> entry : tokenTotal.entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null) {
                continue;
            }
            TokenUsageDetail detail = new TokenUsageDetail();
            detail.setModelName(entry.getKey());
            detail.setTotalTokens(entry.getValue());
            detail.setInputTokens(0L);
            detail.setOutputTokens(0L);
            detail.setCacheHitTokens(0L);
            detail.setCacheMissTokens(0L);
            detail.setCacheWriteTokens(0L);
            detail.setChannelSource(StringUtils.trimToEmpty(channelSource));
            list.add(detail);
        }
        return list;
    }

    /**
     * OpenClaw SSE usage 对象（顶层 input_tokens/output_tokens/total_tokens）。
     */
    public static TokenUsageDetail fromOpenClawUsage(JSONObject usage, String modelName, String threadId) {
        if (usage == null || usage.isEmpty()) {
            return null;
        }
        TokenUsageDetail detail = fromRequestJson(usage);
        if ((detail.getTotalTokens() == null || detail.getTotalTokens() == 0L)
                && detail.getInputTokens() == 0L && detail.getOutputTokens() == 0L) {
            return null;
        }
        detail.setModelName(StringUtils.isNotBlank(modelName) ? modelName.trim() : "openclaw");
        detail.setThreadId(StringUtils.trimToEmpty(threadId));
        detail.setChannelSource("openclaw");
        return detail;
    }

    public static boolean isTokenUsageEvent(String type, String event) {
        return "token_usage".equals(type) || "token_usage".equals(event);
    }

    private static TokenUsageDetail fromRequestJson(JSONObject request) {
        TokenUsageDetail detail = new TokenUsageDetail();
        detail.setInputTokens(longVal(request, "input_tokens"));
        detail.setOutputTokens(longVal(request, "output_tokens"));
        detail.setTotalTokens(longVal(request, "total_tokens"));
        detail.setCacheHitTokens(longVal(request, "cache_hit_tokens"));
        detail.setCacheMissTokens(longVal(request, "cache_miss_tokens"));
        detail.setCacheWriteTokens(longVal(request, "cache_write_tokens"));
        if (detail.getTotalTokens() == null || detail.getTotalTokens() == 0L) {
            long in = detail.getInputTokens() != null ? detail.getInputTokens() : 0L;
            long out = detail.getOutputTokens() != null ? detail.getOutputTokens() : 0L;
            if (in + out > 0) {
                detail.setTotalTokens(in + out);
            }
        }
        return detail;
    }

    private static boolean hasTokenUsage(TokenUsageDetail detail) {
        if (detail == null) {
            return false;
        }
        long total = detail.getTotalTokens() != null ? detail.getTotalTokens() : 0L;
        long input = detail.getInputTokens() != null ? detail.getInputTokens() : 0L;
        long output = detail.getOutputTokens() != null ? detail.getOutputTokens() : 0L;
        return total > 0 || input > 0 || output > 0;
    }

    private static String resolveModelName(JSONObject payload, String fallbackModelName) {
        String model = payload.getString("model");
        if (StringUtils.isNotBlank(model)) {
            return model.trim();
        }
        model = payload.getString("model_name");
        if (StringUtils.isNotBlank(model)) {
            return model.trim();
        }
        return StringUtils.isNotBlank(fallbackModelName) ? fallbackModelName.trim() : "unknown";
    }

    private static Long longVal(JSONObject obj, String key) {
        if (obj == null || !obj.containsKey(key)) {
            return 0L;
        }
        Object val = obj.get(key);
        if (val == null) {
            return 0L;
        }
        if (val instanceof Number number) {
            return number.longValue();
        }
        try {
            return Long.parseLong(val.toString());
        } catch (NumberFormatException e) {
            return 0L;
        }
    }
}
