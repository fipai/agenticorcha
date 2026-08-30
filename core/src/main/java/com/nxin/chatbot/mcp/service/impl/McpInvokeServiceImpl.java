package com.nxin.chatbot.mcp.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.alibaba.fastjson2.TypeReference;
import com.nxin.chatbot.mcp.client.McpProtocolClient;
import com.nxin.chatbot.mcp.constants.McpConstants;
import com.nxin.chatbot.mcp.dao.McpServerConfigDao;
import com.nxin.chatbot.mcp.domain.McpServerConfig;
import com.nxin.chatbot.mcp.domain.param.McpToolCallParam;
import com.nxin.chatbot.mcp.service.McpInvokeService;
import com.nxin.common.entity.SysResult;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import jakarta.annotation.Resource;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class McpInvokeServiceImpl implements McpInvokeService {

    private static final Logger log = LoggerFactory.getLogger(McpInvokeServiceImpl.class);

    @Resource
    private McpServerConfigDao mcpServerConfigDao;

    @Override
    public SysResult<?> listTools(Long mcpServerId) {
        try {
            McpServerConfig config = requireEnabled(mcpServerId);
            McpProtocolClient client = buildClient(config);
            client.initialize();
            List<JSONObject> tools = client.listTools();
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("mcpServerId", config.getId());
            data.put("alias", config.getAlias());
            data.put("name", config.getName());
            data.put("tools", tools);
            return SysResult.success(data);
        } catch (McpInvokeException e) {
            return SysResult.fail(e.getMessage());
        } catch (RuntimeException e) {
            log.warn("MCP listTools failed id={}: {}", mcpServerId, e.getMessage(), e);
            String msg = StringUtils.defaultIfBlank(e.getMessage(), e.getClass().getSimpleName());
            return SysResult.fail("MCP tools/list 失败: " + msg);
        }
    }

    @Override
    public SysResult<?> listToolsByName(Long enterpriseId, String name) {
        try {
            McpServerConfig config = requireByName(enterpriseId, name);
            return listTools(config.getId());
        } catch (McpInvokeException e) {
            return SysResult.fail(e.getMessage());
        }
    }

    @Override
    public SysResult<?> listToolsByAlias(Long enterpriseId, String alias) {
        try {
            McpServerConfig config = requireByAlias(enterpriseId, alias);
            return listTools(config.getId());
        } catch (McpInvokeException e) {
            return SysResult.fail(e.getMessage());
        }
    }

    @Override
    @SuppressWarnings("unchecked")
    public SysResult<?> testConnection(Long mcpServerId) {
        SysResult<?> listed = listTools(mcpServerId);
        if (listed == null || listed.getCode() == null || listed.getCode() != 0) {
            String msg = listed == null ? "测试失败" : listed.getMsg();
            Map<String, Object> fail = new LinkedHashMap<>();
            fail.put("success", false);
            fail.put("message", msg == null || msg.isBlank() ? "连接失败" : msg);
            fail.put("tools", List.of());
            // code=0：便于前端在抽屉内展示结果，避免全局错误通知
            return SysResult.success(fail);
        }
        Map<String, Object> raw = listed.getData() instanceof Map
                ? (Map<String, Object>) listed.getData()
                : Map.of();
        List<?> tools = raw.get("tools") instanceof List ? (List<?>) raw.get("tools") : List.of();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("success", true);
        data.put("message", "连接成功，发现 " + tools.size() + " 个工具");
        data.put("mcpServerId", raw.get("mcpServerId"));
        data.put("alias", raw.get("alias"));
        data.put("name", raw.get("name"));
        data.put("tools", tools);
        return SysResult.success(data);
    }

    @Override
    public SysResult<?> callTool(Long mcpServerId, McpToolCallParam param) {
        if (param == null || StringUtils.isBlank(param.getName())) {
            return SysResult.fail("tool name 不能为空");
        }
        try {
            McpServerConfig config = requireEnabled(mcpServerId);
            McpProtocolClient client = buildClient(config);
            client.initialize();
            JSONObject result = client.callTool(param.getName().trim(), param.getArguments());
            boolean isError = Boolean.TRUE.equals(result.getBoolean("isError"));
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("mcpServerId", config.getId());
            data.put("alias", config.getAlias());
            data.put("tool", param.getName().trim());
            data.put("isError", isError);
            data.put("text", McpProtocolClient.extractContentText(result));
            data.put("raw", result);
            if (isError) {
                return SysResult.fail("MCP 工具返回错误: " + data.get("text"));
            }
            return SysResult.success(data);
        } catch (McpInvokeException e) {
            return SysResult.fail(e.getMessage());
        } catch (RuntimeException e) {
            log.warn("MCP callTool failed id={} tool={}: {}", mcpServerId, param.getName(), e.getMessage());
            return SysResult.fail("MCP tools/call 失败: " + e.getMessage());
        }
    }

    @Override
    public SysResult<?> callToolByName(Long enterpriseId, String name, McpToolCallParam param) {
        try {
            McpServerConfig config = requireByName(enterpriseId, name);
            return callTool(config.getId(), param);
        } catch (McpInvokeException e) {
            return SysResult.fail(e.getMessage());
        }
    }

    @Override
    public SysResult<?> callToolByAlias(Long enterpriseId, String alias, McpToolCallParam param) {
        try {
            McpServerConfig config = requireByAlias(enterpriseId, alias);
            return callTool(config.getId(), param);
        } catch (McpInvokeException e) {
            return SysResult.fail(e.getMessage());
        }
    }

    private McpServerConfig requireEnabled(Long mcpServerId) {
        if (mcpServerId == null) {
            throw new McpInvokeException("mcpServerId 不能为空");
        }
        McpServerConfig config = mcpServerConfigDao.selectByPrimaryKey(mcpServerId);
        if (config == null) {
            throw new McpInvokeException("MCP 服务不存在");
        }
        if (!Boolean.TRUE.equals(config.getEnabled())) {
            throw new McpInvokeException("MCP 服务未启用");
        }
        if (StringUtils.isBlank(config.getUrl())) {
            throw new McpInvokeException("MCP url 未配置");
        }
        String transport = StringUtils.defaultString(config.getTransportType()).toLowerCase(Locale.ROOT);
        if (!McpConstants.ALLOWED_TRANSPORTS.contains(transport)) {
            throw new McpInvokeException("不支持的传输类型: " + transport);
        }
        return config;
    }

    private McpServerConfig requireByName(Long enterpriseId, String name) {
        if (StringUtils.isBlank(name)) {
            throw new McpInvokeException("name 不能为空");
        }
        long ent = enterpriseId == null ? McpConstants.PLATFORM_ENTERPRISE_ID : enterpriseId;
        McpServerConfig exact = mcpServerConfigDao.selectByEnterpriseAndName(ent, name.trim());
        if (exact != null && Boolean.TRUE.equals(exact.getEnabled())) {
            return exact;
        }
        if (ent != McpConstants.PLATFORM_ENTERPRISE_ID) {
            McpServerConfig platform = mcpServerConfigDao.selectByEnterpriseAndName(
                    McpConstants.PLATFORM_ENTERPRISE_ID, name.trim());
            if (platform != null && Boolean.TRUE.equals(platform.getEnabled())) {
                return platform;
            }
        }
        throw new McpInvokeException("未找到已注册且启用的 MCP: name=" + name);
    }

    private McpServerConfig requireByAlias(Long enterpriseId, String alias) {
        if (StringUtils.isBlank(alias)) {
            throw new McpInvokeException("alias 不能为空");
        }
        long ent = enterpriseId == null ? McpConstants.PLATFORM_ENTERPRISE_ID : enterpriseId;
        McpServerConfig exact = mcpServerConfigDao.selectByEnterpriseAndAlias(ent, alias.trim());
        if (exact != null && Boolean.TRUE.equals(exact.getEnabled())) {
            return exact;
        }
        if (ent != McpConstants.PLATFORM_ENTERPRISE_ID) {
            McpServerConfig platform = mcpServerConfigDao.selectByEnterpriseAndAlias(
                    McpConstants.PLATFORM_ENTERPRISE_ID, alias.trim());
            if (platform != null && Boolean.TRUE.equals(platform.getEnabled())) {
                return platform;
            }
        }
        throw new McpInvokeException("未找到已注册且启用的 MCP: alias=" + alias);
    }

    private McpProtocolClient buildClient(McpServerConfig config) {
        Map<String, String> headers = parseHeaders(config.getHeadersJson());
        applyAuth(headers, config);
        long timeout = 30L;
        if (StringUtils.isNotBlank(config.getAdvancedConfigJson())) {
            JSONObject advanced = JSON.parseObject(config.getAdvancedConfigJson());
            if (advanced != null && advanced.getInteger("timeout") != null) {
                timeout = advanced.getInteger("timeout");
            }
        }
        return new McpProtocolClient(config.getUrl().trim(), headers, timeout);
    }

    private static void applyAuth(Map<String, String> headers, McpServerConfig config) {
        String authType = StringUtils.defaultIfBlank(config.getAuthType(), McpConstants.AUTH_NONE)
                .toLowerCase(Locale.ROOT);
        JSONObject auth = StringUtils.isBlank(config.getAuthConfigJson())
                ? new JSONObject()
                : JSON.parseObject(config.getAuthConfigJson());
        if (auth == null) {
            auth = new JSONObject();
        }
        String apiKey = StringUtils.trimToNull(auth.getString("api_key"));
        String token = StringUtils.trimToNull(auth.getString("token"));
        if (McpConstants.AUTH_API_KEY.equals(authType)) {
            // 兼容误配：auth_type=api_key 但只存了 token（管理端切换类型后常见）
            String secret = apiKey != null ? apiKey : token;
            if (secret != null) {
                String headerName = StringUtils.defaultIfBlank(auth.getString("api_key_header"), "X-API-Key");
                if ("Authorization".equalsIgnoreCase(headerName)
                        && !secret.regionMatches(true, 0, "Bearer ", 0, 7)) {
                    headers.put("Authorization", "Bearer " + secret);
                } else {
                    headers.put(headerName, secret);
                }
            }
        } else if (McpConstants.AUTH_BEARER.equals(authType)) {
            String secret = token != null ? token : apiKey;
            if (secret != null) {
                if (secret.regionMatches(true, 0, "Bearer ", 0, 7)) {
                    headers.put("Authorization", secret);
                } else {
                    headers.put("Authorization", "Bearer " + secret);
                }
            }
        }
        // 最终兜底：配置了 token 却未写入 Authorization（auth_type 配错时）
        if (!headers.containsKey("Authorization") && token != null
                && (McpConstants.AUTH_API_KEY.equals(authType) || McpConstants.AUTH_NONE.equals(authType))) {
            // 测试库 openapi-server 仅认 Bearer；有 token 则优先补 Bearer，避免 401 空响应被误报
            headers.put("Authorization", "Bearer " + token);
            log.warn("MCP auth fallback: auth_type={} 未生效，已用 token 补 Authorization Bearer, name={}",
                    authType, config.getName());
        }
    }

    private static Map<String, String> parseHeaders(String headersJson) {
        if (StringUtils.isBlank(headersJson)) {
            return new HashMap<>();
        }
        Map<String, String> map = JSON.parseObject(headersJson, new TypeReference<Map<String, String>>() {
        });
        return map == null ? new HashMap<>() : new HashMap<>(map);
    }

    private static final class McpInvokeException extends RuntimeException {
        private McpInvokeException(String message) {
            super(message);
        }
    }
}
