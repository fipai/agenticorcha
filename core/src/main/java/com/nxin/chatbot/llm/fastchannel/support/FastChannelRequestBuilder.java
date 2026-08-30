package com.nxin.chatbot.llm.fastchannel.support;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.rasa.vo.Messages;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Component;

/**
 * 将 {@link WebhookVo} 与 {@code msgInput} 映射为 AI Brain {@code /brain/chat} 请求体。
 */
@Component
public class FastChannelRequestBuilder {

    private static final int DEFAULT_MATCH_COUNT = 10;

    @Resource
    FastChannelSkillResolver fastChannelSkillResolver;

    public JSONObject buildRequestBody(WebhookVo webhookVo, BotChannel botChannel) {
        JSONObject req = new JSONObject();
        Messages messages = webhookVo.getMessages();
        req.put("message", messages == null || messages.getTitle() == null ? "" : messages.getTitle().trim());
        if (StringUtils.isNotEmpty(webhookVo.getConversationId())) {
            req.put("conversation_id", webhookVo.getConversationId());
        }
        if (StringUtils.isNotEmpty(webhookVo.getBoId())) {
            req.put("user_id", webhookVo.getBoId());
        }
//        req.put("thinking", resolveThinking(webhookVo.getMsgInput()));
        req.put("thinking", false);
        applyKnowledgeParams(req, webhookVo.getMsgInput());
        applySkills(req, webhookVo.getMsgInput());
        req.put("agent_id", resolveAgentId(botChannel));
        String image = resolveImage(messages);
        if (StringUtils.isNotEmpty(image)) {
            req.put("image", image);
        }
        req.put("use_data",true);
        return req;
    }

    public String resolveUserToken(String msgInput) {
        if (StringUtils.isEmpty(msgInput)) {
            return null;
        }
        try {
            JSONObject json = JSONObject.parseObject(msgInput);
            String token = json.getString("datasetToken");
            return StringUtils.isEmpty(token) ? null : token.trim();
        } catch (RuntimeException e) {
            return null;
        }
    }

    static boolean resolveThinking(String msgInput) {
        if (StringUtils.isEmpty(msgInput)) {
            return false;
        }
        try {
            JSONObject json = JSONObject.parseObject(msgInput);
            if (json.containsKey("deepThinking")) {
                Integer deepThinking = json.getInteger("deepThinking");
                return deepThinking == null || deepThinking != 0;
            }
            if (json.containsKey("thinking")) {
                return json.getBooleanValue("thinking");
            }
        } catch (RuntimeException ignored) {
            // fall through
        }
        return false;
    }

    private void applyKnowledgeParams(JSONObject req, String msgInput) {
        if (StringUtils.isEmpty(msgInput)) {
            return;
        }
        try {
            JSONObject json = JSONObject.parseObject(msgInput);
            JSONArray kbIds = json.getJSONArray("knowledge_base_ids");
            JSONArray knowledgeIds = json.getJSONArray("knowledge_ids");
            boolean hasKb = hasNonEmptyArray(kbIds);
            boolean hasKnowledge = hasNonEmptyArray(knowledgeIds);
            if (!hasKb && !hasKnowledge) {
                return;
            }
            req.put("use_kb", true);
            req.put("match_count", DEFAULT_MATCH_COUNT);
            if (hasKb) {
                req.put("knowledge_base_ids", kbIds);
            }
            if (hasKnowledge) {
                req.put("knowledge_ids", knowledgeIds);
            }
        } catch (RuntimeException ignored) {
            // ignore malformed msgInput
        }
    }

    private void applySkills(JSONObject req, String msgInput) {
        if (StringUtils.isEmpty(msgInput)) {
            return;
        }
        try {
            JSONObject json = JSONObject.parseObject(msgInput);
            String atSkillId = json.getString("atSkillId");
            fastChannelSkillResolver.resolveSkillParamByAtSkillId(atSkillId)
                    .ifPresent(skillParam -> req.put("skills", JSONArray.of(skillParam)));
        } catch (RuntimeException ignored) {
            // ignore malformed msgInput
        }
    }

    private static String resolveAgentId(BotChannel botChannel) {
        if (botChannel != null && StringUtils.isNotEmpty(botChannel.getModelName())) {
            return botChannel.getModelName().trim();
        }
        return FastChannelSupport.DEFAULT_AGENT_ID;
    }

    static String resolveImage(Messages messages) {
        if (messages == null) {
            return null;
        }
        String payload = blankToNull(messages.getPayload());
        if (payload != null) {
            String trimmed = payload.trim();
            if (trimmed.toLowerCase().startsWith("data:image/")) {
                return trimmed;
            }
            if (isImageAttachment(messages.getFileType(), messages.getFileName(), "")) {
                return trimmed;
            }
        }
        String fileUrl = blankToNull(messages.getFileUrl());
        if (fileUrl != null && isHttpOrHttps(fileUrl) && isImageAttachment(messages.getFileType(), messages.getFileName(), fileUrl)) {
            return fileUrl.trim();
        }
        return null;
    }

    static boolean isImageAttachment(String fileTypeRaw, String fileName, String fileUrl) {
        String hint = joinHint(fileTypeRaw, fileName, fileUrl).toLowerCase();
        if (hint.contains("image")) {
            return true;
        }
        return hint.contains(".jpg") || hint.contains(".jpeg") || hint.contains(".png")
                || hint.contains(".gif") || hint.contains(".webp") || hint.contains(".heic") || hint.contains(".heif");
    }

    private static boolean hasNonEmptyArray(JSONArray array) {
        return array != null && !array.isEmpty();
    }

    private static String blankToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value;
    }

    private static boolean isHttpOrHttps(String url) {
        String lower = url.trim().toLowerCase();
        return lower.startsWith("http://") || lower.startsWith("https://");
    }

    private static String joinHint(String fileTypeRaw, String fileName, String fileUrl) {
        StringBuilder sb = new StringBuilder();
        if (fileTypeRaw != null) {
            sb.append(fileTypeRaw).append(' ');
        }
        if (fileName != null) {
            sb.append(fileName).append(' ');
        }
        if (fileUrl != null) {
            sb.append(fileUrl);
        }
        return sb.toString();
    }
}
