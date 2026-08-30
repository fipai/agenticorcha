package com.nxin.chatbot.common.properties;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 对外 integration：用户有权限技能描述接口鉴权（多 API Key，Apollo JSON 配置）。
 */
@Component
public class IntegrationGeneralSkillsProperties {

    /** Apollo 配置项 key */
    public static final String APOLLO_CONFIG_KEY = "chatbot.integration.general-skills";

    private static final Logger logger = LoggerFactory.getLogger(IntegrationGeneralSkillsProperties.class);

    private static final String CFG_API_KEYS = "apiKeys";

    @Value("${chatbot.integration.general-skills:}")
    private String configJson;

    /**
     * 校验请求头 {@code X-API-Key}：未配置 {@code apiKeys}、未传或不在白名单均返回 {@code false}。
     */
    public boolean matchesApiKey(String provided) {
        Set<String> configuredKeys = parseApiKeys();
        if (configuredKeys.isEmpty()) {
            return false;
        }
        String trimmed = StringUtils.trimToEmpty(provided);
        if (StringUtils.isBlank(trimmed)) {
            return false;
        }
        return configuredKeys.contains(trimmed);
    }

    private Set<String> parseApiKeys() {
        JSONObject root = parseRootOrNull();
        if (root == null) {
            return Collections.emptySet();
        }
        JSONArray array = root.getJSONArray(CFG_API_KEYS);
        if (array == null || array.isEmpty()) {
            return Collections.emptySet();
        }
        Set<String> keys = new LinkedHashSet<>();
        for (int i = 0; i < array.size(); i++) {
            String key = StringUtils.trimToNull(array.getString(i));
            if (key != null) {
                keys.add(key);
            }
        }
        return keys;
    }

    private JSONObject parseRootOrNull() {
        if (StringUtils.isBlank(configJson)) {
            return null;
        }
        try {
            return JSONObject.parseObject(configJson);
        } catch (RuntimeException e) {
            logger.warn("解析 {} 失败: {}", APOLLO_CONFIG_KEY, e.getMessage());
            return null;
        }
    }
}
