package com.nxin.chatbot.common.config;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;
import org.apache.commons.lang3.StringUtils;
import org.jetbrains.annotations.Nullable;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 解析 Apollo / 本地 YAML 中的 {@code ai.ability.config} JSON，供技能同步第三方使用。
 */
@Component
public class AiAbilityConfigAccessor {

    /** Apollo 配置项 key */
    public static final String APOLLO_AI_ABILITY_CONFIG_KEY = "ai.ability.config";

    private static final String CFG_ENABLED = "enabled";
    private static final String CFG_BASE_URL = "baseUrl";
    private static final String CFG_API_KEY = "apiKey";
    /** 非空时仅同步列表中的 function.code，用于正式环境小范围试同步 */
    private static final String CFG_SYNC_CODE_WHITELIST = "syncCodeWhitelist";

    @Value("${ai.ability.config:}")
    private String aiAbilityConfigJson;

    /**
     * 是否启用技能同步。
     */
    public boolean isSyncEnabled() {
        JSONObject root = parseRootOrNull();
        if (root == null) {
            return false;
        }
        return Boolean.TRUE.equals(root.getBoolean(CFG_ENABLED));
    }

    /**
     * 接收方根地址（无末尾斜杠）。
     */
    @Nullable
    public String getBaseUrlTrimmed() {
        return readTrimmedString(CFG_BASE_URL);
    }

    /**
     * 同步接口 X-API-Key。
     */
    @Nullable
    public String getApiKeyTrimmed() {
        return readTrimmedString(CFG_API_KEY);
    }

    /**
     * 同步 code 白名单；未配置或空数组时表示不限制，同步全部候选。
     */
    public Set<String> getSyncCodeWhitelistOrEmpty() {
        JSONObject root = parseRootOrNull();
        if (root == null) {
            return Collections.emptySet();
        }
        JSONArray array = root.getJSONArray(CFG_SYNC_CODE_WHITELIST);
        if (array == null || array.isEmpty()) {
            return Collections.emptySet();
        }
        Set<String> codes = new LinkedHashSet<>();
        for (int i = 0; i < array.size(); i++) {
            String code = StringUtils.trimToNull(array.getString(i));
            if (code != null) {
                codes.add(code);
            }
        }
        return codes;
    }

    /**
     * 校验配置是否可用于发起 HTTP 同步。
     *
     * @return 校验通过为 empty；否则为失败原因文案
     */
    public Optional<String> validateForSync() {
        if (!isSyncEnabled()) {
            return Optional.of("技能同步未启用");
        }
        if (StringUtils.isBlank(getBaseUrlTrimmed())) {
            return Optional.of("ai.ability.config.baseUrl 未配置");
        }
        if (StringUtils.isBlank(getApiKeyTrimmed())) {
            return Optional.of("ai.ability.config.apiKey 未配置");
        }
        return Optional.empty();
    }

    /**
     * 解析配置 JSON 根节点。
     */
    @Nullable
    private JSONObject parseRootOrNull() {
        if (StringUtils.isBlank(aiAbilityConfigJson)) {
            return null;
        }
        try {
            return JSONObject.parseObject(aiAbilityConfigJson);
        } catch (RuntimeException e) {
            LoggerFactory.getLogger(AiAbilityConfigAccessor.class).warn("解析 {} 失败: {}",
                APOLLO_AI_ABILITY_CONFIG_KEY, e.getMessage());
            return null;
        }
    }

    /**
     * 读取并 trim 字符串配置项，空串视为未配置。
     */
    @Nullable
    private String readTrimmedString(String propertyKey) {
        JSONObject root = parseRootOrNull();
        if (root == null) {
            return null;
        }
        return StringUtils.trimToNull(root.getString(propertyKey));
    }
}
