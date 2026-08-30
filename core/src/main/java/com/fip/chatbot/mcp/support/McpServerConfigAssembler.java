package com.nxin.chatbot.mcp.support;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.alibaba.fastjson2.TypeReference;
import com.nxin.chatbot.mcp.constants.McpConstants;
import com.nxin.chatbot.mcp.domain.McpServerConfig;
import com.nxin.chatbot.mcp.domain.param.McpServerConfigParam;
import com.nxin.chatbot.mcp.domain.vo.McpServerConfigVo;
import org.apache.commons.lang3.StringUtils;

import java.util.Collections;
import java.util.Map;

/**
 * MCP 配置实体 ↔ VO / JSON 字段组装。
 */
public final class McpServerConfigAssembler {

    private McpServerConfigAssembler() {
    }

    public static McpServerConfigVo toVo(McpServerConfig entity) {
        if (entity == null) {
            return null;
        }
        McpServerConfigVo vo = new McpServerConfigVo();
        vo.setId(entity.getId());
        vo.setEnterpriseId(entity.getEnterpriseId());
        vo.setName(entity.getName());
        vo.setAlias(entity.getAlias());
        vo.setDescription(entity.getDescription());
        vo.setEnabled(entity.getEnabled());
        vo.setTransportType(entity.getTransportType());
        vo.setUrl(entity.getUrl());
        vo.setHeaders(parseHeaders(entity.getHeadersJson()));
        vo.setAuthType(StringUtils.defaultIfBlank(entity.getAuthType(), McpConstants.AUTH_NONE));
        vo.setCreateTime(entity.getCreateTime());
        vo.setUpdateTime(entity.getUpdateTime());

        JSONObject auth = parseObject(entity.getAuthConfigJson());
        String apiKey = auth.getString("api_key");
        String token = auth.getString("token");
        vo.setApiKeyHeader(StringUtils.defaultIfBlank(auth.getString("api_key_header"), "X-API-Key"));
        vo.setApiKeyConfigured(StringUtils.isNotBlank(apiKey));
        vo.setTokenConfigured(StringUtils.isNotBlank(token));

        JSONObject advanced = parseObject(entity.getAdvancedConfigJson());
        vo.setTimeout(advanced.getInteger("timeout"));
        vo.setRetryCount(advanced.getInteger("retry_count"));
        vo.setRetryDelay(advanced.getInteger("retry_delay"));
        return vo;
    }

    /**
     * 下发给 Agent（如 ZXH2）的运行时配置：含连接凭据，仅服务端链路使用。
     */
    public static JSONObject toRuntimePayload(McpServerConfig entity) {
        if (entity == null) {
            return null;
        }
        JSONObject json = new JSONObject();
        json.put("id", entity.getId());
        json.put("enterprise_id", entity.getEnterpriseId());
        json.put("name", entity.getName());
        json.put("alias", entity.getAlias());
        json.put("description", StringUtils.defaultString(entity.getDescription()));
        json.put("enabled", Boolean.TRUE.equals(entity.getEnabled()));
        json.put("transport_type", entity.getTransportType());
        json.put("url", entity.getUrl());
        json.put("headers", parseHeaders(entity.getHeadersJson()));
        json.put("auth_type", StringUtils.defaultIfBlank(entity.getAuthType(), McpConstants.AUTH_NONE));
        json.put("auth_config", parseObject(entity.getAuthConfigJson()));
        json.put("advanced_config", parseObject(entity.getAdvancedConfigJson()));
        return json;
    }

    public static String buildHeadersJson(Map<String, String> headers) {
        if (headers == null || headers.isEmpty()) {
            return "{}";
        }
        return JSON.toJSONString(headers);
    }

    public static String buildAuthConfigJson(String apiKeyHeader, String apiKey, String token) {
        JSONObject json = new JSONObject();
        if (StringUtils.isNotBlank(apiKeyHeader)) {
            json.put("api_key_header", apiKeyHeader);
        }
        if (StringUtils.isNotBlank(apiKey)) {
            json.put("api_key", apiKey);
        }
        if (StringUtils.isNotBlank(token)) {
            json.put("token", token);
        }
        return json.toJSONString();
    }

    public static String mergeAuthConfigJson(String existingJson, String apiKeyHeader,
                                             String apiKey, String token, boolean clearApiKey, boolean clearToken) {
        JSONObject json = parseObject(existingJson);
        if (StringUtils.isNotBlank(apiKeyHeader)) {
            json.put("api_key_header", apiKeyHeader);
        }
        if (clearApiKey) {
            json.remove("api_key");
        } else if (apiKey != null) {
            // null = 不改；空串 = 清空；非空 = 覆盖
            if (StringUtils.isBlank(apiKey)) {
                json.remove("api_key");
            } else {
                json.put("api_key", apiKey);
            }
        }
        if (clearToken) {
            json.remove("token");
        } else if (token != null) {
            if (StringUtils.isBlank(token)) {
                json.remove("token");
            } else {
                json.put("token", token);
            }
        }
        return json.toJSONString();
    }

    public static String buildAdvancedConfigJson(McpServerConfigParam param) {
        JSONObject json = new JSONObject();
        json.put("timeout", param.getTimeout() != null ? param.getTimeout() : 30);
        json.put("retry_count", param.getRetryCount() != null ? param.getRetryCount() : 3);
        json.put("retry_delay", param.getRetryDelay() != null ? param.getRetryDelay() : 1);
        return json.toJSONString();
    }

    public static String mergeAdvancedConfigJson(String existingJson, McpServerConfigParam param) {
        JSONObject json = parseObject(existingJson);
        if (param.getTimeout() != null) {
            json.put("timeout", param.getTimeout());
        }
        if (param.getRetryCount() != null) {
            json.put("retry_count", param.getRetryCount());
        }
        if (param.getRetryDelay() != null) {
            json.put("retry_delay", param.getRetryDelay());
        }
        if (!json.containsKey("timeout")) {
            json.put("timeout", 30);
        }
        if (!json.containsKey("retry_count")) {
            json.put("retry_count", 3);
        }
        if (!json.containsKey("retry_delay")) {
            json.put("retry_delay", 1);
        }
        return json.toJSONString();
    }

    private static Map<String, String> parseHeaders(String headersJson) {
        if (StringUtils.isBlank(headersJson)) {
            return Collections.emptyMap();
        }
        Map<String, String> map = JSON.parseObject(headersJson, new TypeReference<Map<String, String>>() {
        });
        return map == null ? Collections.emptyMap() : map;
    }

    private static JSONObject parseObject(String json) {
        if (StringUtils.isBlank(json)) {
            return new JSONObject();
        }
        JSONObject obj = JSON.parseObject(json);
        return obj == null ? new JSONObject() : obj;
    }
}
