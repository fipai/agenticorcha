package com.nxin.chatbot.mcp.client;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.common.constants.RuntimeIdentity;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * JSON-RPC over HTTP 的 MCP 客户端（initialize + tools/list + tools/call）。
 * 对齐 ClawAgent {@code McpHttpClient}；不走 {@code HttpClientService}，避免非 200 被吞成空串。
 */
public class McpProtocolClient {

    private static final Logger log = LoggerFactory.getLogger(McpProtocolClient.class);
    private static final String PROTOCOL_VERSION = "2024-11-05";

    private final String url;
    private final Map<String, String> headers;
    private final long timeoutSeconds;
    private final AtomicInteger nextId = new AtomicInteger(1);
    private final HttpClient httpClient;

    public McpProtocolClient(String url, Map<String, String> headers, long timeoutSeconds) {
        this.url = url;
        this.headers = headers == null ? new HashMap<>() : new HashMap<>(headers);
        this.timeoutSeconds = timeoutSeconds > 0 ? timeoutSeconds : 30L;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(Math.min(this.timeoutSeconds, 15L)))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    public void initialize() {
        JSONObject params = new JSONObject();
        params.put("protocolVersion", PROTOCOL_VERSION);
        params.put("capabilities", new JSONObject());
        JSONObject clientInfo = new JSONObject();
        clientInfo.put("name", RuntimeIdentity.outboundName());
        clientInfo.put("version", "1.0");
        params.put("clientInfo", clientInfo);
        rpc("initialize", params);
        // 部分 MCP 服务要求 initialize 后发 notifications/initialized
        notifyInitialized();
    }

    public List<JSONObject> listTools() {
        JSONObject result = rpc("tools/list", new JSONObject());
        JSONArray tools = result.getJSONArray("tools");
        if (tools == null || tools.isEmpty()) {
            return Collections.emptyList();
        }
        List<JSONObject> out = new ArrayList<>(tools.size());
        for (int i = 0; i < tools.size(); i++) {
            JSONObject tool = tools.getJSONObject(i);
            if (tool != null && StringUtils.isNotBlank(tool.getString("name"))) {
                out.add(tool);
            }
        }
        return out;
    }

    public JSONObject callTool(String toolName, Map<String, Object> arguments) {
        JSONObject params = new JSONObject();
        params.put("name", toolName);
        params.put("arguments", arguments == null ? Map.of() : arguments);
        return rpc("tools/call", params);
    }

    public static String extractContentText(JSONObject result) {
        if (result == null) {
            return "";
        }
        JSONArray content = result.getJSONArray("content");
        if (content == null || content.isEmpty()) {
            return result.toJSONString();
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < content.size(); i++) {
            JSONObject item = content.getJSONObject(i);
            if (item == null) {
                continue;
            }
            String text = item.getString("text");
            if (StringUtils.isNotBlank(text)) {
                if (!sb.isEmpty()) {
                    sb.append('\n');
                }
                sb.append(text);
            }
        }
        return sb.isEmpty() ? result.toJSONString() : sb.toString();
    }

    private void notifyInitialized() {
        try {
            JSONObject body = new JSONObject();
            body.put("jsonrpc", "2.0");
            body.put("method", "notifications/initialized");
            body.put("params", new JSONObject());
            postRaw(body.toJSONString(), "notifications/initialized");
        } catch (RuntimeException e) {
            log.debug("MCP notifications/initialized ignored: {}", e.getMessage());
        }
    }

    private JSONObject rpc(String method, JSONObject params) {
        JSONObject body = new JSONObject();
        body.put("jsonrpc", "2.0");
        body.put("id", nextId.getAndIncrement());
        body.put("method", method);
        body.put("params", params == null ? new JSONObject() : params);

        String payload = body.toJSONString();
        log.info("MCP rpc method={} url={}", method, url);
        HttpResponse<String> response = postRaw(payload, method);
        int status = response.statusCode();
        String raw = response.body() == null ? "" : response.body().trim();
        if (status < 200 || status >= 300) {
            throw new IllegalStateException(
                    "MCP HTTP " + status + " for " + method + ": " + abbreviate(raw));
        }
        if (StringUtils.isBlank(raw)) {
            throw new IllegalStateException("MCP 空响应: " + method + " (HTTP " + status + ")");
        }
        String jsonText = extractJsonPayload(raw);
        JSONObject root = JSON.parseObject(jsonText);
        if (root == null) {
            throw new IllegalStateException("MCP 响应非 JSON: " + method + ": " + abbreviate(raw));
        }
        if (root.containsKey("error") && root.get("error") != null) {
            JSONObject err = root.getJSONObject("error");
            String msg = err == null ? root.getString("error") : err.getString("message");
            throw new IllegalStateException("MCP error: " + StringUtils.defaultIfBlank(msg, root.toJSONString()));
        }
        JSONObject result = root.getJSONObject("result");
        return result == null ? new JSONObject() : result;
    }

    private HttpResponse<String> postRaw(String payload, String method) {
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(timeoutSeconds))
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json, text/event-stream")
                    .POST(HttpRequest.BodyPublishers.ofString(payload, StandardCharsets.UTF_8));
            for (Map.Entry<String, String> entry : headers.entrySet()) {
                if (entry.getKey() == null || entry.getValue() == null) {
                    continue;
                }
                String key = entry.getKey().trim();
                if (key.isEmpty()) {
                    continue;
                }
                // 避免覆盖 Content-Type / Accept
                if ("content-type".equalsIgnoreCase(key) || "accept".equalsIgnoreCase(key)) {
                    continue;
                }
                builder.setHeader(key, entry.getValue());
            }
            return httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("MCP 请求中断: " + method + " url=" + url, e);
        } catch (Exception e) {
            String detail = describeThrowable(e);
            log.warn("MCP HTTP 调用失败 method={} url={} detail={}", method, url, detail);
            throw new IllegalStateException(
                    "MCP 请求失败: " + method + " url=" + url + " (" + detail + ")。"
                            + "请确认运行 " + RuntimeIdentity.displayName() + " 的机器能访问该地址（防火墙/路由/安全组）",
                    e);
        }
    }

    /** 部分 JDK 网络异常 getMessage() 为 null，需拼上类名与 cause。 */
    static String describeThrowable(Throwable e) {
        if (e == null) {
            return "unknown";
        }
        StringBuilder sb = new StringBuilder();
        Throwable cur = e;
        int depth = 0;
        while (cur != null && depth < 6) {
            if (depth > 0) {
                sb.append(" <- ");
            }
            sb.append(cur.getClass().getSimpleName());
            String msg = cur.getMessage();
            if (StringUtils.isNotBlank(msg)) {
                sb.append(": ").append(msg.trim());
            }
            cur = cur.getCause();
            depth++;
        }
        return sb.isEmpty() ? e.getClass().getSimpleName() : sb.toString();
    }

    /**
     * 兼容纯 JSON 与 SSE（data: {...}）响应。
     */
    static String extractJsonPayload(String raw) {
        String text = raw == null ? "" : raw.trim();
        if (text.isEmpty()) {
            return text;
        }
        if (text.startsWith("{") || text.startsWith("[")) {
            return text;
        }
        String lower = text.toLowerCase(Locale.ROOT);
        if (lower.contains("data:")) {
            StringBuilder sb = new StringBuilder();
            for (String line : text.split("\\R")) {
                String trimmed = line.trim();
                if (trimmed.regionMatches(true, 0, "data:", 0, 5)) {
                    String data = trimmed.substring(5).trim();
                    if (!data.isEmpty() && !"[DONE]".equals(data)) {
                        if (!sb.isEmpty()) {
                            sb.append('\n');
                        }
                        sb.append(data);
                    }
                }
            }
            if (!sb.isEmpty()) {
                return sb.toString().trim();
            }
        }
        return text;
    }

    private static String abbreviate(String text) {
        if (text == null) {
            return "";
        }
        String t = text.replaceAll("\\s+", " ").trim();
        return t.length() <= 300 ? t : t.substring(0, 300) + "...";
    }
}
