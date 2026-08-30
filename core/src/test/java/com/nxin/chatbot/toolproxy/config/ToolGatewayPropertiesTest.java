package com.nxin.chatbot.toolproxy.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ToolGatewayPropertiesTest {

    @Test
    void buildAbsoluteProxyUrl_joinsLocalDomainAndCode() {
        ToolGatewayProperties props = new ToolGatewayProperties();
        props.setLocalDomain("https://chatbot.example.com/");
        assertEquals(
                "https://chatbot.example.com/api/tool-proxy/v1/invoke/goods_search",
                props.buildAbsoluteProxyUrl("goods_search"));
    }

    @Test
    void buildAbsoluteProxyUrl_blankLocalDomainReturnsNull() {
        ToolGatewayProperties props = new ToolGatewayProperties();
        assertNull(props.buildAbsoluteProxyUrl("goods_search"));
    }

    @Test
    void buildAbsoluteProxyUrl_ignoresToolEnabledFlag() {
        ToolGatewayProperties props = new ToolGatewayProperties();
        props.setEnabled(false);
        props.setLocalDomain("https://chatbot.example.com");
        assertEquals(
                "https://chatbot.example.com/api/tool-proxy/v1/invoke/tool_1",
                props.buildAbsoluteProxyUrl("tool_1"));
    }
}
