package com.nxin.chatbot.mcp.domain.param;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.Map;

/**
 * 调用已注册 MCP 的 tools/call。
 */
@Data
public class McpToolCallParam implements Serializable {

    /** 远端 tool 名 */
    private String name;
    /** 工具入参 */
    private Map<String, Object> arguments;

    @Serial
    private static final long serialVersionUID = 1L;
}
