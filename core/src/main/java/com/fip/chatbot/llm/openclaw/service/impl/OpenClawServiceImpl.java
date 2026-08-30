package com.nxin.chatbot.llm.openclaw.service.impl;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.ctrip.framework.apollo.ConfigService;
import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.engram.domain.EngramPrepareResult;
import com.nxin.chatbot.engram.service.EngramMemoryOrchestrator;
import com.nxin.chatbot.engram.support.EngramFeedbackIdSupport;
import com.nxin.chatbot.engram.support.EngramPromptInjector;
import com.nxin.chatbot.conversation.dto.TokenUsageDetail;
import com.nxin.chatbot.conversation.service.ChatMessageService;
import com.nxin.chatbot.conversation.service.TokenUsageRecorder;
import com.nxin.chatbot.conversation.support.TokenUsageParser;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.domain.function.FunctionSkillMetaInfo;
import com.nxin.chatbot.digital.service.DigitalHumanSkillsService;
import com.nxin.chatbot.llm.enums.CallbackType;
import com.nxin.chatbot.llm.enums.ContentType;
import com.nxin.chatbot.llm.service.channel.AbstractChannel;
import com.nxin.chatbot.llm.openclaw.service.OpenClawService;
import com.nxin.chatbot.llm.support.ResolvedChannelSupport;
import com.nxin.chatbot.knowledge.zsk.service.ZskKnowledgeRetrieveService;
import com.nxin.chatbot.knowledge.zsk.support.ZskMsgInputSupport;
import com.nxin.chatbot.llm.openclaw.support.OpenClawBusinessContextBuilder;
import com.nxin.chatbot.llm.openclaw.vo.OpenClawPendingItem;
import com.nxin.chatbot.rasa.vo.Messages;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.chatbot.sse.entity.Scope;
import com.nxin.chatbot.sse.enums.SSEChannel;
import com.nxin.common.utils.HttpClientService;
import com.nxin.common.utils.OkHttpUtil;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;
import org.springframework.stereotype.Service;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

@Service
@Slf4j
public class OpenClawServiceImpl implements OpenClawService {
    /** 是否在每轮 OpenClaw 流式对话前 POST 业务环境到流程 runtime 服务（默认关闭，Apollo 热开） */
    private static final String RUNTIME_ENABLED_KEY = "openclaw.runtime.enabled";
    /** 流程服务 runtime JSON 完整 URL，例如 http://host:8079/runtime/json */
    private static final String RUNTIME_JSON_URL_KEY = "openclaw.runtime.json-url";
    /** 可选：下发 body 中的 ttlSeconds，未配置则不下发该字段 */
    private static final String RUNTIME_TTL_SECONDS_KEY = "openclaw.runtime.ttl-seconds";

    @Resource
    private ChatMessageService chatMessageService;
    @Resource
    private TokenUsageRecorder tokenUsageRecorder;
    @Resource
    private DigitalHumanSkillsService digitalHumanSkillsService;
    @Resource
    private ZskKnowledgeRetrieveService zskKnowledgeRetrieveService;
    @Resource
    private EngramMemoryOrchestrator engramMemoryOrchestrator;
    @Resource
    private EngramPromptInjector engramPromptInjector;

    @Override
    public void streamChat(AbstractChannel channel,
                           WebhookVo webhookVo,
                           DigitalHuman digitalHuman,
                           BotChannel botChannel,
                           String baseUrl,
                           String apiKey,
                           String gatewayUserId) {
        String endpoint = normalizeUrl(baseUrl, botChannel.getPath());
        pushRuntimeBusinessEnv(webhookVo);
        String feedbackId = EngramFeedbackIdSupport.resolveFeedbackId(webhookVo);
        EngramPrepareResult engramPrepare = engramMemoryOrchestrator.prepareTurn(webhookVo, null, feedbackId);
        JSONObject requestBody = buildRequest(webhookVo, digitalHuman, botChannel, gatewayUserId, engramPrepare);
        log.info("[openclaw] 请求参数{}", JSONObject.toJSONString(requestBody));
        StringBuilder fullContent = new StringBuilder();
        JSONObject usage = null;
        boolean tokenUsageRecorded = false;
        String modelName = "openclaw";
        try (Response response = executeRequest(endpoint, apiKey, requestBody)) {
            if (!response.isSuccessful()) {
                log.warn("[openclaw] 请求失败:endpoint={}, questionId={}, code={}, body={}", endpoint, webhookVo.getQuestionId(), response.code(), response.body() == null ? "" : response.body().string());
                channel.runNextFinish(webhookVo, AbstractChannel.ERROR_CONTENT, SSEChannel.getChannel(webhookVo.getSseChannel()), digitalHuman);
                return;
            }
            ResponseBody body = Objects.requireNonNull(response.body());
            String line;
            while ((line = body.source().readUtf8Line()) != null) {
                String dataLine = extractDataLine(line);
                if (dataLine == null) {
                    continue;
                }
                if ("[DONE]".equals(dataLine)) {
                    break;
                }
                JSONObject chunk;
                try {
                    chunk = JSONObject.parseObject(dataLine);
                } catch (RuntimeException ex) {
                    // 兼容偶发坏包/非 JSON 片段，避免整轮中断
                    log.warn("[openclaw] 跳过非JSON流片段: questionId={}, line={}", webhookVo.getQuestionId(), dataLine);
                    continue;
                }
                if (chunk.containsKey("event") && "token_usage".equals(chunk.getString("event"))) {
                    TokenUsageDetail detail = TokenUsageParser.parsePayload(
                            chunk.getString("payload"), modelName,
                            ResolvedChannelSupport.effectiveChannelSource(webhookVo, "openclaw"));
                    if (detail != null) {
                        detail.setModelName(modelName);
                        tokenUsageRecorder.recordRequestUsage(webhookVo, detail);
                        tokenUsageRecorded = true;
                        usage = toUsageJson(detail);
                    }
                    continue;
                }
                String delta = extractDelta(chunk);
                if (delta != null && !delta.isEmpty()) {
                    fullContent.append(delta);
                    openClawBypassStep(channel, webhookVo, digitalHuman, CallbackType.GENERATING, ContentType.TEXT.getCode(), delta, 0);
                }
                JSONObject usageObj = extractUsage(chunk);
                if (usageObj != null && !tokenUsageRecorded) {
                    usage = usageObj;
                }
            }
            openClawBypassStep(channel, webhookVo, digitalHuman, CallbackType.END, ContentType.TEXT.getCode(), null, 0);
            openClawBypassStep(channel, webhookVo, digitalHuman, CallbackType.REPLY, ContentType.MARKDOWN.getCode(), fullContent.toString(), 0);
            openClawBypassStep(channel, webhookVo, digitalHuman, CallbackType.FINISH, ContentType.TEXT.getCode(), null, 200);
            JSONObject extra = new JSONObject();
            if (usage != null) {
                extra.put("usage", usage);
                if (!tokenUsageRecorded) {
                    TokenUsageDetail detail = TokenUsageParser.fromOpenClawUsage(
                            usage, modelName, webhookVo.getConversationId());
                    if (detail != null) {
                        detail.setChannelSource(
                                ResolvedChannelSupport.effectiveChannelSource(webhookVo, "openclaw"));
                        tokenUsageRecorder.recordRequestUsage(webhookVo, detail);
                        logOpenClawUsage(webhookVo, modelName, usage);
                    } else {
                        log.warn("[openclaw] usage 解析失败 questionId={} usage={}",
                                webhookVo.getQuestionId(), usage);
                    }
                }
            }
            chatMessageService.asyncUpdateReplyToChatMessageHistory(
                    webhookVo, fullContent.toString(), ContentType.MARKDOWN.getCode(), null, extra);
            log.info("[openclaw] 对话完成: questionId={}, gatewayUserId={}, model={}, usage={}",
                    webhookVo.getQuestionId(), gatewayUserId, modelName, usage);
        } catch (Exception e) {
            log.error("[openclaw] 流式请求异常: endpoint={},questionId={}, msg={}", endpoint, webhookVo.getQuestionId(), e.getMessage(), e);
            channel.runNextFinish(webhookVo, AbstractChannel.ERROR_CONTENT, SSEChannel.getChannel(webhookVo.getSseChannel()), digitalHuman);
        }
    }

    @Override
    public void streamFromPending(AbstractChannel channel, OpenClawPendingItem pendingItem, String baseUrl, String apiKey, String gatewayUserId) {
        WebhookVo webhookVo = JSONObject.parseObject(pendingItem.getWebhookVo(), WebhookVo.class);
        BotChannel botChannel = JSONObject.parseObject(pendingItem.getBotChannel(), BotChannel.class);
        DigitalHuman digitalHuman = JSONObject.parseObject(pendingItem.getDigitalHuman(), DigitalHuman.class);
        streamChat(channel, webhookVo, digitalHuman, botChannel, baseUrl, apiKey, gatewayUserId);
    }

    private JSONObject buildRequest(WebhookVo webhookVo, DigitalHuman digitalHuman, BotChannel botChannel,
        String gatewayUserId, EngramPrepareResult engramPrepare) {
        JSONObject req = new JSONObject();
        req.put("model", botChannel.getModelName() == null ? "openclaw" : botChannel.getModelName());
        req.put("stream", true);
        req.put("user", resolveSessionId(webhookVo));
        req.put("max_output_tokens", 4096);
        req.put("input", buildOpenClawInput(webhookVo));
        req.put("instructions", buildInstructions(webhookVo, digitalHuman, engramPrepare));
        req.put("tools", new JSONArray());
        JSONArray tools = buildTools(digitalHuman, botChannel);
//        if (tools != null && !tools.isEmpty()) {
//            req.put("tools", tools);
//        }
        return req;
    }

    /**
     * OpenClaw 请求中的 user 字段统一作为会话ID（conversationId）。
     */
    private String resolveSessionId(WebhookVo webhookVo) {
        String conversationId = webhookVo.getConversationId();
        if (conversationId == null || conversationId.isBlank()) {
            throw new IllegalArgumentException("conversationId must not be blank");
        }
        return conversationId;
    }

    /**
     * OpenResponses {@code input}：单条 {@code message(role=user)}。
     * 有附件时 {@code content} 为数组：先 {@code input_text}，再 {@code input_image}/{@code input_file}；
     * 无附件时 {@code content} 为字符串。
     */
    private JSONArray buildOpenClawInput(WebhookVo webhookVo) {
        JSONArray input = new JSONArray();
        Messages msg = webhookVo.getMessages();
        String text = msg == null || msg.getTitle() == null ? "" : msg.getTitle().trim();
        String fileUrl = msg == null ? null : blankToNull(msg.getFileUrl());
        String fileTypeRaw = msg == null ? null : msg.getFileType();
        String payload = msg == null ? null : blankToNull(msg.getPayload());
        String fileName = msg == null ? null : blankToNull(msg.getFileName());

        JSONObject attachment = buildOpenClawContentAttachment(fileUrl, fileTypeRaw, payload, fileName);
        JSONObject message = new JSONObject();
        message.put("type", "message");
        message.put("role", "user");

        if (attachment != null) {
            JSONArray contentParts = new JSONArray();
            JSONObject textPart = new JSONObject();
            textPart.put("type", "input_text");
            textPart.put("text", text.isEmpty() ? "（用户上传了附件，请结合附件作答）" : text);
            contentParts.add(textPart);
            contentParts.add(attachment);
            message.put("content", contentParts);
        } else {
            String messageText = text;
            String hint = buildUnsupportedOpenClawAttachmentHint(fileUrl, fileTypeRaw);
            if (hint != null) {
                messageText = text.isEmpty() ? hint : text + "\n\n" + hint;
            }
            message.put("content", messageText);
        }
        input.add(message);
        return input;
    }

    /**
     * 生成 {@code message.content} 数组中的图片/文件段（{@code input_image}/{@code input_file}）。
     */
    private JSONObject buildOpenClawContentAttachment(String fileUrl, String fileTypeRaw, String payload, String fileName) {
        if (payload != null && !payload.isBlank()) {
            String trimmed = payload.trim();
            String mime;
            String data;
            String[] dataUrl = tryParseDataUrl(trimmed);
            if (dataUrl != null) {
                mime = dataUrl[0];
                data = dataUrl[1];
            } else {
                mime = null;
                data = trimmed;
            }
            if (mime != null && mime.toLowerCase().startsWith("image/")) {
                return openClawInputImageBase64(mime, data);
            }
            if (mime == null && isOpenClawImageAttachment(fileTypeRaw, fileName, "")) {
                String imgMime = inferOpenClawImageMime(fileTypeRaw, fileName);
                return openClawInputImageBase64(imgMime, data);
            }
            if (mime == null) {
                mime = inferOpenClawFileMime(fileTypeRaw, fileName);
            }
            if (mime != null && isAllowedOpenClawInputFileMime(mime)) {
                return openClawInputFileBase64(mime, data, fileName);
            }
            log.warn("[openclaw] payload 无法映射为允许的 input_image/input_file，已跳过附件: inferredMime={}", mime);
            return null;
        }
        if (fileUrl == null || fileUrl.isBlank()) {
            return null;
        }
        if (!isHttpOrHttps(fileUrl)) {
            log.warn("[openclaw] fileUrl 非 http(s)，跳过附件");
            return null;
        }
        if (isOpenClawImageAttachment(fileTypeRaw, fileName, fileUrl)) {
            return openClawInputImageUrl(fileUrl.trim());
        }
        String fileMime = inferOpenClawFileMime(fileTypeRaw, fileName);
        if (fileMime != null && isAllowedOpenClawInputFileMime(fileMime)) {
            return openClawInputFileUrl(fileUrl.trim());
        }
        return null;
    }

    private JSONObject openClawInputImageUrl(String url) {
        JSONObject source = new JSONObject();
        source.put("type", "url");
        source.put("url", url);
        JSONObject item = new JSONObject();
        item.put("type", "input_image");
        item.put("source", source);
        return item;
    }

    private JSONObject openClawInputImageBase64(String mediaType, String base64Data) {
        JSONObject source = new JSONObject();
        source.put("type", "base64");
        source.put("media_type", mediaType);
        source.put("data", base64Data);
        JSONObject item = new JSONObject();
        item.put("type", "input_image");
        item.put("source", source);
        return item;
    }

    /** 无 data URL 时根据 fileType/fileName 推断图片 MIME，默认 image/jpeg */
    private String inferOpenClawImageMime(String fileTypeRaw, String fileName) {
        String blob = joinHint(fileTypeRaw, fileName, "").toLowerCase();
        if (blob.contains("png")) {
            return "image/png";
        }
        if (blob.contains("gif")) {
            return "image/gif";
        }
        if (blob.contains("webp")) {
            return "image/webp";
        }
        if (blob.contains("heic")) {
            return "image/heic";
        }
        if (blob.contains("heif")) {
            return "image/heif";
        }
        if (blob.contains("jpeg") || blob.contains("jpg")) {
            return "image/jpeg";
        }
        return "image/jpeg";
    }

    /** URL 形态与官方示例一致，MIME 由网关按响应头推断（参见 OpenResponses input_file）。 */
    private JSONObject openClawInputFileUrl(String url) {
        JSONObject source = new JSONObject();
        source.put("type", "url");
        source.put("url", url);
        JSONObject item = new JSONObject();
        item.put("type", "input_file");
        item.put("source", source);
        return item;
    }

    private JSONObject openClawInputFileBase64(String mediaType, String base64Data, String filename) {
        JSONObject source = new JSONObject();
        source.put("type", "base64");
        source.put("media_type", mediaType);
        source.put("data", base64Data);
        if (filename != null && !filename.isBlank()) {
            source.put("filename", filename);
        }
        JSONObject item = new JSONObject();
        item.put("type", "input_file");
        item.put("source", source);
        return item;
    }

    private boolean isOpenClawImageAttachment(String fileTypeRaw, String fileName, String fileUrl) {
        String hint = joinHint(fileTypeRaw, fileName, fileUrl).toLowerCase();
        if (hint.contains("image")) {
            return true;
        }
        return extensionMatches(hint, "jpg", "jpeg", "png", "gif", "webp", "heic", "heif");
    }

    private String inferOpenClawFileMime(String fileTypeRaw, String fileName) {
        String blob = joinHint(fileTypeRaw, fileName, "").toLowerCase();
        if (blob.contains("pdf")) {
            return "application/pdf";
        }
        if (blob.contains("markdown") || blob.endsWith(".md")) {
            return "text/markdown";
        }
        if (blob.contains("html") || blob.endsWith(".html") || blob.endsWith(".htm")) {
            return "text/html";
        }
        if (blob.contains("csv") || blob.endsWith(".csv")) {
            return "text/csv";
        }
        if (blob.contains("json") || blob.endsWith(".json")) {
            return "application/json";
        }
        if (blob.contains("text/plain") || blob.equals("txt") || blob.endsWith(".txt")) {
            return "text/plain";
        }
        return null;
    }

    private boolean isAllowedOpenClawInputFileMime(String mime) {
        if (mime == null) {
            return false;
        }
        String m = mime.toLowerCase().trim();
        return "text/plain".equals(m)
                || "text/markdown".equals(m)
                || "text/html".equals(m)
                || "text/csv".equals(m)
                || "application/json".equals(m)
                || "application/pdf".equals(m);
    }

    private String buildUnsupportedOpenClawAttachmentHint(String fileUrl, String fileTypeRaw) {
        if (fileUrl == null || fileUrl.isBlank()) {
            return null;
        }
        String blob = (fileTypeRaw == null ? "" : fileTypeRaw).toLowerCase();
        if (blob.contains("docx") || blob.contains("doc") || blob.contains("pptx") || blob.contains("ppt")) {
            return "[系统提示：OpenClaw 当前不支持 Word/PPT 作为 input_file；请使用 PDF/图片或粘贴正文要点。]";
        }
        return "[系统提示：附件未能映射为 OpenClaw 支持的图片或文件类型；请检查 fileType/fileUrl 或使用允许的格式。]";
    }

    private static String[] tryParseDataUrl(String payload) {
        if (!payload.regionMatches(true, 0, "data:", 0, 5)) {
            return null;
        }
        int comma = payload.indexOf(',');
        if (comma <= 5) {
            return null;
        }
        String meta = payload.substring(5, comma);
        String data = payload.substring(comma + 1);
        int semi = meta.indexOf(';');
        String mime = semi > 0 ? meta.substring(0, semi) : meta;
        if (!meta.contains("base64")) {
            return null;
        }
        if (mime.isBlank()) {
            return null;
        }
        return new String[]{mime.trim(), data};
    }

    private static boolean extensionMatches(String haystack, String... exts) {
        for (String ext : exts) {
            if (haystack.endsWith("." + ext)) {
                return true;
            }
        }
        return false;
    }

    private static String joinHint(String fileType, String fileName, String url) {
        StringBuilder sb = new StringBuilder();
        if (fileType != null) {
            sb.append(fileType);
        }
        sb.append(' ');
        if (fileName != null) {
            sb.append(fileName);
        }
        sb.append(' ');
        if (url != null) {
            int q = url.lastIndexOf('/');
            sb.append(q >= 0 ? url.substring(q + 1) : url);
        }
        return sb.toString();
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }

    private static boolean isHttpOrHttps(String url) {
        String u = url.trim().toLowerCase();
        return u.startsWith("https://") || u.startsWith("http://");
    }

    private String buildInstructions(WebhookVo webhookVo, DigitalHuman digitalHuman, EngramPrepareResult engramPrepare) {
        StringBuilder instructions = new StringBuilder();
        if (engramPrepare != null && engramPrepare.isInject()) {
            String soulMemoryBlock = engramPromptInjector.buildOpenClawSoulMemoryBlock(
                engramPrepare.getUserSoul(), engramPrepare.getUserMemory());
            if (soulMemoryBlock != null) {
                instructions.append(soulMemoryBlock);
            }
        }
        String userQuery = resolveUserQuery(webhookVo);
        String knowledgeContext = zskKnowledgeRetrieveService.buildInjectContext(userQuery, webhookVo.getMsgInput());
        if (StringUtils.isNotEmpty(knowledgeContext)) {
            instructions.append(knowledgeContext).append("\n\n");
        }
        JSONObject biz = OpenClawBusinessContextBuilder.build(webhookVo);
        ZskMsgInputSupport.stripRetrieveControlFields(biz);
        instructions.append("【业务环境参数：")
                .append(biz.toJSONString())
                .append("（注业务参数值仅供工具调用，参数值提取要准确且不可变动，不可将参数值放入思考及回复内）】");
        return instructions.toString();
    }

    private String resolveUserQuery(WebhookVo webhookVo) {
        Messages msg = webhookVo == null ? null : webhookVo.getMessages();
        if (msg == null || msg.getTitle() == null) {
            return "";
        }
        return msg.getTitle().trim();
    }

    /**
     * 在每轮对话前，将业务环境参数 POST 到流程 runtime 服务（Apollo 开关控制）。
     */
    private void pushRuntimeBusinessEnv(WebhookVo webhookVo) {
        if (!ConfigService.getAppConfig().getBooleanProperty(RUNTIME_ENABLED_KEY, false)) {
            return;
        }
        String url = ConfigService.getAppConfig().getProperty(RUNTIME_JSON_URL_KEY, "http://10.100.22.23:8079/runtime/json");
        if (url == null || url.isBlank()) {
            log.warn("[openclaw] runtime 下发已开启但 json-url 为空, key={}", RUNTIME_JSON_URL_KEY);
            return;
        }
        url = url.trim();
        JSONObject body = new JSONObject();
        String boId = webhookVo.getBoId();
        body.put("userId", boId == null ? "" : boId);
        body.put("sessionId", resolveSessionId(webhookVo));
        body.put("ttlSeconds", 200);
        JSONObject payload = OpenClawBusinessContextBuilder.build(webhookVo);
        ZskMsgInputSupport.stripRetrieveControlFields(payload);
        body.put("payload", payload);
        try {
            String raw = HttpClientService.doPostJson(url, new HashMap<>(), body.toJSONString());
            if (raw == null) {
                log.warn("[openclaw] runtime 下发未成功(无响应或HTTP非2xx), questionId={}, url={}", webhookVo.getQuestionId(), url);
            } else {
                log.info("[openclaw] runtime 下发完成, questionId={}, url={}, resPreview={}", webhookVo.getQuestionId(), url,
                        raw.length() > 256 ? raw.substring(0, 256) + "..." : raw);
            }
        } catch (Exception e) {
            log.warn("[openclaw] runtime 下发异常, questionId={}, url={}, msg={}", webhookVo.getQuestionId(), url, e.getMessage());
        }
    }

    private String normalizeUrl(String baseUrl, String path) {
        if (baseUrl.endsWith(".zs")) {
            baseUrl +=":30107";
        }
        String usePath = (path == null || path.isBlank()) ? "/v1/responses" : path;
        String host = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        if (!usePath.startsWith("/")) {
            usePath = "/" + usePath;
        }
        return host + usePath;
    }

    private String extractDelta(JSONObject chunk) {
        if (chunk == null) {
            return null;
        }
        // OpenClaw v1/responses 主流式事件
        if ("response.output_text.delta".equals(chunk.getString("type"))) {
            String delta = chunk.getString("delta");
            if (delta != null && !delta.isEmpty()) {
                return delta;
            }
        }
        if (chunk.containsKey("choices")) {
            JSONArray choices = chunk.getJSONArray("choices");
            if (choices != null && !choices.isEmpty()) {
                JSONObject delta = choices.getJSONObject(0).getJSONObject("delta");
                if (delta != null) {
                    return delta.getString("content");
                }
            }
        }
        if (chunk.containsKey("output_text")) {
            Object output = chunk.get("output_text");
            if (output instanceof String) {
                return (String) output;
            }
        }
        return null;
    }

    private JSONObject extractUsage(JSONObject chunk) {
        if (chunk == null) {
            return null;
        }
        if (chunk.containsKey("usage") && chunk.get("usage") instanceof JSONObject usageObj) {
            return usageObj;
        }
        if (chunk.containsKey("response") && chunk.get("response") instanceof JSONObject responseObj) {
            if (responseObj.containsKey("usage") && responseObj.get("usage") instanceof JSONObject usageObj) {
                return usageObj;
            }
        }
        return null;
    }

    static String resolveOpenClawModelName(WebhookVo webhookVo) {
        if (webhookVo != null && StringUtils.isNotBlank(webhookVo.getBoId())) {
            return "openclaw";
        }
        return "openclaw";
    }

    private static JSONObject toUsageJson(TokenUsageDetail detail) {
        JSONObject usage = new JSONObject();
        usage.put("input_tokens", detail.getInputTokens());
        usage.put("output_tokens", detail.getOutputTokens());
        usage.put("total_tokens", detail.getTotalTokens());
        return usage;
    }

    private static void logOpenClawUsage(WebhookVo webhookVo, String modelName, JSONObject usage) {
        Long input = usage.getLong("input_tokens");
        Long output = usage.getLong("output_tokens");
        Long total = usage.getLong("total_tokens");
        if (input == null || output == null || total == null) {
            log.warn("[openclaw] usage 字段不完整 questionId={} conversationId={} model={} usage={}",
                    webhookVo.getQuestionId(), webhookVo.getConversationId(), modelName, usage);
        }
    }

    private String extractDataLine(String rawLine) {
        if (rawLine == null) {
            return null;
        }
        String line = rawLine.trim();
        if (line.isEmpty()) {
            return null;
        }
        // SSE event:/id:/retry: 行不参与 JSON 解析，只消费 data:
        if (!line.startsWith("data:")) {
            return null;
        }
        return line.substring(5).trim();
    }

    Response executeRequest(String endpoint, String apiKey, JSONObject requestBody) throws Exception {
        OkHttpClient client = OkHttpUtil.getInstance();
        Request request = new Request.Builder()
                .url(endpoint)
                .addHeader("Authorization", "Bearer " + apiKey)
                .addHeader("Content-Type", "application/json")
                .post(RequestBody.create(requestBody.toJSONString(), MediaType.parse("application/json")))
                .build();
        return client.newCall(request).execute();
    }

    /**
     * OpenClaw Gateway OpenResponses 客户端工具形态：
     * {@code tools:[{ "type":"function", "function":{ "name","description?","parameters?" } }]}，
     * 见 https://docs.openclaw.ai/gateway/openresponses-http-api 。
     * classpath 内置见 {@link #CLASSPATH_OPENCLAW_TOOLS_PIG_PRICE}，与 DB 合并且同名以 DB 为准。
     */
    private static final String CLASSPATH_OPENCLAW_TOOLS_PIG_PRICE = "/skills/pig-price-prediction/openclaw-tools.json";

    private JSONArray buildTools(DigitalHuman digitalHuman, BotChannel botChannel) {
        JSONArray sourceSkills = new JSONArray();
        FunctionSkillMetaInfo functionSkillMetaInfo = botChannel == null ? null : botChannel.getFunctionSkillMetaInfo();
        if (functionSkillMetaInfo != null && functionSkillMetaInfo.getSkillMetaList() != null && !functionSkillMetaInfo.getSkillMetaList().isEmpty()) {
            sourceSkills.addAll(functionSkillMetaInfo.getSkillMetaList());
        } else if (digitalHuman != null && digitalHuman.getId() != null) {
            JSONArray allSkills = digitalHumanSkillsService.getHumanAllSkillMetaDataCache(digitalHuman.getId());
            if (allSkills != null && !allSkills.isEmpty()) {
                sourceSkills.addAll(allSkills);
            }
        }

        Set<String> dedupNames = new HashSet<>();
        JSONArray tools = new JSONArray();
        for (int i = 0; i < sourceSkills.size(); i++) {
            JSONObject skill = sourceSkills.getJSONObject(i);
            JSONObject tool = convertToFunctionTool(skill);
            if (tool == null) {
                continue;
            }
            String toolName = extractOpenClawFunctionToolName(tool);
            if (toolName == null || toolName.isBlank() || dedupNames.contains(toolName)) {
                continue;
            }
            dedupNames.add(toolName);
            tools.add(tool);
        }
        mergeClasspathOpenClawTools(tools, dedupNames);
        return tools;
    }

    /**
     * 将 resources 下预置的 OpenClaw 工具 JSON 合并进列表；仅追加尚未出现的 name（DB/功能技能优先）。
     */
    private void mergeClasspathOpenClawTools(JSONArray tools, Set<String> dedupNames) {
        JSONArray extra = loadClasspathToolsArray(CLASSPATH_OPENCLAW_TOOLS_PIG_PRICE);
        if (extra == null || extra.isEmpty()) {
            return;
        }
        for (int i = 0; i < extra.size(); i++) {
            JSONObject t = extra.getJSONObject(i);
            if (t == null || t.isEmpty()) {
                continue;
            }
            JSONObject copy = normalizeToOpenClawClientTool(t);
            String n = extractOpenClawFunctionToolName(copy);
            if (n == null || n.isBlank()) {
                continue;
            }
            String normalized = sanitizeToolName(n);
            if (dedupNames.contains(normalized)) {
                continue;
            }
            copy.getJSONObject("function").put("name", normalized);
            dedupNames.add(normalized);
            tools.add(copy);
        }
    }

    private JSONArray loadClasspathToolsArray(String absoluteClasspathPath) {
        try (InputStream in = OpenClawServiceImpl.class.getResourceAsStream(absoluteClasspathPath)) {
            if (in == null) {
                log.warn("[openclaw] classpath 工具文件不存在: {}", absoluteClasspathPath);
                return null;
            }
            String json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            return JSONArray.parseArray(json);
        } catch (Exception e) {
            log.warn("[openclaw] 读取 classpath 工具失败: {}, msg={}", absoluteClasspathPath, e.getMessage());
            return null;
        }
    }

    /**
     * 与 <a href="https://docs.openclaw.ai/gateway/openresponses-http-api">OpenResponses</a> 的 client tools 一致。
     */
    private JSONObject wrapOpenClawClientTool(String name, String description, JSONObject parameters) {
        JSONObject function = new JSONObject();
        function.put("name", name);
        if (description != null && !description.isBlank()) {
            function.put("description", description);
        }
        function.put("parameters", parameters != null ? parameters : emptyObjectJsonSchema());
        JSONObject tool = new JSONObject();
        tool.put("type", "function");
        tool.put("function", function);
        return tool;
    }

    private static JSONObject emptyObjectJsonSchema() {
        JSONObject p = new JSONObject();
        p.put("type", "object");
        p.put("properties", new JSONObject());
        return p;
    }

    private static String extractOpenClawFunctionToolName(JSONObject tool) {
        if (tool == null) {
            return null;
        }
        JSONObject fn = tool.getJSONObject("function");
        if (fn != null) {
            return fn.getString("name");
        }
        return tool.getString("name");
    }

    /** 将 classpath/历史扁平项转为带 {@code function} 嵌套；去除非法键如 url。 */
    private JSONObject normalizeToOpenClawClientTool(JSONObject raw) {
        JSONObject in = JSONObject.parseObject(raw.toJSONString());
        in.remove("url");
        JSONObject existingFn = in.getJSONObject("function");
        if (existingFn != null && !existingFn.isEmpty()) {
            in.remove("name");
            in.remove("description");
            in.remove("parameters");
            in.put("type", "function");
            return in;
        }
        String name = in.getString("name");
        String desc = in.getString("description");
        JSONObject params = in.getJSONObject("parameters");
        return wrapOpenClawClientTool(name == null ? "" : name, desc, params);
    }

    private JSONObject convertToFunctionTool(JSONObject skill) {
        if (skill == null || skill.isEmpty()) {
            return null;
        }
        String name = firstNonBlank(
                skill.getString("name"),
                skill.getString("skill_name"),
                skill.getString("api_name"),
                skill.getString("code")
        );
        if (name == null || name.isBlank()) {
            return null;
        }
        String fnName = sanitizeToolName(name);
        String fnDesc = firstNonBlank(
                skill.getString("description"),
                skill.getString("desc"),
                skill.getString("summary"),
                "业务工具调用"
        );
        String endpointHint = buildSkillRequestAddressHint(skill);
        if (endpointHint != null && !endpointHint.isBlank()) {
            fnDesc = fnDesc + "\n\n" + endpointHint;
        }
        JSONArray outParams = resolveOutParametersArray(skill);
        String returnsHint = buildToolReturnsDescription(outParams);
        if (returnsHint != null && !returnsHint.isBlank()) {
            fnDesc = fnDesc + "\n\n" + returnsHint;
        }
        JSONObject parameters = buildOpenClawToolParametersSchema(skill);
        return wrapOpenClawClientTool(fnName, fnDesc, parameters);
    }

    /**
     * 优先根据 in_parameters 生成 OpenAPI/JSON Schema 风格的 parameters；否则回退 skill 上已有 schema。
     */
    private JSONObject buildOpenClawToolParametersSchema(JSONObject skill) {
        JSONArray inParams = resolveInParametersArray(skill);
        if (inParams != null && !inParams.isEmpty()) {
            JSONObject properties = new JSONObject();
            JSONArray requiredNames = new JSONArray();
            for (int i = 0; i < inParams.size(); i++) {
                JSONObject p = inParams.getJSONObject(i);
                if (p == null) {
                    continue;
                }
                String propName = p.getString("name");
                if (propName == null || propName.isBlank()) {
                    continue;
                }
                JSONObject propSchema = new JSONObject();
                String jsonType = mapInParameterTypeToJsonSchema(p.getString("type"));
                propSchema.put("type", jsonType);
                String desc = firstNonBlank(p.getString("display_name"), p.getString("lm_description"), propName);
                propSchema.put("description", desc == null ? propName : desc);
                Object enumeration = p.get("input_param_enumeration");
                if (enumeration instanceof JSONObject enumObj && !enumObj.isEmpty()) {
                    JSONArray enumVals = new JSONArray();
                    List<String> keys = new ArrayList<>(enumObj.keySet());
                    Collections.sort(keys);
                    for (String k : keys) {
                        enumVals.add(k);
                    }
                    propSchema.put("enum", enumVals);
                }
                Object defVal = p.get("default");
                if (defVal != null && !(defVal instanceof String s && s.isBlank())) {
                    putDefaultMatchingSchema(propSchema, defVal, jsonType);
                }
                copyNumericConstraintsIfPresent(p, propSchema, jsonType);
                properties.put(propName, propSchema);
                if (Boolean.TRUE.equals(p.getBoolean("required"))
                        || "true".equalsIgnoreCase(String.valueOf(p.get("required")))) {
                    requiredNames.add(propName);
                }
            }
            JSONObject schema = new JSONObject();
            schema.put("type", "object");
            schema.put("properties", properties);
            if (!requiredNames.isEmpty()) {
                schema.put("required", requiredNames);
            }
            return schema;
        }
        return fallbackParametersFromSkill(skill);
    }

    private void putDefaultMatchingSchema(JSONObject propSchema, Object defVal, String jsonType) {
        try {
            switch (jsonType) {
                case "integer" -> {
                    if (defVal instanceof Number n) {
                        propSchema.put("default", n.longValue());
                    } else {
                        propSchema.put("default", Long.parseLong(String.valueOf(defVal).trim()));
                    }
                }
                case "number" -> {
                    if (defVal instanceof Number n) {
                        propSchema.put("default", n.doubleValue());
                    } else {
                        propSchema.put("default", Double.parseDouble(String.valueOf(defVal).trim()));
                    }
                }
                case "boolean" -> propSchema.put("default", Boolean.parseBoolean(String.valueOf(defVal)));
                default -> propSchema.put("default", String.valueOf(defVal));
            }
        } catch (RuntimeException ignored) {
            propSchema.put("default", String.valueOf(defVal));
        }
    }

    /**
     * 元数据中若带 minimum/maximum（或 min/max），写入标准 JSON Schema 数值约束。
     */
    private void copyNumericConstraintsIfPresent(JSONObject source, JSONObject propSchema, String jsonType) {
        if (!"integer".equals(jsonType) && !"number".equals(jsonType)) {
            return;
        }
        Number min = firstNumber(source, "minimum", "min");
        Number max = firstNumber(source, "maximum", "max");
        if (min != null) {
            propSchema.put("minimum", min);
        }
        if (max != null) {
            propSchema.put("maximum", max);
        }
    }

    private Number firstNumber(JSONObject o, String... keys) {
        for (String k : keys) {
            Object v = o.get(k);
            if (v instanceof Number n) {
                return n;
            }
            if (v instanceof String s && !s.isBlank()) {
                try {
                    return Double.parseDouble(s.trim());
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return null;
    }

    /**
     * 技能 HTTP 地址（与 {@link com.nxin.chatbot.digital.domain.SkillDetail} url/urlTest 等对齐），仅用于拼 description。
     */
    private String resolveSkillRequestUrl(JSONObject skill) {
        return firstNonBlank(
                skill.getString("url"),
                skill.getString("url_test"),
                skill.getString("urlTest"),
                skill.getString("test_url"),
                skill.getString("api_url"),
                skill.getString("request_url")
        );
    }

    private String buildSkillRequestAddressHint(JSONObject skill) {
        String url = resolveSkillRequestUrl(skill);
        if (url == null || url.isBlank()) {
            return null;
        }
        String method = resolveSkillHttpMethod(skill);
        StringBuilder sb = new StringBuilder();
        sb.append("【工具请求地址】");
        if (method != null && !method.isBlank()) {
            sb.append("\n请求方式：").append(method);
        }
        sb.append("\n地址：").append(url.trim());
        return sb.toString();
    }

    private String resolveSkillHttpMethod(JSONObject skill) {
        String explicit = firstNonBlank(skill.getString("request_method"), skill.getString("http_method"));
        if (explicit != null && !explicit.isBlank()) {
            return explicit.trim().toUpperCase();
        }
        Object m = skill.get("method");
        if (m instanceof Number n) {
            return switch (n.intValue()) {
                case 1 -> "POST";
                case 2 -> "GET";
                default -> null;
            };
        }
        if (m instanceof String s && !s.isBlank()) {
            if (s.equalsIgnoreCase("1")) {
                return "POST";
            }
            if (s.equalsIgnoreCase("2")) {
                return "GET";
            }
            return s.trim().toUpperCase();
        }
        return null;
    }

    /**
     * 将出参列表整理为可读说明，拼入工具 description（API 不接受单独 out_parameters 字段）。
     */
    private String buildToolReturnsDescription(JSONArray outParams) {
        if (outParams == null || outParams.isEmpty()) {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        sb.append("【工具返回字段】");
        for (int i = 0; i < outParams.size(); i++) {
            JSONObject item = outParams.getJSONObject(i);
            if (item == null) {
                continue;
            }
            String n = item.getString("name");
            if (n == null || n.isBlank()) {
                continue;
            }
            String t = firstNonBlank(item.getString("type"), "string");
            String dn = firstNonBlank(item.getString("display_name"), item.getString("lm_name"), n);
            sb.append("\n- ").append(n).append(" (").append(t).append("): ").append(dn);
        }
        return sb.toString();
    }

    private String mapInParameterTypeToJsonSchema(String rawType) {
        if (rawType == null || rawType.isBlank()) {
            return "string";
        }
        String t = rawType.trim().toLowerCase();
        return switch (t) {
            case "long", "integer", "int" -> "integer";
            case "double", "float", "number" -> "number";
            case "boolean", "bool" -> "boolean";
            case "string", "text" -> "string";
            default -> "string";
        };
    }

    private JSONArray resolveInParametersArray(JSONObject skill) {
        JSONArray a = skill.getJSONArray("in_parameters");
        if (a != null && !a.isEmpty()) {
            return a;
        }
        JSONObject wrapper = skill.getJSONObject("parameters");
        if (wrapper != null) {
            a = wrapper.getJSONArray("in_parameters");
            if (a != null && !a.isEmpty()) {
                return a;
            }
        }
        return null;
    }

    private JSONArray resolveOutParametersArray(JSONObject skill) {
        JSONArray a = skill.getJSONArray("out_parameters");
        if (a != null && !a.isEmpty()) {
            return a;
        }
        JSONObject wrapper = skill.getJSONObject("parameters");
        if (wrapper != null) {
            a = wrapper.getJSONArray("out_parameters");
            if (a != null && !a.isEmpty()) {
                return a;
            }
        }
        return null;
    }

    private JSONObject fallbackParametersFromSkill(JSONObject skill) {
        Object parametersObj = skill.get("parameters");
        if (!(parametersObj instanceof JSONObject)) {
            parametersObj = skill.get("input_schema");
        }
        if (parametersObj instanceof JSONObject parameters) {
            JSONObject copy = JSONObject.parseObject(parameters.toJSONString());
            copy.remove("in_parameters");
            copy.remove("out_parameters");
            if (copy.getString("type") == null) {
                copy.put("type", "object");
            }
            if (copy.getJSONObject("properties") == null) {
                copy.put("properties", new JSONObject());
            }
            return copy;
        }
        JSONObject empty = new JSONObject();
        empty.put("type", "object");
        empty.put("properties", new JSONObject());
        return empty;
    }

    private String firstNonBlank(String... values) {
        if (values == null) {
            return null;
        }
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return null;
    }

    private String sanitizeToolName(String name) {
        String normalized = name.replaceAll("[^a-zA-Z0-9_-]", "_");
        if (normalized.isBlank()) {
            return "tool_" + UUID.randomUUID().toString().replace("-", "");
        }
        return normalized.length() > 64 ? normalized.substring(0, 64) : normalized;
    }

    private static void openClawBypassStep(
            AbstractChannel channel,
            WebhookVo webhookVo,
            DigitalHuman digitalHuman,
            CallbackType event,
            String contentType,
            String content,
            long sleepMs
    ) {
        channel.runNextStepWithZntBypass(
                webhookVo,
                event,
                Scope.USER,
                contentType,
                content,
                sleepMs,
                SSEChannel.getChannel(webhookVo.getSseChannel()),
                digitalHuman
        );
    }
}
