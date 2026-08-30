package com.nxin.chatbot.mcp.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class McpProtocolClientTest {

    @Test
    void extractJsonPayload_plainJson() {
        String raw = "{\"jsonrpc\":\"2.0\",\"id\":1,\"result\":{}}";
        assertEquals(raw, McpProtocolClient.extractJsonPayload(raw));
    }

    @Test
    void extractJsonPayload_sseData() {
        String raw = "event: message\ndata: {\"jsonrpc\":\"2.0\",\"id\":1,\"result\":{\"ok\":true}}\n\n";
        String out = McpProtocolClient.extractJsonPayload(raw);
        assertTrue(out.contains("\"ok\":true"));
    }

    @Test
    void describeThrowable_includesClassWhenMessageNull() {
        Exception root = new java.net.ConnectException();
        Exception wrap = new java.io.IOException(null, root);
        String out = McpProtocolClient.describeThrowable(wrap);
        assertTrue(out.contains("IOException"));
        assertTrue(out.contains("ConnectException"));
    }
}
