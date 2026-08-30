package com.nxin.chatbot.schedule.support;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * 合并 {@code executorUserId} 与 {@code executorUserIds}：主执行人（单值）优先，列表追加并去重保序。
 */
public final class ScheduleExecutorUserIdsResolver {

    private ScheduleExecutorUserIdsResolver() {
    }

    public static List<Long> resolve(List<Long> executorUserIds, Long executorUserId) {
        LinkedHashSet<Long> unique = new LinkedHashSet<>();
        if (executorUserId != null) {
            unique.add(executorUserId);
        }
        if (executorUserIds != null) {
            for (Long id : executorUserIds) {
                if (id != null) {
                    unique.add(id);
                }
            }
        }
        return new ArrayList<>(unique);
    }

    public static Long coerceLong(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number number) {
            return number.longValue();
        }
        if (value instanceof JsonNode node) {
            if (node.isNull()) {
                return null;
            }
            if (node.isNumber()) {
                return node.longValue();
            }
            return parseLongText(node.asText());
        }
        if (value instanceof String text) {
            return parseLongText(text);
        }
        return parseLongText(String.valueOf(value));
    }

    private static Long parseLongText(String text) {
        if (text == null) {
            return null;
        }
        String trimmed = text.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        try {
            return Long.parseLong(trimmed);
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
