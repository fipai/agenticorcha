package com.nxin.common.utils;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;

import java.util.ArrayList;
import java.util.Map;

/**
 * 日志预览：对过长文本截断，避免撑爆日志与采集链路；支持 JSON 内按字段路径分别限制长度。
 *
 * @author agenticorcha-console-service
 */
public final class LogPreviewUtils {

    /**
     * 未显式指定 {@code maxLen} 时的默认最大字符数。
     */
    public static final int DEFAULT_MAX_LEN = 1024;

    private LogPreviewUtils() {
    }

    /**
     * 使用 {@link #DEFAULT_MAX_LEN} 截断，仅用于日志等预览场景。
     *
     * @param text 原始文本，可为 null
     * @return 截断后的预览；null 仍返回 null
     */
    public static String truncateForLog(String text) {
        return truncateForLog(text, DEFAULT_MAX_LEN);
    }

    /**
     * 按指定最大长度截断，仅用于日志等预览场景。
     *
     * @param text   原始文本，可为 null
     * @param maxLen 最大保留字符数；&lt;= 0 时不截断，返回原文
     * @return 截断后的预览；null 仍返回 null
     */
    public static String truncateForLog(String text, int maxLen) {
        if (text == null) {
            return null;
        }
        if (maxLen <= 0 || text.length() <= maxLen) {
            return text;
        }
        return text.substring(0, maxLen) + "... (truncated, total " + text.length() + " chars)";
    }

    /**
     * 将 JSON 中每个字符串类型的值按默认上限截断后再序列化，便于日志保留结构又控制体积。
     *
     * @param json          原始 JSON 文本，可为 null
     * @param defaultMaxLen 各字段未单独配置时使用的最大字符数
     * @return 处理后的 JSON 文本；非合法 JSON 时退化为 {@link #truncateForLog(String, int)} 整段截断
     */
    public static String truncateJsonStringValuesForLog(String json, int defaultMaxLen) {
        return truncateJsonStringValuesForLog(json, defaultMaxLen, null);
    }

    /**
     * 将 JSON 中每个字符串类型的值按「字段路径 / 叶子字段名」选择上限截断后再序列化。
     * <p>
     * {@code perFieldMaxLen} 的匹配顺序：
     * </p>
     * <ol>
     *     <li>完整路径：从根到当前字段的点分隔路径，如 {@code result.data}、{@code list.0.body}</li>
     *     <li>叶子字段名：路径最后一段，如 {@code body} 会匹配任意层级名为 {@code body} 的字段</li>
     *     <li>否则使用 {@code defaultMaxLen}</li>
     * </ol>
     * <p>
     * 根为 JSON 数组时，路径形如 {@code 0}、{@code 1.name}。
     * </p>
     *
     * @param json              原始 JSON 文本，可为 null
     * @param defaultMaxLen     未命中任何配置时的默认最大字符数
     * @param perFieldMaxLen    完整路径或叶子名 → 最大字符数；可为 null；值为 &lt;= 0 表示该字段不截断
     * @return 处理后的 JSON 文本；解析失败时退化为整段 {@link #truncateForLog(String, int)}
     */
    public static String truncateJsonStringValuesForLog(String json, int defaultMaxLen,
            Map<String, Integer> perFieldMaxLen) {
        if (json == null) {
            return null;
        }
        try {
            Object root = JSON.parse(json);
            Object truncated = truncateJsonValue(root, "", defaultMaxLen, perFieldMaxLen);
            return JSON.toJSONString(truncated);
        } catch (RuntimeException e) {
            return truncateForLog(json, defaultMaxLen);
        }
    }

    private static Object truncateJsonValue(Object node, String fullPath, int defaultMaxLen,
            Map<String, Integer> perFieldMaxLen) {
        if (node == null || node instanceof Boolean || node instanceof Number) {
            return node;
        }
        if (node instanceof String s) {
            int max = resolveMaxLen(fullPath, defaultMaxLen, perFieldMaxLen);
            return truncateForLog(s, max);
        }
        if (node instanceof JSONObject jo) {
            for (String key : new ArrayList<>(jo.keySet())) {
                String childPath = fullPath.isEmpty() ? key : fullPath + "." + key;
                jo.put(key, truncateJsonValue(jo.get(key), childPath, defaultMaxLen, perFieldMaxLen));
            }
            return jo;
        }
        if (node instanceof JSONArray arr) {
            for (int i = 0; i < arr.size(); i++) {
                String childPath = fullPath.isEmpty() ? Integer.toString(i) : fullPath + "." + i;
                arr.set(i, truncateJsonValue(arr.get(i), childPath, defaultMaxLen, perFieldMaxLen));
            }
            return arr;
        }
        return node;
    }

    private static int resolveMaxLen(String fullPath, int defaultMaxLen, Map<String, Integer> perFieldMaxLen) {
        if (perFieldMaxLen == null || perFieldMaxLen.isEmpty()) {
            return defaultMaxLen;
        }
        Integer byPath = perFieldMaxLen.get(fullPath);
        if (byPath != null) {
            return byPath;
        }
        int lastDot = fullPath.lastIndexOf('.');
        String leaf = lastDot >= 0 ? fullPath.substring(lastDot + 1) : fullPath;
        if (!leaf.isEmpty()) {
            Integer byLeaf = perFieldMaxLen.get(leaf);
            if (byLeaf != null) {
                return byLeaf;
            }
        }
        return defaultMaxLen;
    }
}
