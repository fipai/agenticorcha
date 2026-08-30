package com.nxin.chatbot.common.client;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.common.utils.HttpClientService;
import java.util.HashMap;
import java.util.Map;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 第三方 AI Ability 技能同步 HTTP 客户端（get-range / push）。
 */
@Component
public class SkillSyncRemoteClient {

    private static final Logger logger = LoggerFactory.getLogger(SkillSyncRemoteClient.class);

    private static final String PATH_GET_RANGE = "/api/skills/sync/get-range";
    private static final String PATH_PUSH = "/api/skills/sync/push";
    private static final String HEADER_API_KEY = "X-API-Key";

    /** 审计日志中 process_desc 最大保留长度，超出部分截断并记录原长度 */
    private static final int AUDIT_PROCESS_DESC_MAX_LEN = 4096;

    /**
     * 查询接收方已同步游标范围。
     */
    public JSONObject getRange(String baseUrl, String apiKey, String sourceSystem) {
        return getRange(baseUrl, apiKey, sourceSystem, null);
    }

    /**
     * 查询接收方已同步游标范围（带批次号，便于三方对接审计日志关联）。
     */
    public JSONObject getRange(String baseUrl, String apiKey, String sourceSystem, String batchId) {
        String url = joinUrl(baseUrl, PATH_GET_RANGE);
        JSONObject body = new JSONObject();
        body.put("source_system", sourceSystem);
        return postJson("get-range", url, apiKey, body, batchId);
    }

    /**
     * 批量推送技能。
     */
    public JSONObject push(String baseUrl, String apiKey, JSONObject body) {
        return push(baseUrl, apiKey, body, null);
    }

    /**
     * 批量推送技能（带批次号，便于三方对接审计日志关联）。
     */
    public JSONObject push(String baseUrl, String apiKey, JSONObject body, String batchId) {
        String url = joinUrl(baseUrl, PATH_PUSH);
        return postJson("push", url, apiKey, body, batchId);
    }

    /**
     * 发送 POST JSON 请求，并打印三方入参/出参审计日志（不记录 apiKey）。
     */
    private JSONObject postJson(String api, String url, String apiKey, JSONObject body, String batchId) {
        if (StringUtils.isBlank(url) || StringUtils.isBlank(apiKey)) {
            logger.warn("[skill-sync] remote call skipped: url or apiKey blank");
            return null;
        }
        String batchTag = StringUtils.defaultIfBlank(batchId, "-");
        String requestForAudit = toAuditRequestJson(api, body);
        logger.info("[skill-sync-audit] batch={} api={} phase=request url={} body={}",
            batchTag, api, url, requestForAudit);

        Map<String, String> headers = new HashMap<>(4);
        headers.put("Content-Type", "application/json");
        headers.put(HEADER_API_KEY, apiKey);
        try {
            String response = HttpClientService.doPostJson(url, headers, body.toJSONString());
            if (StringUtils.isBlank(response)) {
                logger.warn("[skill-sync-audit] batch={} api={} phase=response url={} body=<empty>",
                    batchTag, api, url);
                return null;
            }
            logger.info("[skill-sync-audit] batch={} api={} phase=response url={} body={}",
                batchTag, api, url, response);
            return JSON.parseObject(response);
        } catch (RuntimeException e) {
            logger.error("[skill-sync-audit] batch={} api={} phase=error url={} message={}",
                batchTag, api, url, e.getMessage(), e);
            return null;
        }
    }

    /**
     * 生成可落审计日志的请求体副本：push 的 definition.process_desc 过长时截断并标注原长度。
     */
    private static String toAuditRequestJson(String api, JSONObject body) {
        if (body == null) {
            return "{}";
        }
        if (!"push".equals(api)) {
            return body.toJSONString();
        }
        JSONObject copy = JSON.parseObject(body.toJSONString());
        JSONArray items = copy.getJSONArray("items");
        if (items == null || items.isEmpty()) {
            return copy.toJSONString();
        }
        for (int i = 0; i < items.size(); i++) {
            JSONObject item = items.getJSONObject(i);
            if (item == null) {
                continue;
            }
            JSONObject definition = item.getJSONObject("definition");
            if (definition == null) {
                continue;
            }
            String processDesc = definition.getString("process_desc");
            if (StringUtils.isBlank(processDesc) || processDesc.length() <= AUDIT_PROCESS_DESC_MAX_LEN) {
                continue;
            }
            definition.put("process_desc_original_length", processDesc.length());
            definition.put("process_desc_truncated", true);
            definition.put("process_desc", processDesc.substring(0, AUDIT_PROCESS_DESC_MAX_LEN));
        }
        return copy.toJSONString();
    }

    /**
     * 拼接根地址与 API 路径。
     */
    private static String joinUrl(String baseUrl, String path) {
        String trimmed = StringUtils.trimToEmpty(baseUrl);
        if (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed + path;
    }
}
