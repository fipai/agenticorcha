package com.nxin.chatbot.toolproxy.domain;

import com.alibaba.fastjson2.JSONArray;
import lombok.Builder;
import lombok.Data;

import java.util.List;
import java.util.Set;

/**
 * 单次 Proxy 调用的工具运行时描述（由 skill_detail + in_parameters 组装）。
 */
@Data
@Builder
public class ToolRegistration {

    public static final int ERR_TOKEN_INVALID = 40101;
    public static final int ERR_FORBIDDEN = 40301;
    public static final int ERR_CONTEXT_MISSING = 40302;
    public static final int ERR_PARAM_INVALID = 40001;
    public static final int ERR_TOOL_NOT_FOUND = 40401;
    public static final int ERR_DOWNSTREAM_FAIL = 50201;

    public enum AdapterType {
        /** 管理端 skill_detail HTTP 工具代发 */
        HTTP_FORWARD
    }

    /**
     * @param sessionField Session 字段（如 userId、factoryId）
     * @param targetPath   下游参数名（管理端 name）；必填+factoryId 时运行时仍可改为 factoryKey
     * @param required     true：Session 必有、不进 Agent meta；false：可选注入，键名固定为 targetPath
     */
    public record IdentityInjectRule(String sessionField, String targetPath, boolean required) {
    }

    private String toolCode;
    private Long skillId;
    private String skillCode;
    private AdapterType adapter;
    @Builder.Default
    private Set<String> requiredContext = Set.of();
    @Builder.Default
    private List<IdentityInjectRule> identityInject = List.of();
    private JSONArray parameterDefinitions;
    private boolean skillBindable;
    private boolean directCallable;
}
