package com.fip.agenticorcha.console.integration.fip;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.Collections;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * gateway 返回体（{@code Map<String, Object>}）的类型安全读取工具。
 *
 * <p>gateway 是 Python 服务，字段随时可能缺失或换类型。这里统一
 * 「读不到就返回 null」，绝不用默认值（0 / 空串）冒充 —— 调用方据此
 * 把对应字段标成「未接入」。
 */
public final class FipPayload {

    private FipPayload() {
    }

    public static Long asLong(Object raw) {
        if (raw instanceof Number n) {
            return n.longValue();
        }
        if (raw instanceof String s && !s.isBlank()) {
            try {
                return Long.parseLong(s.trim());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    public static Integer asInt(Object raw) {
        Long v = asLong(raw);
        return v == null ? null : v.intValue();
    }

    public static Double asDouble(Object raw) {
        if (raw instanceof Number n) {
            return n.doubleValue();
        }
        if (raw instanceof String s && !s.isBlank()) {
            try {
                return Double.parseDouble(s.trim());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    public static String asString(Object raw) {
        return raw == null ? null : String.valueOf(raw);
    }

    public static Boolean asBoolean(Object raw) {
        if (raw instanceof Boolean b) {
            return b;
        }
        if (raw instanceof String s) {
            return Boolean.parseBoolean(s.trim());
        }
        return null;
    }

    public static Instant asInstant(Object raw) {
        if (raw instanceof Number n) {
            long v = n.longValue();
            // gateway 两种时间戳都给过：秒 和 毫秒
            return Instant.ofEpochMilli(v < 1_000_000_000_000L ? v * 1000L : v);
        }
        if (raw instanceof String s && !s.isBlank()) {
            try {
                return Instant.parse(s);
            } catch (DateTimeParseException ignored) {
                // fall through
            }
            try {
                return OffsetDateTime.parse(s).toInstant();
            } catch (DateTimeParseException ignored) {
                return null;
            }
        }
        return null;
    }

    public static LocalDate asLocalDate(Object raw) {
        if (raw instanceof String s && !s.isBlank()) {
            try {
                return LocalDate.parse(s.trim());
            } catch (DateTimeParseException ignored) {
                return null;
            }
        }
        return null;
    }

    /** 读 {@code Map<String, Number>}（按 agent / vendor 分组的计数）。 */
    public static Map<String, Long> asLongMap(Object raw) {
        if (!(raw instanceof Map<?, ?> map)) {
            return Collections.emptyMap();
        }
        Map<String, Long> out = new LinkedHashMap<>();
        for (Map.Entry<?, ?> e : map.entrySet()) {
            Long v = asLong(e.getValue());
            if (v != null) {
                out.put(String.valueOf(e.getKey()), v);
            }
        }
        return out;
    }

    /**
     * 读列表端点的返回体 —— gateway 有两种形状：
     * 裸数组（{@code /api/v1/agents}）和分页对象（{@code /api/v1/channels} 的
     * {@code {"items": [...], "total": n}}）。两种都认，形状对不上不该变成 502。
     */
    public static List<Map<String, Object>> asItems(Object raw) {
        if (raw instanceof Map<?, ?> map) {
            return asMapList(map.get("items"));
        }
        return asMapList(raw);
    }

    /** 读 {@code List<Map<String, Object>>}，非列表或元素不是 map 时跳过该元素。 */
    public static List<Map<String, Object>> asMapList(Object raw) {
        if (!(raw instanceof List<?> list)) {
            return Collections.emptyList();
        }
        List<Map<String, Object>> out = new ArrayList<>(list.size());
        for (Object o : list) {
            if (o instanceof Map<?, ?> m) {
                Map<String, Object> item = new LinkedHashMap<>();
                m.forEach((k, v) -> item.put(String.valueOf(k), v));
                out.add(item);
            }
        }
        return out;
    }
}
