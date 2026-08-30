package com.nxin.chatbot.mcp.service;

import com.nxin.chatbot.mcp.domain.param.McpToolCallParam;
import com.nxin.common.entity.SysResult;

public interface McpInvokeService {

    /** 对已注册 MCP 执行 initialize + tools/list */
    SysResult<?> listTools(Long mcpServerId);

    /** 按企业+名称查找已注册 MCP 并 tools/list（name 为英文稳定标识） */
    SysResult<?> listToolsByName(Long enterpriseId, String name);

    /** 按企业+别名查找（别名非唯一，仅兼容；优先用 listToolsByName） */
    SysResult<?> listToolsByAlias(Long enterpriseId, String alias);

    /** 测试连接（tools/list 包装为 success/message/tools） */
    SysResult<?> testConnection(Long mcpServerId);

    /** tools/call */
    SysResult<?> callTool(Long mcpServerId, McpToolCallParam param);

    /** 按企业+名称 tools/call */
    SysResult<?> callToolByName(Long enterpriseId, String name, McpToolCallParam param);

    /** 按企业+别名 tools/call（兼容） */
    SysResult<?> callToolByAlias(Long enterpriseId, String alias, McpToolCallParam param);
}
