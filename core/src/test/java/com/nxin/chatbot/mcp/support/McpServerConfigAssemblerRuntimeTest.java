package com.nxin.chatbot.mcp.support;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.mcp.domain.McpServerConfig;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class McpServerConfigAssemblerRuntimeTest {

    @Test
    void toRuntimePayload_includesSecrets() {
        McpServerConfig entity = new McpServerConfig();
        entity.setId(7L);
        entity.setEnterpriseId(0L);
        entity.setName("web_search");
        entity.setAlias("联网搜索");
        entity.setDescription("d");
        entity.setEnabled(true);
        entity.setTransportType("http-streamable");
        entity.setUrl("https://example.com/mcp");
        entity.setHeadersJson("{\"X-Trace\":\"1\"}");
        entity.setAuthType("bearer");
        entity.setAuthConfigJson("{\"token\":\"secret\"}");
        entity.setAdvancedConfigJson("{\"timeout\":15,\"retry_count\":1,\"retry_delay\":1}");

        JSONObject payload = McpServerConfigAssembler.toRuntimePayload(entity);
        assertEquals(7L, payload.getLong("id"));
        assertEquals("web_search", payload.getString("name"));
        assertEquals("联网搜索", payload.getString("alias"));
        assertEquals("d", payload.getString("description"));
        assertEquals("https://example.com/mcp", payload.getString("url"));
        assertEquals("bearer", payload.getString("auth_type"));
        assertEquals("secret", payload.getJSONObject("auth_config").getString("token"));
        assertEquals("1", payload.getJSONObject("headers").getString("X-Trace"));
        assertEquals(15, payload.getJSONObject("advanced_config").getIntValue("timeout"));
        assertTrue(payload.getBooleanValue("enabled"));
    }
}
