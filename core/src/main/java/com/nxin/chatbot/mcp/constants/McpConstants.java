package com.nxin.chatbot.mcp.constants;

import java.util.Set;

/**
 * MCP 注册常量（对齐 WeKnora，裁剪 stdio/oauth）。
 */
public final class McpConstants {

    public static final long PLATFORM_ENTERPRISE_ID = 0L;

    public static final String TRANSPORT_SSE = "sse";
    public static final String TRANSPORT_HTTP_STREAMABLE = "http-streamable";

    public static final Set<String> ALLOWED_TRANSPORTS = Set.of(
            TRANSPORT_SSE,
            TRANSPORT_HTTP_STREAMABLE
    );

    public static final String AUTH_NONE = "none";
    public static final String AUTH_API_KEY = "api_key";
    public static final String AUTH_BEARER = "bearer";

    public static final Set<String> ALLOWED_AUTH_TYPES = Set.of(
            AUTH_NONE,
            AUTH_API_KEY,
            AUTH_BEARER
    );

    private McpConstants() {
    }
}
