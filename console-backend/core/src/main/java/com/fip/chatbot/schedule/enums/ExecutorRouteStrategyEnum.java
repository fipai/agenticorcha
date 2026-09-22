package com.fip.chatbot.schedule.enums;

import com.fip.chatbot.common.utils.StringUtils;

public enum ExecutorRouteStrategyEnum {
    ALL,
    ROUND_ROBIN,
    RANDOM;

    public static ExecutorRouteStrategyEnum from(String raw) {
        if (StringUtils.isBlank(raw)) {
            return ALL;
        }
        try {
            return valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            return ALL;
        }
    }
}
