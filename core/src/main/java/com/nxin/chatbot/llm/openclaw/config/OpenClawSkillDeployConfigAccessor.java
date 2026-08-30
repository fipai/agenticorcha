package com.nxin.chatbot.llm.openclaw.config;

import com.alibaba.fastjson2.JSONObject;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 解析 Apollo / 本地 {@code openclaw.skill-deploy.config} JSON（仅 {@code enabled}、{@code batchUrl}）。
 * <p>
 * {@code skillsPath}、{@code batchSize}、{@code cooldownSeconds}、{@code conversationSyncIntervalSeconds}
 * 见 {@link com.nxin.chatbot.llm.openclaw.support.OpenClawSkillDeployConstants}。
 */
@Component
public class OpenClawSkillDeployConfigAccessor {

    /** Apollo / application.yml 中技能下发配置的 key（值为 JSON 字符串） */
    public static final String APOLLO_CONFIG_KEY = "openclaw.skill-deploy.config";

    private static final Logger logger = LoggerFactory.getLogger(OpenClawSkillDeployConfigAccessor.class);

    /** 总开关 */
    private static final String CFG_ENABLED = "enabled";

    /** K8s 网关 POST /skills/batch 完整 URL */
    private static final String CFG_BATCH_URL = "batchUrl";

    /** Apollo / 本地注入的 JSON 字符串 */
    @Value("${openclaw.skill-deploy.config:}")
    private String configJson;

    /** 总开关；未配置或解析失败视为 false */
    public boolean isEnabled() {
        JSONObject root = parseRootOrNull();
        if (root == null) {
            return false;
        }
        return Boolean.TRUE.equals(root.getBoolean(CFG_ENABLED));
    }

    /** K8s 网关 batch 完整 URL，未配置返回 null */
    public String getBatchUrlTrimmed() {
        return readTrimmedString(CFG_BATCH_URL);
    }

    /** 解析 configJson；空串或 JSON 非法时返回 null */
    private JSONObject parseRootOrNull() {
        if (StringUtils.isBlank(configJson)) {
            return null;
        }
        try {
            return JSONObject.parseObject(configJson);
        } catch (RuntimeException e) {
            logger.warn("[openclaw-skill-deploy] parse {} failed: {}", APOLLO_CONFIG_KEY, e.getMessage());
            return null;
        }
    }

    /** 读取并 trim 字符串配置项 */
    private String readTrimmedString(String propertyKey) {
        JSONObject root = parseRootOrNull();
        if (root == null) {
            return null;
        }
        return StringUtils.trimToNull(root.getString(propertyKey));
    }
}
