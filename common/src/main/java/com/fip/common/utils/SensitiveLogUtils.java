package com.nxin.common.utils;

import org.apache.commons.lang3.StringUtils;

/**
 * 日志场景敏感信息脱敏工具（Token、密钥片段等）。
 * <p>
 * 规则：去掉中间可识别部分，仅保留前后少量字符便于排障定位；中间使用固定占位，避免通过星号数量反推原文长度。
 * </p>
 *
 * @author agenticorcha-console-service
 */
public final class SensitiveLogUtils {

    /**
     * 中间占位，固定长度，不随原文长度变化。
     */
    private static final String DEFAULT_MIDDLE_PLACEHOLDER = "***";

    /**
     * 默认保留前缀长度（如 JWT header 段起始、随机串头部）。
     */
    private static final int DEFAULT_HEAD_LEN = 6;

    /**
     * 默认保留后缀长度（如签名尾部特征）。
     */
    private static final int DEFAULT_TAIL_LEN = 4;

    private SensitiveLogUtils() {
    }

    /**
     * 按默认前后长度脱敏，适用于 AccessToken、RefreshToken、Bearer 串、API Key 等日志输出。
     *
     * @param sensitive 敏感原文，可为 null
     * @return 脱敏后的字符串；null 仍返回 null
     */
    public static String maskToken(String sensitive) {
        return maskToken(sensitive, DEFAULT_HEAD_LEN, DEFAULT_TAIL_LEN, DEFAULT_MIDDLE_PLACEHOLDER);
    }

    /**
     * 自定义前后保留长度，中间使用默认占位符（三个星号）。
     *
     * @param sensitive 敏感原文
     * @param headLen   前缀保留长度，须 &gt;= 0
     * @param tailLen   后缀保留长度，须 &gt;= 0
     * @return 脱敏结果
     */
    public static String maskToken(String sensitive, int headLen, int tailLen) {
        return maskToken(sensitive, headLen, tailLen, DEFAULT_MIDDLE_PLACEHOLDER);
    }

    /**
     * 自定义前后保留长度与中间占位符。
     *
     * @param sensitive        敏感原文
     * @param headLen          前缀保留长度，须 &gt;= 0
     * @param tailLen          后缀保留长度，须 &gt;= 0
     * @param middlePlaceholder 中间占位，为空时退化为三个星号
     * @return 脱敏结果
     */
    public static String maskToken(String sensitive, int headLen, int tailLen, String middlePlaceholder) {
        if (sensitive == null) {
            return null;
        }
        if (StringUtils.isBlank(sensitive)) {
            return sensitive;
        }
        int h = Math.max(0, headLen);
        int t = Math.max(0, tailLen);
        String middle = StringUtils.isBlank(middlePlaceholder) ? DEFAULT_MIDDLE_PLACEHOLDER : middlePlaceholder;

        int len = sensitive.length();
        if (len <= h + t) {
            return middle;
        }
        String head = sensitive.substring(0, h);
        String tail = sensitive.substring(len - t);
        return head + middle + tail;
    }

    /**
     * 若入参为空则返回占位，否则返回 {@link #maskToken(String)}，便于拼接日志文案。
     *
     * @param sensitive 敏感原文
     * @return 永不返回 null（入参为 null 时返回三个星号占位）
     */
    public static String maskTokenOrPlaceholder(String sensitive) {
        if (sensitive == null) {
            return DEFAULT_MIDDLE_PLACEHOLDER;
        }
        return maskToken(sensitive);
    }
}
