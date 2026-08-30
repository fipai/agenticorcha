package com.nxin.chatbot.knowledge.zsk.client;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.ctrip.framework.apollo.ConfigService;
import com.nxin.chatbot.knowledge.zsk.ZskKnowledgeConstants;
import com.nxin.chatbot.knowledge.zsk.model.ZskRetrieveChunk;
import com.nxin.chatbot.knowledge.zsk.model.ZskRetrieveParams;
import com.nxin.common.utils.HttpClientService;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * ZSK HTTP 客户端：用户知识库列表、开放召回。
 */
@Slf4j
@Component
public class ZskKnowledgeApiClient {

    private static final long HTTP_TIMEOUT_SECONDS = 30L;

    /**
     * 拉取当前用户可见 ZSK 知识库列表（管理端 CAS Cookie 转发）。
     */
    public JSONObject listUserKnowledgeBases(String cookie, boolean includeShared) {
        JSONObject fail = new JSONObject();
        fail.put("success", false);
        if (StringUtils.isBlank(cookie)) {
            fail.put("message", "未携带 CAS 登录信息");
            fail.put("httpStatus", 401);
            return fail;
        }
        String url = resolveDomain() + ZskKnowledgeConstants.USER_KB_LIST_PATH + "?include_shared=" + includeShared;
        Map<String, String> headers = buildOptionalApiKeyHeaders();
        headers.put("Cookie", cookie);
        try {
            String body = HttpClientService.doGet(url, headers, HTTP_TIMEOUT_SECONDS);
            return parseListResponse(body);
        } catch (RuntimeException e) {
            log.error("[zsk] listUserKnowledgeBases error, url={}", url, e);
            fail.put("message", "调用知识中台异常：" + e.getMessage());
            return fail;
        }
    }

    /**
     * 开放召回（无用户 JWT，需 {@code X-Open-Retrieve-Api-Key}）。
     */
    public List<ZskRetrieveChunk> openRetrieve(ZskRetrieveParams params) {
        if (params == null || !params.hasRetrieveScope()) {
            return List.of();
        }
        String apiKey = ConfigService.getAppConfig().getProperty(ZskKnowledgeConstants.APOLLO_OPEN_RETRIEVE_API_KEY, "");
        if (StringUtils.isBlank(apiKey)) {
            log.warn("[zsk] open retrieve skipped: api key not configured");
            return List.of();
        }
        String url = resolveDomain() + ZskKnowledgeConstants.OPEN_RETRIEVE_PATH;
        JSONObject body = new JSONObject();
        body.put("query", StringUtils.defaultString(params.getQuery()));
        if (!params.getKnowledgeBaseIds().isEmpty()) {
            body.put(ZskKnowledgeConstants.FIELD_KNOWLEDGE_BASE_IDS, params.toKnowledgeBaseIdsJson());
        }
        if (!params.getKnowledgeIds().isEmpty()) {
            body.put(ZskKnowledgeConstants.FIELD_KNOWLEDGE_IDS, params.toKnowledgeIdsJson());
        }
        body.put(ZskKnowledgeConstants.FIELD_MATCH_COUNT, params.getMatchCount());

        Map<String, String> headers = new HashMap<>(4);
        headers.put("Content-Type", "application/json");
        headers.put("X-Open-Retrieve-Api-Key", apiKey.trim());

        try {
            long timeoutSeconds = resolveOpenRetrieveTimeoutSeconds();
            String raw = HttpClientService.doPostJson(url, headers, body.toJSONString(), timeoutSeconds);
            return parseRetrieveChunks(raw);
        } catch (RuntimeException e) {
            log.error("[zsk] openRetrieve error, url={}, queryPreview={}", url,
                    truncate(params.getQuery(), 64), e);
            return List.of();
        }
    }

    private JSONObject parseListResponse(String body) {
        JSONObject fail = new JSONObject();
        fail.put("success", false);
        if (StringUtils.isBlank(body)) {
            fail.put("message", "知识中台无响应或鉴权失败，请重新登录管理后台");
            fail.put("httpStatus", 401);
            return fail;
        }
        JSONObject parsed = JSONObject.parseObject(body);
        if (parsed == null) {
            fail.put("message", "知识中台响应解析失败");
            return fail;
        }
        if (!parsed.getBooleanValue("success")) {
            fail.put("message", StringUtils.defaultIfBlank(parsed.getString("error"), "知识中台返回失败"));
            fail.put("httpStatus", 403);
            return fail;
        }
        if (parsed.getJSONArray("data") == null) {
            parsed.put("data", new JSONArray());
        }
        parsed.put("success", true);
        return parsed;
    }

    private List<ZskRetrieveChunk> parseRetrieveChunks(String raw) {
        if (StringUtils.isBlank(raw)) {
            log.warn("[zsk] open retrieve empty response");
            return List.of();
        }
        JSONObject parsed = JSONObject.parseObject(raw);
        if (parsed == null || !parsed.getBooleanValue("success")) {
            log.warn("[zsk] open retrieve failed: {}", truncate(raw, 256));
            return List.of();
        }
        JSONArray data = parsed.getJSONArray("data");
        if (data == null || data.isEmpty()) {
            return List.of();
        }
        List<ZskRetrieveChunk> chunks = new ArrayList<>(data.size());
        for (int i = 0; i < data.size(); i++) {
            JSONObject item = data.getJSONObject(i);
            if (item == null) {
                continue;
            }
            String content = StringUtils.trimToNull(item.getString("content"));
            if (content == null) {
                continue;
            }
            Double score = item.containsKey("score") ? item.getDouble("score") : null;
            chunks.add(ZskRetrieveChunk.of(
                    item.getString("knowledge_base_id"),
                    item.getString("knowledge_id"),
                    content,
                    score,
                    item.getString("match_type")
            ));
        }
        return chunks;
    }

    private Map<String, String> buildOptionalApiKeyHeaders() {
        Map<String, String> headers = new HashMap<>(2);
        String apiKey = ConfigService.getAppConfig().getProperty(ZskKnowledgeConstants.APOLLO_ZSK_API_KEY, "");
        if (StringUtils.isNotBlank(apiKey)) {
            headers.put("X-API-Key", apiKey.trim());
        }
        return headers;
    }

    private String resolveDomain() {
        String domain = ConfigService.getAppConfig().getProperty(
                ZskKnowledgeConstants.APOLLO_ZSK_DOMAIN, ZskKnowledgeConstants.DEFAULT_ZSK_DOMAIN);
        return StringUtils.removeEnd(domain.trim(), "/");
    }

    private long resolveOpenRetrieveTimeoutSeconds() {
        return ConfigService.getAppConfig().getIntProperty(
                ZskKnowledgeConstants.APOLLO_OPEN_RETRIEVE_TIMEOUT_SECONDS,
                ZskKnowledgeConstants.DEFAULT_OPEN_RETRIEVE_TIMEOUT_SECONDS);
    }

    private static String truncate(String text, int max) {
        if (text == null) {
            return "";
        }
        return text.length() <= max ? text : text.substring(0, max) + "...";
    }
}
