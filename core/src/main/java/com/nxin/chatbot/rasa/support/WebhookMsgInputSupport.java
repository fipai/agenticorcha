package com.nxin.chatbot.rasa.support;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.mall.client.NewxMemberApiClient;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import jakarta.servlet.http.HttpServletRequest;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/**
 * webhook {@code msgInput} 入参归一化。
 */
public final class WebhookMsgInputSupport {

    public static final String MSG_INPUT_KEY_REQUEST_PARAMS = "requestParams";
    /** webhook 显式注入本地会话上下文（读取 chat_message_history） */
    public static final String MSG_INPUT_KEY_APPEND_SESSION_CONTENT_TYPE = "appendSessionContentType";
    /** {@link #MSG_INPUT_KEY_APPEND_SESSION_CONTENT_TYPE}：注入本地会话上下文 */
    public static final int APPEND_SESSION_CONTENT_TYPE_INJECT = 1;

    private WebhookMsgInputSupport() {
    }

    /**
     * {@code msgInput.appendSessionContentType=1} 时，从 {@code chat_message_history} 拼装上下文注入 agent。
     */
    public static boolean shouldInjectSessionContext(WebhookVo webhookVo) {
        Integer appendSessionContentType = resolveAppendSessionContentType(webhookVo);
        return appendSessionContentType != null
                && appendSessionContentType == APPEND_SESSION_CONTENT_TYPE_INJECT;
    }

    public static Integer resolveAppendSessionContentType(WebhookVo webhookVo) {
        if (webhookVo == null || StringUtils.isBlank(webhookVo.getMsgInput())) {
            return null;
        }
        return resolveAppendSessionContentType(webhookVo.getMsgInput());
    }

    public static Integer resolveAppendSessionContentType(String msgInput) {
        JSONObject parsed = parseOrCreateMsgInput(msgInput);
        if (parsed == null || !parsed.containsKey(MSG_INPUT_KEY_APPEND_SESSION_CONTENT_TYPE)) {
            return null;
        }
        Object raw = parsed.get(MSG_INPUT_KEY_APPEND_SESSION_CONTENT_TYPE);
        if (raw == null) {
            return null;
        }
        if (raw instanceof Number number) {
            return number.intValue();
        }
        if (raw instanceof String text && StringUtils.isNotBlank(text)) {
            try {
                return Integer.parseInt(text.trim());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    /** 商城认证头，仅用于服务端鉴权，不写入 {@code requestParams.header}。 */
    private static final List<String> EX_REQUEST_PARAMS_EXCLUDED_HEADERS = List.of(
            "X-App-Sign", "X-App-Timestamp", "X-System-Host");

    /**
     * 商城 /api/ex/ 认证链路：将 X-App-Code、X-App-Ticket-* 等请求头写入
     * {@code msgInput.requestParams.header}，并确保 query/body/form 节点存在。
     * 签名、时间戳、System-Host 仅用于认证，不向下游透传。
     */
    public static void mergeExRequestParams(WebhookVo webhookVo, HttpServletRequest request) {
        if (webhookVo == null || request == null) {
            return;
        }
        Map<String, String> headerMap = NewxMemberApiClient.copyAppHeaders(request);
        EX_REQUEST_PARAMS_EXCLUDED_HEADERS.forEach(headerMap::remove);
        if (headerMap.isEmpty()) {
            return;
        }
        JSONObject msgInput = parseOrCreateMsgInput(webhookVo.getMsgInput());
        JSONObject requestParams = msgInput.getJSONObject(MSG_INPUT_KEY_REQUEST_PARAMS);
        if (requestParams == null) {
            requestParams = new JSONObject();
        }
        ensureObjectNode(requestParams, "query");
        ensureObjectNode(requestParams, "body");
        ensureObjectNode(requestParams, "form");
        JSONObject headerNode = requestParams.getJSONObject("header");
        if (headerNode == null) {
            headerNode = new JSONObject();
        }
        headerNode.putAll(headerMap);
        requestParams.put("header", headerNode);
        msgInput.put(MSG_INPUT_KEY_REQUEST_PARAMS, requestParams);
        webhookVo.setMsgInput(msgInput.toJSONString());
    }

    /**
     * 将服务端签发的 toolToken 写入 {@code X-Tool-Token}，覆盖客户端伪造值；
     * 不占用标准 {@code Authorization}，留给下游业务鉴权透传。
     */
    public static void injectToolToken(WebhookVo webhookVo, String toolToken) {
        if (webhookVo == null || StringUtils.isBlank(toolToken)) {
            return;
        }
        JSONObject msgInput = parseOrCreateMsgInput(webhookVo.getMsgInput());
        JSONObject requestParams = msgInput.getJSONObject(MSG_INPUT_KEY_REQUEST_PARAMS);
        if (requestParams == null) {
            requestParams = new JSONObject();
        }
        ensureObjectNode(requestParams, "query");
        ensureObjectNode(requestParams, "body");
        ensureObjectNode(requestParams, "form");
        JSONObject headerNode = requestParams.getJSONObject("header");
        if (headerNode == null) {
            headerNode = new JSONObject();
        }
        // 与 ToolGatewayProperties.HEADER_TOOL_TOKEN 保持一致
        headerNode.put("X-Tool-Token", "Bearer " + toolToken);
        requestParams.put("header", headerNode);
        msgInput.put(MSG_INPUT_KEY_REQUEST_PARAMS, requestParams);
        webhookVo.setMsgInput(msgInput.toJSONString());
    }

    private static void ensureObjectNode(JSONObject parent, String key) {
        if (parent.getJSONObject(key) == null) {
            parent.put(key, new JSONObject());
        }
    }

    private static JSONObject parseOrCreateMsgInput(String raw) {
        if (StringUtils.isBlank(raw)) {
            return new JSONObject();
        }
        try {
            JSONObject parsed = JSONObject.parseObject(raw);
            return parsed != null ? parsed : new JSONObject();
        } catch (RuntimeException ignored) {
            return new JSONObject();
        }
    }

    /**
     * 对 {@code msgInput.skillIds} 去重，保留首次出现顺序。
     */
    public static void deduplicateSkillIds(WebhookVo webhookVo) {
        if (webhookVo == null || StringUtils.isBlank(webhookVo.getMsgInput())) {
            return;
        }
        JSONObject msgInput;
        try {
            msgInput = JSONObject.parseObject(webhookVo.getMsgInput());
        } catch (RuntimeException ignored) {
            return;
        }
        if (msgInput == null || !msgInput.containsKey("skillIds")) {
            return;
        }
        String skillIds = msgInput.getString("skillIds");
        if (StringUtils.isBlank(skillIds)) {
            return;
        }
        List<String> parts = Arrays.stream(skillIds.split(","))
            .map(String::trim)
            .filter(StringUtils::isNotBlank)
            .toList();
        LinkedHashSet<String> distinct = new LinkedHashSet<>(parts);
        if (distinct.size() == parts.size()) {
            return;
        }
        msgInput.put("skillIds", String.join(",", distinct));
        webhookVo.setMsgInput(msgInput.toJSONString());
    }
}
