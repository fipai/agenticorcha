package com.nxin.chatbot.llm.fastchannel.support;

/**
 * 快速通道通用工具（endpoint 拼接等）。
 */
public final class FastChannelSupport {

    public static final String DEFAULT_PATH = "/brain/chat";
    public static final String DEFAULT_AGENT_ID = "breeding";

    private FastChannelSupport() {
    }

    public static String normalizeEndpoint(String host, String path) {
        String base = host == null ? "" : host.trim();
        String p = path == null || path.isBlank() ? DEFAULT_PATH : path.trim();
        if (!p.startsWith("/")) {
            p = "/" + p;
        }
        if (base.endsWith("/") && p.startsWith("/")) {
            return base.substring(0, base.length() - 1) + p;
        }
        return base + p;
    }
}
