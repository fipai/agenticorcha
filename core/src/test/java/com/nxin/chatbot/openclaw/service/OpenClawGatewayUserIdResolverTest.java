package com.nxin.chatbot.openclaw.service;

import com.nxin.chatbot.llm.openclaw.service.impl.OpenClawGatewayUserIdResolverImpl;
import com.ctrip.framework.apollo.Config;
import com.ctrip.framework.apollo.ConfigService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * gatewayUserId 拼接：命中 compose.system-ids 时为 systemId#userId，否则仅 userId。
 */
@ExtendWith(MockitoExtension.class)
class OpenClawGatewayUserIdResolverTest {

    private static final String COMPOSE_KEY = "openclaw.gateway.user-id.compose.system-ids";

    @InjectMocks
    private OpenClawGatewayUserIdResolverImpl resolver;

    @Mock
    private Config apolloConfig;

    @Test
    void resolve_when_system_in_compose_list_returns_systemHashUser() {
        try (MockedStatic<ConfigService> apollo = mockStatic(ConfigService.class)) {
            apollo.when(ConfigService::getAppConfig).thenReturn(apolloConfig);
            when(apolloConfig.getProperty(eq(COMPOSE_KEY), anyString())).thenReturn("164, 165");

            assertEquals("164#1001", resolver.resolveGatewayUserId("164", "1001"));
            assertTrue(resolver.shouldCompose("164"));
            assertTrue(resolver.shouldCompose("165"));
        }
    }

    @Test
    void resolve_when_system_not_in_list_returns_plain_userId() {
        try (MockedStatic<ConfigService> apollo = mockStatic(ConfigService.class)) {
            apollo.when(ConfigService::getAppConfig).thenReturn(apolloConfig);
            when(apolloConfig.getProperty(eq(COMPOSE_KEY), anyString())).thenReturn("164");

            assertEquals("9999", resolver.resolveGatewayUserId("200", "9999"));
            assertFalse(resolver.shouldCompose("200"));
        }
    }

    @Test
    void resolve_when_config_empty_never_composes() {
        try (MockedStatic<ConfigService> apollo = mockStatic(ConfigService.class)) {
            apollo.when(ConfigService::getAppConfig).thenReturn(apolloConfig);
            when(apolloConfig.getProperty(eq(COMPOSE_KEY), anyString())).thenReturn("");

            assertEquals("1001", resolver.resolveGatewayUserId("164", "1001"));
            assertFalse(resolver.shouldCompose("164"));
        }
    }
}
