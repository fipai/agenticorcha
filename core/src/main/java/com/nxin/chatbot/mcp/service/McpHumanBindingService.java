package com.nxin.chatbot.mcp.service;

import com.alibaba.fastjson2.JSONArray;
import com.nxin.chatbot.mcp.domain.param.McpHumanBindingParam;
import com.nxin.common.entity.SysResult;

public interface McpHumanBindingService {

    SysResult<?> listByHumanId(Long humanId);

    SysResult<?> bind(Long operatorId, McpHumanBindingParam param);

    SysResult<?> unbind(Long operatorId, Long humanId, Long mcpServerId);

    /** 数字人可选 MCP 目录：本企业 + 平台（enabled） */
    SysResult<?> listAvailableForHuman(Long humanId);

    /**
     * 数字人已绑定且启用的 MCP 运行时配置（含凭据），供 ZXH2 等通道下发 {@code mcp_services}。
     */
    JSONArray listEnabledRuntimeConfigsByHumanId(Long humanId);
}
