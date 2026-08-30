package com.nxin.chatbot.mcp.service.impl;

import com.nxin.chatbot.mcp.constants.McpConstants;
import com.nxin.chatbot.mcp.dao.McpHumanBindingDao;
import com.nxin.chatbot.mcp.dao.McpServerConfigDao;
import com.nxin.chatbot.mcp.domain.McpServerConfig;
import com.nxin.chatbot.mcp.domain.param.McpCredentialsParam;
import com.nxin.chatbot.mcp.domain.param.McpServerConfigParam;
import com.nxin.chatbot.mcp.domain.vo.McpServerConfigVo;
import com.nxin.chatbot.mcp.service.McpServerConfigService;
import com.nxin.chatbot.mcp.support.McpServerConfigAssembler;
import com.nxin.common.entity.SysResult;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

import jakarta.annotation.Resource;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
public class McpServerConfigServiceImpl implements McpServerConfigService {

    private static final Logger log = LoggerFactory.getLogger(McpServerConfigServiceImpl.class);

    private static final Pattern NAME_PATTERN = Pattern.compile("^[a-zA-Z][a-zA-Z0-9_-]{1,254}$");

    @Resource
    private McpServerConfigDao mcpServerConfigDao;
    @Resource
    private McpHumanBindingDao mcpHumanBindingDao;

    @Override
    public SysResult<?> create(Long operatorId, McpServerConfigParam param) {
        String err = validateForCreate(param);
        if (err != null) {
            return SysResult.fail(err);
        }
        long enterpriseId = param.getEnterpriseId() == null
                ? McpConstants.PLATFORM_ENTERPRISE_ID
                : param.getEnterpriseId();
        String name = param.getName().trim();
        String alias = StringUtils.defaultString(param.getAlias()).trim();
        if (mcpServerConfigDao.selectByEnterpriseAndName(enterpriseId, name) != null) {
            return SysResult.fail("同企业下 MCP 名称已存在");
        }

        Date now = new Date();
        McpServerConfig entity = new McpServerConfig();
        entity.setEnterpriseId(enterpriseId);
        entity.setName(name);
        entity.setAlias(alias);
        entity.setDescription(StringUtils.defaultString(param.getDescription()));
        entity.setEnabled(param.getEnabled() == null || param.getEnabled());
        entity.setTransportType(normalizeTransport(param.getTransportType()));
        entity.setUrl(param.getUrl().trim());
        entity.setHeadersJson(McpServerConfigAssembler.buildHeadersJson(param.getHeaders()));
        entity.setAuthType(normalizeAuthType(param.getAuthType()));
        entity.setAuthConfigJson(McpServerConfigAssembler.buildAuthConfigJson(
                param.getApiKeyHeader(), param.getApiKey(), param.getToken()));
        entity.setAdvancedConfigJson(McpServerConfigAssembler.buildAdvancedConfigJson(param));
        entity.setStatus(true);
        entity.setCreateBy(operatorId == null ? 0L : operatorId);
        entity.setUpdateBy(operatorId == null ? 0L : operatorId);
        entity.setCreateTime(now);
        entity.setUpdateTime(now);
        mcpServerConfigDao.insertSelective(entity);
        log.info("MCP create id={} enterpriseId={} name={} by={}",
                entity.getId(), enterpriseId, entity.getName(), operatorId);
        return SysResult.success(McpServerConfigAssembler.toVo(entity));
    }

    @Override
    public SysResult<?> update(Long operatorId, McpServerConfigParam param) {
        if (param == null || param.getId() == null) {
            return SysResult.fail("id 不能为空");
        }
        McpServerConfig existing = mcpServerConfigDao.selectByPrimaryKey(param.getId());
        if (existing == null) {
            return SysResult.fail("MCP 服务不存在");
        }
        if (StringUtils.isNotBlank(param.getTransportType())
                && !McpConstants.ALLOWED_TRANSPORTS.contains(normalizeTransport(param.getTransportType()))) {
            return SysResult.fail("不支持的传输类型，仅允许 sse / http-streamable");
        }
        if (StringUtils.isNotBlank(param.getAuthType())
                && !McpConstants.ALLOWED_AUTH_TYPES.contains(normalizeAuthType(param.getAuthType()))) {
            return SysResult.fail("不支持的认证类型，仅允许 none / api_key / bearer");
        }
        if (StringUtils.isNotBlank(param.getUrl()) && !isHttpUrl(param.getUrl().trim())) {
            return SysResult.fail("url 须为 http/https 地址");
        }
        // name 对齐 WeKnora：创建后不可改
        if (StringUtils.isNotBlank(param.getName())
                && !param.getName().trim().equals(existing.getName())) {
            return SysResult.fail("名称创建后不可修改");
        }
        if (param.getAlias() != null) {
            String alias = param.getAlias().trim();
            if (alias.length() > 255) {
                return SysResult.fail("别名最长 255 字符");
            }
            existing.setAlias(alias);
        }
        if (param.getDescription() != null) {
            existing.setDescription(param.getDescription());
        }
        if (param.getEnabled() != null) {
            existing.setEnabled(param.getEnabled());
        }
        if (StringUtils.isNotBlank(param.getTransportType())) {
            existing.setTransportType(normalizeTransport(param.getTransportType()));
        }
        if (StringUtils.isNotBlank(param.getUrl())) {
            existing.setUrl(param.getUrl().trim());
        }
        if (param.getHeaders() != null) {
            existing.setHeadersJson(McpServerConfigAssembler.buildHeadersJson(param.getHeaders()));
        }
        if (StringUtils.isNotBlank(param.getAuthType())) {
            existing.setAuthType(normalizeAuthType(param.getAuthType()));
        }
        if (param.getApiKeyHeader() != null) {
            existing.setAuthConfigJson(McpServerConfigAssembler.mergeAuthConfigJson(
                    existing.getAuthConfigJson(), param.getApiKeyHeader(), null, null, false, false));
        }
        if (param.getTimeout() != null || param.getRetryCount() != null || param.getRetryDelay() != null) {
            existing.setAdvancedConfigJson(
                    McpServerConfigAssembler.mergeAdvancedConfigJson(existing.getAdvancedConfigJson(), param));
        }
        existing.setUpdateBy(operatorId == null ? 0L : operatorId);
        existing.setUpdateTime(new Date());
        mcpServerConfigDao.updateByPrimaryKeySelective(existing);
        return SysResult.success(McpServerConfigAssembler.toVo(
                mcpServerConfigDao.selectByPrimaryKey(existing.getId())));
    }

    @Override
    public SysResult<?> delete(Long operatorId, Long id) {
        if (id == null) {
            return SysResult.fail("id 不能为空");
        }
        McpServerConfig existing = mcpServerConfigDao.selectByPrimaryKey(id);
        if (existing == null) {
            return SysResult.fail("MCP 服务不存在");
        }
        // 释放 uk_mcp_enterprise_name，避免软删后无法重建同名
        McpServerConfig update = new McpServerConfig();
        update.setId(id);
        update.setStatus(false);
        update.setEnabled(false);
        update.setName(trimForUk(existing.getName(), id, 255));
        update.setAlias(trimForUk(existing.getAlias(), id, 255));
        update.setUpdateBy(operatorId == null ? 0L : operatorId);
        update.setUpdateTime(new Date());
        mcpServerConfigDao.updateByPrimaryKeySelective(update);
        mcpHumanBindingDao.softDeleteByMcpServerId(id, operatorId == null ? 0L : operatorId);
        log.info("MCP delete id={} by={}", id, operatorId);
        return SysResult.success("删除成功");
    }

    @Override
    public SysResult<?> getById(Long id) {
        if (id == null) {
            return SysResult.fail("id 不能为空");
        }
        McpServerConfig entity = mcpServerConfigDao.selectByPrimaryKey(id);
        if (entity == null) {
            return SysResult.fail("MCP 服务不存在");
        }
        return SysResult.success(McpServerConfigAssembler.toVo(entity));
    }

    @Override
    public SysResult<?> list(McpServerConfigParam param) {
        Long enterpriseId = param == null ? null : param.getEnterpriseId();
        Boolean enabled = param == null ? null : param.getEnabled();
        String keyword = param == null ? null : param.getKeyword();
        // 未传 enterpriseId：查全部（管理端平台运营）；传了则本企业+平台
        boolean includePlatform = enterpriseId != null;
        List<McpServerConfig> list = mcpServerConfigDao.selectByEnterpriseScope(
                enterpriseId, includePlatform, enabled, keyword);
        List<McpServerConfigVo> vos = list.stream()
                .map(McpServerConfigAssembler::toVo)
                .collect(Collectors.toList());
        return SysResult.success(vos);
    }

    @Override
    public SysResult<?> updateCredentials(Long operatorId, Long id, McpCredentialsParam credentials) {
        if (id == null) {
            return SysResult.fail("id 不能为空");
        }
        if (credentials == null) {
            return SysResult.fail("凭据不能为空");
        }
        McpServerConfig existing = mcpServerConfigDao.selectByPrimaryKey(id);
        if (existing == null) {
            return SysResult.fail("MCP 服务不存在");
        }
        String merged = McpServerConfigAssembler.mergeAuthConfigJson(
                existing.getAuthConfigJson(),
                null,
                credentials.getApiKey(),
                credentials.getToken(),
                false,
                false);
        McpServerConfig update = new McpServerConfig();
        update.setId(id);
        update.setAuthConfigJson(merged);
        update.setUpdateBy(operatorId == null ? 0L : operatorId);
        update.setUpdateTime(new Date());
        mcpServerConfigDao.updateByPrimaryKeySelective(update);
        return SysResult.success(McpServerConfigAssembler.toVo(mcpServerConfigDao.selectByPrimaryKey(id)));
    }

    @Override
    public SysResult<?> clearCredential(Long operatorId, Long id, String field) {
        if (id == null) {
            return SysResult.fail("id 不能为空");
        }
        if (!"api_key".equals(field) && !"token".equals(field)) {
            return SysResult.fail("field 仅支持 api_key 或 token");
        }
        McpServerConfig existing = mcpServerConfigDao.selectByPrimaryKey(id);
        if (existing == null) {
            return SysResult.fail("MCP 服务不存在");
        }
        String merged = McpServerConfigAssembler.mergeAuthConfigJson(
                existing.getAuthConfigJson(),
                null,
                null,
                null,
                "api_key".equals(field),
                "token".equals(field));
        McpServerConfig update = new McpServerConfig();
        update.setId(id);
        update.setAuthConfigJson(merged);
        update.setUpdateBy(operatorId == null ? 0L : operatorId);
        update.setUpdateTime(new Date());
        mcpServerConfigDao.updateByPrimaryKeySelective(update);
        return SysResult.success(McpServerConfigAssembler.toVo(mcpServerConfigDao.selectByPrimaryKey(id)));
    }

    @Override
    public List<McpServerConfigVo> listVoByIds(List<Long> ids) {
        if (CollectionUtils.isEmpty(ids)) {
            return Collections.emptyList();
        }
        return mcpServerConfigDao.selectByIds(ids).stream()
                .map(McpServerConfigAssembler::toVo)
                .collect(Collectors.toList());
    }

    private String validateForCreate(McpServerConfigParam param) {
        if (param == null) {
            return "参数不能为空";
        }
        if (StringUtils.isBlank(param.getName()) || !NAME_PATTERN.matcher(param.getName().trim()).matches()) {
            return "名称须为英文标识：以字母开头，仅含字母数字_-，长度 2-255，创建后不可改";
        }
        if (param.getAlias() != null && param.getAlias().trim().length() > 255) {
            return "别名最长 255 字符";
        }
        if (StringUtils.isBlank(param.getUrl()) || !isHttpUrl(param.getUrl().trim())) {
            return "url 须为 http/https 地址";
        }
        String transport = normalizeTransport(param.getTransportType());
        if (!McpConstants.ALLOWED_TRANSPORTS.contains(transport)) {
            return "不支持的传输类型，仅允许 sse / http-streamable";
        }
        String auth = normalizeAuthType(param.getAuthType());
        if (!McpConstants.ALLOWED_AUTH_TYPES.contains(auth)) {
            return "不支持的认证类型，仅允许 none / api_key / bearer";
        }
        return null;
    }

    private static String normalizeTransport(String transportType) {
        if (StringUtils.isBlank(transportType)) {
            return McpConstants.TRANSPORT_HTTP_STREAMABLE;
        }
        return transportType.trim().toLowerCase(Locale.ROOT);
    }

    private static String normalizeAuthType(String authType) {
        if (StringUtils.isBlank(authType)) {
            return McpConstants.AUTH_NONE;
        }
        return authType.trim().toLowerCase(Locale.ROOT);
    }

    private static boolean isHttpUrl(String url) {
        String lower = url.toLowerCase(Locale.ROOT);
        return lower.startsWith("http://") || lower.startsWith("https://");
    }

    private static String trimForUk(String value, Long id, int maxLen) {
        String suffix = "_del_" + id;
        String base = StringUtils.defaultString(value);
        int max = Math.max(0, maxLen - suffix.length());
        if (base.length() > max) {
            base = base.substring(0, max);
        }
        return base + suffix;
    }
}
