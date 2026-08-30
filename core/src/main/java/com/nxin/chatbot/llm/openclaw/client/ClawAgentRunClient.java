package com.nxin.chatbot.llm.openclaw.client;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.common.utils.HttpClientService;
import lombok.extern.slf4j.Slf4j;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * ClawAgent Run API 客户端：提交 Run + 订阅 SSE assistant 增量。
 */
@Slf4j
@Component
public class ClawAgentRunClient {

    private static final OkHttpClient SSE_CLIENT = new OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build();

    public String submitRun(
        String baseUrl,
        String tenant,
        String principal,
        String agentId,
        String sessionKey,
        String message,
        JSONObject env
    ) throws IOException {
        String url = normalizeBase(baseUrl) + "/v1/agents/runs";
        JSONObject body = new JSONObject();
        body.put("message", message);
        body.put("agentId", agentId);
        body.put("sessionKey", sessionKey);
        if (env != null && !env.isEmpty()) {
            body.put("env", env);
        }
        Map<String, String> headers = clawHeaders(tenant, principal);
        String raw = HttpClientService.doPostJson(url, headers, body.toJSONString());
        if (raw == null || raw.isBlank()) {
            throw new IOException("ClawAgent submit empty response");
        }
        JSONObject json = JSONObject.parseObject(raw);
        JSONObject data = json.getJSONObject("data");
        if (data == null) {
            throw new IOException("ClawAgent submit missing data: " + raw);
        }
        String runId = data.getString("runId");
        if (runId == null || runId.isBlank()) {
            throw new IOException("ClawAgent submit missing runId: " + raw);
        }
        return runId;
    }

    public String waitForReply(
        String baseUrl,
        String tenant,
        String principal,
        String runId,
        int timeoutSec
    ) throws IOException {
        String url = normalizeBase(baseUrl) + "/v1/runs/" + runId + "/wait?timeoutSec=" + timeoutSec;
        Request request = new Request.Builder()
            .url(url)
            .get()
            .headers(okhttp3.Headers.of(clawHeaders(tenant, principal)))
            .build();
        try (Response response = SSE_CLIENT.newCall(request).execute()) {
            if (!response.isSuccessful() || response.body() == null) {
                throw new IOException("ClawAgent wait failed: HTTP " + response.code());
            }
            JSONObject json = JSONObject.parseObject(response.body().string());
            JSONObject data = json == null ? null : json.getJSONObject("data");
            if (data == null) {
                return "";
            }
            String reply = data.getString("reply");
            return reply == null ? "" : reply;
        }
    }

    /**
     * 订阅 {@code GET /v1/runs/{runId}/events}，回调 assistant {@code data.delta}。
     */
    public void streamAssistantDeltas(
        String baseUrl,
        String tenant,
        String principal,
        String runId,
        Consumer<String> onDelta,
        Runnable onTerminal
    ) throws IOException {
        String url = normalizeBase(baseUrl) + "/v1/runs/" + runId + "/events";
        Request request = new Request.Builder()
            .url(url)
            .get()
            .header("Accept", "text/event-stream")
            .headers(okhttp3.Headers.of(clawHeaders(tenant, principal)))
            .build();

        try (Response response = SSE_CLIENT.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                throw new IOException("ClawAgent SSE failed: HTTP " + response.code());
            }
            ResponseBody body = response.body();
            if (body == null) {
                return;
            }
            String line;
            while ((line = body.source().readUtf8Line()) != null) {
                if (!line.startsWith("data:")) {
                    continue;
                }
                String dataLine = line.substring(5).trim();
                if (dataLine.isEmpty()) {
                    continue;
                }
                JSONObject frame;
                try {
                    frame = JSONObject.parseObject(dataLine);
                } catch (RuntimeException ex) {
                    log.trace("[clawagent] skip non-json sse line: {}", dataLine);
                    continue;
                }
                String stream = frame.getString("stream");
                JSONObject data = frame.getJSONObject("data");
                if (data == null) {
                    continue;
                }
                if ("assistant".equalsIgnoreCase(stream)) {
                    String delta = data.getString("delta");
                    if (delta != null && !delta.isEmpty()) {
                        onDelta.accept(delta);
                    }
                } else if ("lifecycle".equalsIgnoreCase(stream)
                    && "end".equals(data.getString("phase"))
                    && isTerminalStatus(data.getString("status"))) {
                    onTerminal.run();
                    break;
                }
            }
        }
    }

    private static boolean isTerminalStatus(String status) {
        return "succeeded".equalsIgnoreCase(status)
            || "failed".equalsIgnoreCase(status)
            || "cancelled".equalsIgnoreCase(status);
    }

    static Map<String, String> clawHeaders(String tenant, String principal) {
        Map<String, String> headers = new HashMap<>();
        headers.put("Content-Type", "application/json");
        headers.put("Accept", "application/json");
        headers.put("X-ClawAgent-Tenant", tenant);
        headers.put("X-ClawAgent-Principal", principal);
        return headers;
    }

    static String normalizeBase(String baseUrl) {
        if (baseUrl == null || baseUrl.isBlank()) {
            throw new IllegalArgumentException("ClawAgent baseUrl required");
        }
        String host = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        if (host.endsWith(".zs")) {
            host += ":30107";
        }
        return host;
    }
}
