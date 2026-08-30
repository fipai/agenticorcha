package com.nxin.chatbot.common.utils;

import jakarta.servlet.http.HttpServletRequest;
import org.apache.commons.lang3.StringUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * 语言工具类
 *
 * @author system
 */
public class LanguageUtils {
    
    /** 默认语言（当未指定时使用） */
    public static final String DEFAULT_LANGUAGE = "zh";
    
    /** 常用语言代码（示例，实际应从数据库或配置读取） */
    public static final String[] COMMON_LANGUAGES = {"zh", "en", "es", "pt", "fr", "de", "ja", "ko"};
    
    /**
     * 从请求中获取语言代码
     * 优先级：1. 请求参数 lang  2. Accept-Language 头  3. 默认中文
     *
     * @param request HTTP请求
     * @return 语言代码
     */
    public static String getLanguageCode(HttpServletRequest request) {
        // 1. 检查请求参数
        String lang = request.getParameter("lang");
        if (StringUtils.isNotBlank(lang) && isValidLanguage(lang)) {
            return normalizeLanguageCode(lang);
        }
        
        // 2. 检查 Accept-Language 头
        String acceptLanguage = request.getHeader("Accept-Language");
        if (StringUtils.isNotBlank(acceptLanguage)) {
            String extractedLang = extractLanguageFromHeader(acceptLanguage);
            if (isValidLanguage(extractedLang)) {
                return normalizeLanguageCode(extractedLang);
            }
        }
        
        // 3. 默认返回中文
        return DEFAULT_LANGUAGE;
    }
    
    /**
     * 验证语言代码格式是否有效
     * 支持格式：
     * - ISO 639-1：2位小写字母（如：zh、en）
     * - ISO 639-1 + 地区代码：语言代码-地区代码（如：zh-TW、zh-CN、en-US）
     *
     * @param lang 语言代码
     * @return 是否有效
     */
    public static boolean isValidLanguage(String lang) {
        if (StringUtils.isBlank(lang)) {
            return false;
        }
        String normalized = normalizeLanguageCode(lang);
        // 匹配：2位小写字母 或 2位小写字母-2位小写字母（如：zh-tw、zh-cn）
        return normalized.matches("^[a-z]{2}(-[a-z]{2})?$");
    }
    
    /**
     * 标准化语言代码（转小写，保留完整格式）
     * 例如：zh-TW -> zh-tw, en-US -> en-us, zh -> zh
     *
     * @param lang 语言代码
     * @return 标准化后的语言代码
     */
    public static String normalizeLanguageCode(String lang) {
        if (StringUtils.isBlank(lang)) {
            return DEFAULT_LANGUAGE;
        }
        return lang.toLowerCase().trim();
    }
    
    /**
     * 提取主语言代码（提取前两位）
     * 例如：zh-TW -> zh, en-US -> en, zh -> zh
     *
     * @param lang 语言代码
     * @return 主语言代码
     */
    public static String extractMainLanguageCode(String lang) {
        if (StringUtils.isBlank(lang)) {
            return DEFAULT_LANGUAGE;
        }
        String normalized = normalizeLanguageCode(lang);
        if (normalized.length() >= 2) {
            return normalized.substring(0, 2);
        }
        return normalized;
    }
    
    /**
     * 获取语言降级匹配列表
     * 例如：zh-TW -> [zh-TW, zh]
     *      zh-CN -> [zh-CN, zh]
     *      zh -> [zh]
     *      en-US -> [en-US, en]
     *
     * @param languageCode 语言代码
     * @return 降级匹配列表
     */
    public static List<String> getLanguageFallbackList(String languageCode) {
        List<String> fallbackList = new ArrayList<>();
        if (StringUtils.isBlank(languageCode)) {
            fallbackList.add(DEFAULT_LANGUAGE);
            return fallbackList;
        }
        
        String normalized = normalizeLanguageCode(languageCode);
        fallbackList.add(normalized);
        
        // 如果包含连字符（语言变体），添加主语言代码
        if (normalized.contains("-")) {
            String mainLang = extractMainLanguageCode(normalized);
            if (!mainLang.equals(normalized)) {
                fallbackList.add(mainLang);
            }
        }
        
        return fallbackList;
    }
    
    /**
     * 从 Accept-Language 头中提取语言代码
     * 例如：Accept-Language: en-US,en;q=0.9,zh-CN;q=0.8,zh;q=0.7
     *
     * @param acceptLanguage Accept-Language 头值
     * @return 提取的语言代码
     */
    private static String extractLanguageFromHeader(String acceptLanguage) {
        if (StringUtils.isBlank(acceptLanguage)) {
            return null;
        }
        
        // 按逗号分割
        String[] languages = acceptLanguage.split(",");
        if (languages.length > 0) {
            // 取第一个语言代码（优先级最高）
            String firstLang = languages[0].trim();
            // 移除质量值（如 ;q=0.9）
            int semicolonIndex = firstLang.indexOf(';');
            if (semicolonIndex > 0) {
                firstLang = firstLang.substring(0, semicolonIndex);
            }
            return normalizeLanguageCode(firstLang);
        }
        return null;
    }
    
    /**
     * 语言代码转显示名称（从语言配置表获取，如果不存在则返回代码本身）
     *
     * @param languageCode 语言代码
     * @return 显示名称
     */
    public static String getLanguageDisplayName(String languageCode) {
        // 这里应该从数据库查询 system_language 表
        // 为简化示例，提供常用语言的映射
        java.util.Map<String, String> languageMap = new java.util.HashMap<>();
        languageMap.put("zh", "中文");
        languageMap.put("en", "English");
        languageMap.put("es", "Español");
        languageMap.put("pt", "Português");
        languageMap.put("fr", "Français");
        languageMap.put("de", "Deutsch");
        languageMap.put("ja", "日本語");
        languageMap.put("ko", "한국어");
        
        String normalized = normalizeLanguageCode(languageCode);
        return languageMap.getOrDefault(normalized, normalized.toUpperCase());
    }
}

