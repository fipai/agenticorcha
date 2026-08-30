package com.nxin.chatbot.engram.support;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.utils.StringUtils;

/**
 * Engram 日志脱敏与预览（不落完整 JWT / 超长正文）。
 */
public final class EngramLogSupport {

    private static final int TEXT_PREVIEW_MAX = 256;
    private static final int RESPONSE_PREVIEW_MAX = 512;

    private EngramLogSupport() {
    }

    public static String maskAuthorization(String authorization) {
        if (StringUtils.isEmpty(authorization)) {
            return "";
        }
        String token = authorization.trim();
        if (token.regionMatches(true, 0, "Bearer ", 0, 7)) {
            token = token.substring(7).trim();
        }
        if (token.length() <= 12) {
            return "Bearer ***";
        }
        return "Bearer " + token.substring(0, 8) + "..." + token.substring(token.length() - 4);
    }

    public static String previewText(String text) {
        if (text == null) {
            return "null";
        }
        if (text.length() <= TEXT_PREVIEW_MAX) {
            return text;
        }
        return text.substring(0, TEXT_PREVIEW_MAX) + "...(len=" + text.length() + ")";
    }

    public static String previewJsonBody(String body) {
        if (body == null || body.isBlank()) {
            return body;
        }
        try {
            JSONObject json = JSONObject.parseObject(body);
            if (json == null) {
                return previewText(body);
            }
            JSONObject safe = JSONObject.parseObject(json.toJSONString());
            redactLongFields(safe, "user_msg", "assistant_msg", "query", "injected_text", "narrative", "guardrails");
            String serialized = safe.toJSONString();
            if (serialized.length() <= RESPONSE_PREVIEW_MAX) {
                return serialized;
            }
            return serialized.substring(0, RESPONSE_PREVIEW_MAX) + "...(len=" + serialized.length() + ")";
        } catch (RuntimeException ignored) {
            return previewText(body);
        }
    }

    public static String previewResponse(String response) {
        if (response == null) {
            return "null";
        }
        if (response.isBlank()) {
            return "";
        }
        try {
            JSONObject json = JSONObject.parseObject(response);
            if (json != null) {
                JSONObject safe = JSONObject.parseObject(json.toJSONString());
                redactLongFields(safe, "injected_text", "narrative", "guardrails");
                String serialized = safe.toJSONString();
                if (serialized.length() <= RESPONSE_PREVIEW_MAX) {
                    return serialized;
                }
                return serialized.substring(0, RESPONSE_PREVIEW_MAX) + "...(len=" + serialized.length() + ")";
            }
        } catch (RuntimeException ignored) {
            // fall through
        }
        return previewText(response);
    }

    private static void redactLongFields(JSONObject json, String... fieldNames) {
        for (String field : fieldNames) {
            if (!json.containsKey(field)) {
                continue;
            }
            Object value = json.get(field);
            if (value instanceof String s && s.length() > TEXT_PREVIEW_MAX) {
                json.put(field, previewText(s));
            }
        }
    }
}
