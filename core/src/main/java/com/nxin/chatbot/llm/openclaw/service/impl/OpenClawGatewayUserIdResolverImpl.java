package com.nxin.chatbot.llm.openclaw.service.impl;

import com.ctrip.framework.apollo.ConfigService;
import com.nxin.chatbot.llm.openclaw.service.OpenClawGatewayUserIdResolver;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class OpenClawGatewayUserIdResolverImpl implements OpenClawGatewayUserIdResolver {
    private static final String COMPOSE_SYSTEM_IDS_KEY = "openclaw.gateway.user-id.compose.system-ids";

    @Override
    public String resolveGatewayUserId(String systemId, String userId) {
        if (userId == null || userId.isBlank()) {
            return userId;
        }
        if (shouldCompose(systemId)) {
            return String.format("%s#%s", systemId, userId);
        }
        return userId;
    }

    @Override
    public boolean shouldCompose(String systemId) {
        if (systemId == null || systemId.isBlank()) {
            return false;
        }
        String raw = ConfigService.getAppConfig().getProperty(COMPOSE_SYSTEM_IDS_KEY, "");
        if (raw == null || raw.isBlank()) {
            return false;
        }
        Set<String> ids = Arrays.stream(raw.split(","))
                .map(String::trim)
                .filter(s -> !s.isBlank())
                .collect(Collectors.toCollection(HashSet::new));
        return ids.contains(systemId);
    }
}
