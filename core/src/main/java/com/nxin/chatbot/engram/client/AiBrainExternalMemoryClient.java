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
 * AI Brain 外部模型记忆客户端（{@code /brain/external/*}）。
 */
@Slf4j
@Component
public class AiBrainExternalMemoryClient {

    private final EngramProperties properties;

    public AiBrainExternalMemoryClient(EngramProperties properties) {
        this.properties = properties;
    }

    /**
     * @return 响应 {@code data} 节点；失败或 {@code status!=1} 时返回 {@code null}
     */
    public JSONObject recall(String authorization, JSONObject requestBody) throws Exception {
        String response = post("aiBrainRecall", "/brain/external/memory/recall",
            requestBody.toJSONString(), authorization, properties.getReadTimeoutMs());
        return extractData(response);
    }

    /**
     * @return 响应 {@code data} 节点（含 conversation、inserted 等）
     */
    public JSONObject commitTurn(String authorization, JSONObject requestBody) throws Exception {
        String response = post("aiBrainCommit", "/brain/external/turns/commit",
            requestBody.toJSONString(), authorization, properties.getCommit().getTimeoutMs());
        return extractData(response);
    }

    private static JSONObject extractData(String response) {
        if (response == null || response.isBlank()) {
            return null;
        }
        JSONObject root = JSONObject.parseObject(response);
        if (root == null) {
            return null;
        }
        Integer status = root.getInteger("status");
        if (status != null && status != 1) {
            return null;
        }
        return root.getJSONObject("data");
    }

    private String post(String operation, String path, String body, String authorization, int timeoutMs)
        throws Exception {
        String fullUrl = properties.aiBrainApiUrl(path);
        long start = System.currentTimeMillis();
        log.info("[engram] {} backend=ai-brain req url={} timeoutMs={} auth={} body={}",
            operation, fullUrl, timeoutMs, EngramLogSupport.maskAuthorization(authorization),
            EngramLogSupport.previewJsonBody(body));
        try {
            String response = OkHttpClientManager.postRequest(fullUrl, body, authHeaders(authorization), timeoutMs);
            log.info("[engram] {} backend=ai-brain ok elapsedMs={} url={} resp={}",
                operation, elapsed(start), fullUrl, EngramLogSupport.previewResponse(response));
            return response;
        } catch (RuntimeException ex) {
            log.warn("[engram] {} backend=ai-brain failed elapsedMs={} url={} msg={}",
                operation, elapsed(start), fullUrl, ex.getMessage());
            throw ex;
        }
    }

    private static long elapsed(long startMs) {
        return System.currentTimeMillis() - startMs;
    }

    private static Map<String, String> authHeaders(String authorization) {
        Map<String, String> headers = new HashMap<>(4);
        headers.put("Authorization", authorization);
        headers.put("Content-Type", "application/json");
        headers.put("Accept", "application/json");
        return headers;
    }
}
