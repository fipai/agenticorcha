package com.nxin.chatbot.mcp.service.impl;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.digital.dao.DigitalHumanDao;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.mcp.constants.McpConstants;
import com.nxin.chatbot.mcp.dao.McpHumanBindingDao;
import com.nxin.chatbot.mcp.dao.McpServerConfigDao;
import com.nxin.chatbot.mcp.domain.McpHumanBinding;
import com.nxin.chatbot.mcp.domain.McpServerConfig;
import com.nxin.chatbot.mcp.domain.param.McpHumanBindingParam;
import com.nxin.chatbot.mcp.domain.vo.McpHumanBindingVo;
import com.nxin.chatbot.mcp.domain.vo.McpServerConfigVo;
import com.nxin.chatbot.mcp.service.McpHumanBindingService;
import com.nxin.chatbot.mcp.support.McpServerConfigAssembler;
import com.nxin.common.entity.SysResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

import jakarta.annotation.Resource;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class McpHumanBindingServiceImpl implements McpHumanBindingService {

    private static final Logger log = LoggerFactory.getLogger(McpHumanBindingServiceImpl.class);

    @Resource
    private McpHumanBindingDao mcpHumanBindingDao;
    @Resource
    private McpServerConfigDao mcpServerConfigDao;
    @Resource
    private DigitalHumanDao digitalHumanDao;

    @Override
    public SysResult<?> listByHumanId(Long humanId) {
        if (humanId == null) {
            return SysResult.fail("数字人 id 不能为空");
        }
        DigitalHuman human = digitalHumanDao.selectByPrimaryKey(humanId);
        if (human == null) {
            return SysResult.fail("数字人不存在");
        }
        List<McpHumanBinding> bindings = mcpHumanBindingDao.selectByHumanId(humanId);
        if (CollectionUtils.isEmpty(bindings)) {
            return SysResult.success(List.of());
        }
        List<Long> serverIds = bindings.stream().map(McpHumanBinding::getMcpServerId).toList();
        Map<Long, McpServerConfig> serverMap = mcpServerConfigDao.selectByIds(serverIds).stream()
                .collect(Collectors.toMap(McpServerConfig::getId, Function.identity(), (a, b) -> a));
        List<McpHumanBindingVo> result = new ArrayList<>();
        for (McpHumanBinding binding : bindings) {
            McpServerConfig server = serverMap.get(binding.getMcpServerId());
            if (server == null) {
                continue;
            }
            result.add(toBindingVo(binding, server));
        }
        return SysResult.success(result);
    }

    @Override
    public SysResult<?> bind(Long operatorId, McpHumanBindingParam param) {
        if (param == null || param.getHumanId() == null) {
            return SysResult.fail("数字人 id 不能为空");
        }
        Set<Long> serverIds = new LinkedHashSet<>();
        if (param.getMcpServerId() != null) {
            serverIds.add(param.getMcpServerId());
        }
        if (!CollectionUtils.isEmpty(param.getMcpServerIds())) {
            serverIds.addAll(param.getMcpServerIds().stream().filter(Objects::nonNull).toList());
        }
        if (serverIds.isEmpty()) {
            return SysResult.fail("mcpServerId 不能为空");
        }

        DigitalHuman human = digitalHumanDao.selectByPrimaryKey(param.getHumanId());
        if (human == null || Boolean.FALSE.equals(human.getStatus())) {
            return SysResult.fail("数字人不存在或已删除");
        }
        long humanEnterpriseId = human.getEnterpriseId() == null
                ? McpConstants.PLATFORM_ENTERPRISE_ID
                : human.getEnterpriseId();

        int bound = 0;
        for (Long serverId : serverIds) {
            McpServerConfig server = mcpServerConfigDao.selectByPrimaryKey(serverId);
            if (server == null) {
                return SysResult.fail("MCP 服务不存在: " + serverId);
            }
            if (!Boolean.TRUE.equals(server.getEnabled())) {
                return SysResult.fail("MCP 服务未启用: " + server.getName());
            }
            String scopeErr = validateBindScope(humanEnterpriseId, server);
            if (scopeErr != null) {
                return SysResult.fail(scopeErr);
            }
            upsertBinding(param.getHumanId(), server, operatorId);
            bound++;
        }
        log.info("MCP bind humanId={} count={} by={}", param.getHumanId(), bound, operatorId);
        return listByHumanId(param.getHumanId());
    }

    @Override
    public SysResult<?> unbind(Long operatorId, Long humanId, Long mcpServerId) {
        if (humanId == null || mcpServerId == null) {
            return SysResult.fail("humanId 与 mcpServerId 不能为空");
        }
        mcpHumanBindingDao.softDeleteByHumanAndServer(
                humanId, mcpServerId, operatorId == null ? 0L : operatorId);
        return SysResult.success("解绑成功");
    }

    @Override
    public SysResult<?> listAvailableForHuman(Long humanId) {
        if (humanId == null) {
            return SysResult.fail("数字人 id 不能为空");
        }
        DigitalHuman human = digitalHumanDao.selectByPrimaryKey(humanId);
        if (human == null) {
            return SysResult.fail("数字人不存在");
        }
        long enterpriseId = human.getEnterpriseId() == null
                ? McpConstants.PLATFORM_ENTERPRISE_ID
                : human.getEnterpriseId();
        List<McpServerConfig> list = mcpServerConfigDao.selectByEnterpriseScope(
                enterpriseId, true, true, null);
        List<McpServerConfigVo> vos = list.stream()
                .map(McpServerConfigAssembler::toVo)
                .collect(Collectors.toList());
        return SysResult.success(vos);
    }

    @Override
    public JSONArray listEnabledRuntimeConfigsByHumanId(Long humanId) {
        JSONArray out = new JSONArray();
        if (humanId == null) {
            return out;
        }
        List<McpHumanBinding> bindings = mcpHumanBindingDao.selectByHumanId(humanId);
        if (CollectionUtils.isEmpty(bindings)) {
            return out;
        }
        List<Long> serverIds = bindings.stream()
                .map(McpHumanBinding::getMcpServerId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (serverIds.isEmpty()) {
            return out;
        }
        Map<Long, McpServerConfig> serverMap = mcpServerConfigDao.selectByIds(serverIds).stream()
                .collect(Collectors.toMap(McpServerConfig::getId, Function.identity(), (a, b) -> a));
        for (McpHumanBinding binding : bindings) {
            McpServerConfig server = serverMap.get(binding.getMcpServerId());
            if (server == null || !Boolean.TRUE.equals(server.getEnabled())) {
                continue;
            }
            JSONObject payload = McpServerConfigAssembler.toRuntimePayload(server);
            if (payload != null) {
                out.add(payload);
            }
        }
        return out;
    }

    private void upsertBinding(Long humanId, McpServerConfig server, Long operatorId) {
        Long op = operatorId == null ? 0L : operatorId;
        McpHumanBinding existing = mcpHumanBindingDao.selectByHumanAndServer(humanId, server.getId());
        Date now = new Date();
        if (existing == null) {
            McpHumanBinding row = new McpHumanBinding();
            row.setHumanId(humanId);
            row.setMcpServerId(server.getId());
            row.setEnterpriseId(server.getEnterpriseId());
            row.setStatus(true);
            row.setCreateBy(op);
            row.setUpdateBy(op);
            row.setCreateTime(now);
            row.setUpdateTime(now);
            mcpHumanBindingDao.insertSelective(row);
            return;
        }
        if (!Boolean.TRUE.equals(existing.getStatus())) {
            existing.setStatus(true);
            existing.setEnterpriseId(server.getEnterpriseId());
            existing.setUpdateBy(op);
            existing.setUpdateTime(now);
            mcpHumanBindingDao.updateByPrimaryKeySelective(existing);
        }
    }

    /**
     * 平台 MCP 可绑任意数字人；企业 MCP 仅可绑同企业数字人。
     */
    private String validateBindScope(long humanEnterpriseId, McpServerConfig server) {
        long serverEnterpriseId = server.getEnterpriseId() == null
                ? McpConstants.PLATFORM_ENTERPRISE_ID
                : server.getEnterpriseId();
        if (serverEnterpriseId == McpConstants.PLATFORM_ENTERPRISE_ID) {
            return null;
        }
        if (humanEnterpriseId != serverEnterpriseId) {
            return "企业 MCP 仅可绑定同企业数字人: " + server.getName();
        }
        return null;
    }

    private static McpHumanBindingVo toBindingVo(McpHumanBinding binding, McpServerConfig server) {
        McpServerConfigVo base = McpServerConfigAssembler.toVo(server);
        McpHumanBindingVo vo = new McpHumanBindingVo();
        BeanUtils.copyProperties(base, vo);
        vo.setBindingId(binding.getId());
        vo.setHumanId(binding.getHumanId());
        vo.setMcpServerId(binding.getMcpServerId());
        return vo;
    }
}
