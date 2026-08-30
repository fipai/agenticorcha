package com.nxin.chatbot.common.config;

import com.alibaba.fastjson2.JSONObject;
import org.apache.commons.lang3.StringUtils;
import org.jetbrains.annotations.Nullable;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 解析 Apollo / 本地 YAML 中的 {@code ai.brain.architecture.privileges.config} JSON，统一读取 {@code skillConfig} 节点，
 * 避免多处字符串解析与空指针分叉。
 */
@Component
public class ArchitecturePrivilegesConfigAccessor {

    /** 与 {@code @Value("${ai.brain.architecture.privileges.config}")} 一致，用于错误提示 */
    public static final String APOLLO_PRIVILEGES_CONFIG_KEY = "ai.brain.architecture.privileges.config";

    /** skillConfig：管理端可新建系统技能的人员 boId 集合（逗号分隔） */
    public static final String SKILL_CFG_MANAGE_SYSTEM_SKILL_CREATOR_BO_IDS = "manage.system.skill.creator.bo.ids";

    @Value("${ai.brain.architecture.privileges.config:}")
    private String privilegesConfigJson;

    /**
     * @return {@code skillConfig} 对象；配置为空、JSON 非法、根节点或 skillConfig 缺失时返回 {@code null}
     */
    @Nullable
    public JSONObject getSkillConfigOrNull() {
        if (StringUtils.isBlank(privilegesConfigJson)) {
            return null;
        }
        try {
            JSONObject root = JSONObject.parseObject(privilegesConfigJson);
            if (root == null) {
                return null;
            }
            return root.getJSONObject("skillConfig");
        } catch (RuntimeException e) {
            LoggerFactory.getLogger(ArchitecturePrivilegesConfigAccessor.class).warn("解析 {} 失败: {}",
                APOLLO_PRIVILEGES_CONFIG_KEY, e.getMessage());
            return null;
        }
    }

    /**
     * 在已解析的 {@code skillConfig} 上读取字符串并做 trim，空串视为未配置。
     *
     * @param skillConfig {@link #getSkillConfigOrNull()} 的返回值，允许为 {@code null}
     * @param propertyKey skillConfig 下的属性名
     * @return 非空且 trim 后非空的字符串；否则 {@code null}
     */
    @Nullable
    public String readSkillConfigTrimmedString(@Nullable JSONObject skillConfig, String propertyKey) {
        if (skillConfig == null) {
            return null;
        }
        return StringUtils.trimToNull(skillConfig.getString(propertyKey));
    }

    /**
     * 读取单个 skillConfig 属性（内部会解析一次 JSON）。若需连续读取多个属性，请优先使用
     * {@link #getSkillConfigOrNull()} + {@link #readSkillConfigTrimmedString(JSONObject, String)}，避免重复解析。
     *
     * @param propertyKey skillConfig 下的属性名
     * @return 非空且 trim 后非空的字符串；否则 {@code null}
     */
    @Nullable
    public String readSkillConfigTrimmedString(String propertyKey) {
        return readSkillConfigTrimmedString(getSkillConfigOrNull(), propertyKey);
    }

    public static String skillConfigMissingUserHint() {
        return "架构权限配置不可用：请检查 Apollo 配置项 " + APOLLO_PRIVILEGES_CONFIG_KEY + " 的 JSON 是否包含 skillConfig";
    }

    /**
     * 管理端可新建系统技能的 boId 集合；Apollo key 为
     * {@code skillConfig.manage.system.skill.creator.bo.ids}，值为逗号分隔字符串，例如 {@code "10001,10002"}。
     * 配置缺失、非法项忽略；永不返回 {@code null}。
     */
    public Set<Long> readManageSystemSkillCreatorBoIds() {
        String text = readSkillConfigTrimmedString(SKILL_CFG_MANAGE_SYSTEM_SKILL_CREATOR_BO_IDS);
        if (text == null) {
            return Collections.emptySet();
        }
        Set<Long> result = new LinkedHashSet<>();
        for (String part : text.split(",")) {
            Long id = parseBoIdToken(part);
            if (id != null) {
                result.add(id);
            }
        }
        return Collections.unmodifiableSet(result);
    }

    @Nullable
    private static Long parseBoIdToken(String token) {
        String t = StringUtils.trimToNull(token);
        if (t == null) {
            return null;
        }
        try {
            return Long.parseLong(t);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    /**
     * @return {@code toolConfig} 对象；配置为空、JSON 非法、根节点或 toolConfig 缺失时返回 {@code null}
     */
    @Nullable
    public JSONObject getToolConfigOrNull() {
        if (StringUtils.isBlank(privilegesConfigJson)) {
            return null;
        }
        try {
            JSONObject root = JSONObject.parseObject(privilegesConfigJson);
            if (root == null) {
                return null;
            }
            return root.getJSONObject("toolConfig");
        } catch (RuntimeException e) {
            LoggerFactory.getLogger(ArchitecturePrivilegesConfigAccessor.class).warn("解析 {} 失败: {}",
                APOLLO_PRIVILEGES_CONFIG_KEY, e.getMessage());
            return null;
        }
    }

    /**
     * 在已解析的 {@code toolConfig} 上读取字符串并做 trim，空串视为未配置。
     */
    @Nullable
    public String readToolConfigTrimmedString(@Nullable JSONObject toolConfig, String propertyKey) {
        if (toolConfig == null) {
            return null;
        }
        return StringUtils.trimToNull(toolConfig.getString(propertyKey));
    }

    public static String toolConfigMissingUserHint() {
        return "架构权限配置不可用：请检查 Apollo 配置项 " + APOLLO_PRIVILEGES_CONFIG_KEY + " 的 JSON 是否包含 toolConfig";
    }
}
