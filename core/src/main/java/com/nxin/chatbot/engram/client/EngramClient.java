package com.nxin.chatbot.engram.client;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.engram.config.EngramProperties;
import com.nxin.chatbot.engram.support.EngramLogSupport;
import com.nxin.common.utils.OkHttpClientManager;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

/**
 * Engram REST 客户端（best-effort，异常向上抛由编排层降级）。
 */
@Slf4j
@Component
public class EngramClient {

    private final EngramProperties properties;

    public EngramClient(EngramProperties properties) {
        this.properties = properties;
    }

    public String openSession(String authorization, String hostRef) throws Exception {
        JSONObject body = new JSONObject();
        if (hostRef != null && !hostRef.isBlank()) {
            body.put("host_ref", hostRef);
        }
        String response = post("openSession", "/v1/sessions", body.toJSONString(), authorization,
            properties.getWriteTimeoutMs());
        JSONObject json = JSONObject.parseObject(response);
        return json == null ? null : json.getString("session_id");
    }

    public String recall(String authorization, String query, int k) throws Exception {
        JSONObject body = new JSONObject();
        body.put("query", query);
        body.put("k", k);
        String response = post("recall", "/v1/recall", body.toJSONString(), authorization,
            properties.getReadTimeoutMs());
        JSONObject json = JSONObject.parseObject(response);
        return json == null ? "" : json.getString("injected_text");
    }

    public JSONObject getSoul(String authorization) throws Exception {
        String response = get("getSoul", "/v1/soul", authorization, properties.getReadTimeoutMs());
        return response == null || response.isBlank() ? new JSONObject() : JSONObject.parseObject(response);
    }

    public void syncTurn(String authorization, String sessionId, String userMsg, String assistantMsg, int turnIdx)
        throws Exception {
        JSONObject body = new JSONObject();
        body.put("user_msg", userMsg);
        body.put("assistant_msg", assistantMsg);
        body.put("turn_idx", turnIdx);
        post("syncTurn", "/v1/sessions/" + sessionId + "/turns", body.toJSONString(), authorization,
            properties.getWriteTimeoutMs());
    }

    public void closeSession(String authorization, String sessionId) throws Exception {
        post("closeSession", "/v1/sessions/" + sessionId + "/close?wait=false", "{}", authorization,
            properties.getWriteTimeoutMs());
    }

    private String get(String operation, String path, String authorization, int timeoutMs) throws Exception {
        String fullUrl = url(path);
        long start = System.currentTimeMillis();
        log.info("[engram] {} req url={} timeoutMs={} auth={}",
            operation, fullUrl, timeoutMs, EngramLogSupport.maskAuthorization(authorization));
        try {
            String response = OkHttpClientManager.getRequest(fullUrl, authHeaders(authorization), timeoutMs);
            log.info("[engram] {} ok elapsedMs={} url={} resp={}",
                operation, elapsed(start), fullUrl, EngramLogSupport.previewResponse(response));
            return response;
        } catch (RuntimeException ex) {
            log.warn("[engram] {} failed elapsedMs={} url={} msg={}",
                operation, elapsed(start), fullUrl, ex.getMessage());
            throw ex;
        }
    }

    private String post(String operation, String path, String body, String authorization, int timeoutMs)
        throws Exception {
        String fullUrl = url(path);
        long start = System.currentTimeMillis();
        log.info("[engram] {} req url={} timeoutMs={} auth={} body={}",
            operation, fullUrl, timeoutMs, EngramLogSupport.maskAuthorization(authorization),
            EngramLogSupport.previewJsonBody(body));
        try {
            String response = OkHttpClientManager.postRequest(fullUrl, body, authHeaders(authorization), timeoutMs);
            log.info("[engram] {} ok elapsedMs={} url={} resp={}",
                operation, elapsed(start), fullUrl, EngramLogSupport.previewResponse(response));
            return response;
        } catch (RuntimeException ex) {
            log.warn("[engram] {} failed elapsedMs={} url={} msg={}",
                operation, elapsed(start), fullUrl, ex.getMessage());
            throw ex;
        }
    }

    private static long elapsed(long startMs) {
        return System.currentTimeMillis() - startMs;
    }

    private String url(String path) {
        return properties.apiUrl(path);
    }

    private static Map<String, String> authHeaders(String authorization) {
        Map<String, String> headers = new HashMap<>(4);
        headers.put("Authorization", authorization);
        headers.put("Content-Type", "application/json");
        headers.put("Accept", "application/json");
        return headers;
    }
}
