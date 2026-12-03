package com.fip.agenticorcha.console.integration.fip;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * direct-llm {@code /fast_direct_llm} 的客户端。
 *
 * <p>这条通道的应答是 SSE，但**帧不是 SSE 规范的那种 {@code data:} 前缀** ——
 * 正常路径产出的是裸 JSON 帧（{@code start} / {@code status} / {@code generating} / {@code end}），
 * 只有两条错误路径（请求体不合法、没有用户输入）才用 {@code data: {...}}。
 * 所以解析时要**两种都吃**：先按 {@code \n\n} 切帧，再剥掉可选的 {@code data:} 前缀。
 *
 * <p>帧分隔用 {@code \n\n} 是安全的：JSON 字符串里不允许出现字面控制字符，
 * {@code json.dumps} 会把换行转义成 {@code \n}（反斜杠 + n），
 * 所以正文里的换行不会把一帧劈成两半。
 *
 * <p>响应体按 {@code byte[]} 收再手工 UTF-8 解码：这条通道的 Content-Type
 * 在错误路径上没有 charset，而 {@code StringHttpMessageConverter} 默认按 ISO-8859-1 解，
 * 中文会变乱码。
 *
 * <p><b>内部令牌</b>：direct-llm 的这个端点要求 {@code X-Internal-Token}，
 * 头由 {@link InternalTokenInterceptor} 挂在 {@code fipDirectLlmRestTemplate} 上注入 ——
 * 客户端自己不拼这个头，密钥只走服务端到服务端。
 */
@Component
public class DirectLlmChatClient {

    /** direct-llm 拒绝了请求体（HTTP 非 2xx）。 */
    public static final String ERROR_CODE_HTTP = "AGENT_LLM_HTTP_ERROR";
    /** 响应体是空的。 */
    public static final String ERROR_CODE_EMPTY_BODY = "AGENT_LLM_EMPTY_BODY";
    /** 帧不是合法 JSON。 */
    public static final String ERROR_CODE_INVALID_FRAME = "AGENT_LLM_INVALID_FRAME";
    /** direct-llm 用 error 帧回了我们（invalid_request / missing_user_input）。 */
    public static final String ERROR_CODE_REMOTE_ERROR = "AGENT_LLM_REMOTE_ERROR";
    /** 对话被 direct-llm 中断。 */
    public static final String ERROR_CODE_INTERRUPTED = "AGENT_LLM_INTERRUPTED";
    /** direct-llm 侧没有可用的模型配置。 */
    public static final String ERROR_CODE_NOT_CONFIGURED = "AGENT_LLM_NOT_CONFIGURED";
    /** 没有收到 end 帧 —— 流在中途死了。 */
    public static final String ERROR_CODE_NO_END_FRAME = "AGENT_LLM_NO_END_FRAME";
    /** 收到了 end 帧但 token_total 是空的。 */
    public static final String ERROR_CODE_NO_TOKEN_REPORT = "AGENT_LLM_NO_TOKEN_REPORT";
    /** 收到的是 mock 旁路的应答 —— 不接受它冒充 agent 结果。 */
    public static final String ERROR_CODE_MOCK_RESPONSE = "AGENT_LLM_MOCK_RESPONSE";
    /** 正文是空的。 */
    public static final String ERROR_CODE_EMPTY_REPLY = "AGENT_LLM_EMPTY_REPLY";

    /** direct-llm 中断对话时的固定文案。 */
    public static final String INTERRUPTED_MESSAGE = "本次对话过程发生异常中断，请稍后重试";
    /** direct-llm 没有模型配置时的固定文案。 */
    public static final String MODEL_NOT_CONFIGURED_MESSAGE = "模型未配置，请联系管理员";

    private static final String MOCK_TOKEN_KEY = "mock_chat_chars";
    private static final Pattern DATA_PREFIX = Pattern.compile("(?m)^[ \\t]*data:[ \\t]*");

    private final RestTemplate rest;
    private final ObjectMapper objectMapper;

    public DirectLlmChatClient(@Qualifier("fipDirectLlmRestTemplate") RestTemplate rest, ObjectMapper objectMapper) {
        this.rest = rest;
        this.objectMapper = objectMapper;
    }

    public DirectLlmReply chat(DirectLlmChatRequest request) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setAccept(List.of(MediaType.TEXT_EVENT_STREAM, MediaType.APPLICATION_JSON));
        byte[] raw;
        try {
            raw = rest.postForObject("/fast_direct_llm", new HttpEntity<>(buildPayload(request), headers), byte[].class);
        } catch (HttpStatusCodeException ex) {
            throw new DirectLlmAgentException(ERROR_CODE_HTTP,
                    "direct-llm 返回 HTTP " + ex.getStatusCode().value(), ex);
        } catch (RestClientException ex) {
            throw new DirectLlmAgentException(ERROR_CODE_HTTP,
                    "direct-llm 调用失败: " + ex.getMessage(), ex);
        }
        if (raw == null || raw.length == 0) {
            throw new DirectLlmAgentException(ERROR_CODE_EMPTY_BODY, "direct-llm 返回空响应体");
        }
        return parse(new String(raw, StandardCharsets.UTF_8), request);
    }

    private DirectLlmReply parse(String body, DirectLlmChatRequest request) {
        StringBuilder content = new StringBuilder();
        String conversationId = null;
        String questionId = null;
        Map<String, Object> tokenTotal = null;
        boolean endSeen = false;
        String remoteCode = null;
        String remoteMessage = null;

        for (String chunk : body.replace("\r\n", "\n").split("\n\n")) {
            String frame = DATA_PREFIX.matcher(chunk.trim()).replaceFirst("").trim();
            if (frame.isEmpty()) continue;
            JsonNode node;
            try {
                node = objectMapper.readTree(frame);
            } catch (Exception ex) {
                throw new DirectLlmAgentException(ERROR_CODE_INVALID_FRAME,
                        "direct-llm 帧不是合法 JSON: " + abbreviate(frame));
            }
            if (node == null || !node.isObject()) continue;
            String type = text(node, "type");
            // 没有 type 的帧是 token 计数帧（模型名 → 数字），direct-llm 已经汇总进 end 帧了。
            if (type == null) continue;
            switch (type) {
                case "error" -> {
                    remoteCode = text(node, "code");
                    remoteMessage = text(node, "message");
                }
                case "start" -> {
                    if (conversationId == null) conversationId = text(node, "conversation_id");
                    if (questionId == null) questionId = text(node, "question_id");
                }
                case "generating" -> {
                    String piece = text(node, "content");
                    if (piece != null) content.append(piece);
                }
                case "end" -> {
                    endSeen = true;
                    if (tokenTotal == null) tokenTotal = readTokenTotal(node.get("token_total"));
                    if (conversationId == null) conversationId = text(node, "conversation_id");
                    if (questionId == null) questionId = text(node, "question_id");
                }
                default -> {
                    // status 是「正在思考/处理中」这类占位帧，消费方按 type 过滤掉即可。
                }
            }
        }

        if (remoteCode != null) {
            throw new DirectLlmAgentException(ERROR_CODE_REMOTE_ERROR,
                    "direct-llm 拒绝了请求: " + remoteCode
                            + (remoteMessage == null ? "" : " " + remoteMessage));
        }

        String reply = content.toString();
        // 分类顺序有讲究：这两个固定文案都出现在 generating 帧里，
        // 且「模型未配置」那条路径照样会吐一个 end 帧（只是 token_total 为空）——
        // 所以必须排在「没有 end 帧 / 没有 token 上报」之前，否则会被误判成别的原因。
        if (reply.contains(INTERRUPTED_MESSAGE)) {
            throw new DirectLlmAgentException(ERROR_CODE_INTERRUPTED,
                    "direct-llm 对话中断: " + INTERRUPTED_MESSAGE);
        }
        if (MODEL_NOT_CONFIGURED_MESSAGE.equals(reply.trim())) {
            throw new DirectLlmAgentException(ERROR_CODE_NOT_CONFIGURED,
                    "direct-llm 没有可用的模型配置: " + MODEL_NOT_CONFIGURED_MESSAGE);
        }
        if (!endSeen) {
            throw new DirectLlmAgentException(ERROR_CODE_NO_END_FRAME,
                    "direct-llm 的应答流没有结束帧（流在中途中断）");
        }
        if (tokenTotal == null || tokenTotal.isEmpty()) {
            throw new DirectLlmAgentException(ERROR_CODE_NO_TOKEN_REPORT,
                    "direct-llm 没有上报 token 用量，无法确认真跑过模型");
        }
        if (isMockReport(tokenTotal)) {
            throw new DirectLlmAgentException(ERROR_CODE_MOCK_RESPONSE,
                    "direct-llm 返回的是 mock 旁路的应答（token_total=" + tokenTotal + "），不作为 agent 结果上报");
        }
        if (reply.isBlank()) {
            throw new DirectLlmAgentException(ERROR_CODE_EMPTY_REPLY, "direct-llm 返回了空正文");
        }
        return new DirectLlmReply(
                conversationId != null ? conversationId : request.conversationId(),
                questionId != null ? questionId : request.feedbackId(),
                reply,
                "text",
                tokenTotal);
    }

    /**
     * 请求体。
     *
     * <p>字段名用的是 direct-llm pydantic 模型的 **alias**：
     * 带 alias 的字段只认 alias（{@code populate_by_name} 没开），
     * 不带 alias 的字段只认字段名。少写一个 alias，对应字段就静默取默认值 ——
     * 例如 {@code model_name} 写错成 {@code llm_name}，direct-llm 会当成「没指定模型」
     * 而回落到 default 配置，看不出是自己写错了。
     */
    private byte[] buildPayload(DirectLlmChatRequest request) {
        Map<String, Object> agentData = new LinkedHashMap<>();
        agentData.put("role_name", request.roleName());
        agentData.put("role_settings", request.roleSettings());
        agentData.put("model_name", request.modelName());
        agentData.put("temperature", request.temperature());

        Map<String, Object> env = new LinkedHashMap<>();
        env.put("userId", request.userId());
        env.put("enterpriseId", request.enterpriseId());
        env.put("groupId", request.groupId());
        env.put("location_info", "");
        env.put("pigFarmId", 0);
        env.put("expert_channel", 0);

        Map<String, Object> chat = new LinkedHashMap<>();
        chat.put("role", "user");
        chat.put("content", request.userContent());

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("conversation_id", request.conversationId());
        body.put("feedback_id", request.feedbackId());
        body.put("agent_data", agentData);
        body.put("env", env);
        body.put("user_chats", List.of(chat));
        body.put("knowledge_base_type", 2);

        try {
            return objectMapper.writeValueAsBytes(body);
        } catch (Exception ex) {
            throw new DirectLlmAgentException(ERROR_CODE_HTTP, "构造 direct-llm 请求体失败", ex);
        }
    }

    private boolean isMockReport(Map<String, Object> tokenTotal) {
        for (String key : tokenTotal.keySet()) {
            if (key == null) continue;
            String lower = key.toLowerCase(Locale.ROOT);
            if (lower.contains("mock")) return true;
        }
        return false;
    }

    private Map<String, Object> readTokenTotal(JsonNode node) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (node == null || !node.isObject()) return out;
        for (Map.Entry<String, JsonNode> entry : node.properties()) {
            JsonNode value = entry.getValue();
            if (value == null || value.isNull()) out.put(entry.getKey(), null);
            else if (value.isNumber()) out.put(entry.getKey(), value.asInt());
            else if (value.isBoolean()) out.put(entry.getKey(), value.asBoolean());
            else out.put(entry.getKey(), value.asText());
        }
        return out;
    }

    private String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull() || !value.isTextual()) return null;
        return value.asText();
    }

    private String abbreviate(String text) {
        if (text == null) return "";
        return text.length() <= 200 ? text : text.substring(0, 200) + "…";
    }
}
