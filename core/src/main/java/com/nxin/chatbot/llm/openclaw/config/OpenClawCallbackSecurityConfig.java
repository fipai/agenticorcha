package com.nxin.chatbot.llm.openclaw.config;

import com.ctrip.framework.apollo.ConfigService;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

@Component
public class OpenClawCallbackSecurityConfig {
    private static final String ENABLED_KEY = "openclaw.callback.ip-whitelist.enabled";
    private static final String CIDRS_KEY = "openclaw.callback.ip-whitelist.cidrs";

    public boolean isAllowed(String ip) {
        boolean enabled = ConfigService.getAppConfig().getBooleanProperty(ENABLED_KEY, true);
        if (!enabled) {
            return true;
        }
        String raw = ConfigService.getAppConfig().getProperty(CIDRS_KEY, "");
        if (raw == null || raw.isBlank()) {
            return false;
        }
        List<String> cidrs = Arrays.stream(raw.split(","))
                .map(String::trim)
                .filter(s -> !s.isBlank())
                .toList();
        for (String cidr : cidrs) {
            if (matches(ip, cidr)) {
                return true;
            }
        }
        return false;
    }

    private boolean matches(String ip, String cidr) {
        if (ip == null || ip.isBlank()) {
            return false;
        }
        if (!cidr.contains("/")) {
            return ip.equals(cidr);
        }
        String[] parts = cidr.split("/");
        if (parts.length != 2) {
            return false;
        }
        long ipVal = ipv4ToLong(ip);
        long networkVal = ipv4ToLong(parts[0]);
        int prefix = Integer.parseInt(parts[1]);
        long mask = prefix == 0 ? 0 : (0xFFFFFFFFL << (32 - prefix)) & 0xFFFFFFFFL;
        return (ipVal & mask) == (networkVal & mask);
    }

    private long ipv4ToLong(String ip) {
        String[] segments = ip.split("\\.");
        if (segments.length != 4) {
            return -1;
        }
        long value = 0;
        for (String seg : segments) {
            int b = Integer.parseInt(seg);
            value = (value << 8) + (b & 0xFF);
        }
        return value;
    }
}

