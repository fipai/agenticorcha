package com.nxin.chatbot.engram.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Engram Soul/Memory 配置，Apollo {@code chatbot.engram.*} 覆盖。
 */
@Data
@Component
@ConfigurationProperties(prefix = "chatbot.engram")
public class EngramProperties {

    /** 总开关；非生产默认 false */
    private boolean enabled = false;

    /**
     * 记忆后端：{@code engram}（engram.nxin.com /v1/*）或 {@code ai-brain}（ace /brain/external/*）。
     */
    private String backend = "engram";

    /** 生产 Engram API：https://engram.nxin.com（勿用 ace.nxin.com，/v1/* 会 405） */
    private String baseUrl = "";

    /** 生产 AI Brain：https://ace.nxin.com（backend=ai-brain 时必填） */
    private String aiBrainBaseUrl = "";

    private int connectTimeoutMs = 2000;

    private int readTimeoutMs = 3000;

    private int writeTimeoutMs = 15000;

    private Recall recall = new Recall();

    private Cache cache = new Cache();

    private Channel channel = new Channel();

    private AiBrain aiBrain = new AiBrain();

    private Commit commit = new Commit();

    public boolean isConfigured() {
        if (!enabled) {
            return false;
        }
        if (isAiBrainBackend()) {
            return aiBrainBaseUrl != null && !aiBrainBaseUrl.isBlank();
        }
        return baseUrl != null && !baseUrl.isBlank();
    }

    public boolean isAiBrainBackend() {
        return "ai-brain".equalsIgnoreCase(backend == null ? "" : backend.trim());
    }

    public String normalizedBaseUrl() {
        return normalizeUrl(baseUrl);
    }

    public String normalizedAiBrainBaseUrl() {
        return normalizeUrl(aiBrainBaseUrl);
    }

    /** Engram REST 根地址是否误配为 AI Brain 网关（ace 上无 /v1/*，会 405）。 */
    public boolean isMisconfiguredAceGateway() {
        String base = normalizedBaseUrl().toLowerCase();
        return !base.isEmpty() && base.contains("ace.nxin.com");
    }

    /** 拼接 Engram REST 完整地址，供日志与客户端共用。 */
    public String apiUrl(String path) {
        return joinUrl(normalizedBaseUrl(), path);
    }

    /** 拼接 AI Brain external 完整地址。 */
    public String aiBrainApiUrl(String path) {
        return joinUrl(normalizedAiBrainBaseUrl(), path);
    }

    private static String normalizeUrl(String baseUrl) {
        if (baseUrl == null) {
            return "";
        }
        String trimmed = baseUrl.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }

    private static String joinUrl(String base, String path) {
        if (path == null || path.isBlank()) {
            return base;
        }
        return path.startsWith("/") ? base + path : base + "/" + path;
    }

    @Data
    public static class Recall {
        private int k = 8;
        private boolean fetchSoulSnapshot = true;
        private double minScore = 0.3;
        private boolean includeHistory = false;
    }

    @Data
    public static class Cache {
        /** 个人 soul / memory Redis TTL（天） */
        private int userTtlDays = 30;
    }

    @Data
    public static class Channel {
        private boolean zxh2Enabled = true;
        private boolean openclawEnabled = true;
    }

    @Data
    public static class AiBrain {
        private String sourceSystemZxh2 = "chatbot-zxh2";
        private String sourceSystemOpenclaw = "chatbot-openclaw";
        private List<String> soulPromptBlockKeys = new ArrayList<>(List.of("behavior_rules"));
    }

    @Data
    public static class Commit {
        private boolean reflect = true;
        private int timeoutMs = 15000;
    }
}
