package com.nxin.chatbot.mcp.domain.vo;

import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * 数字人已绑定 MCP（含服务摘要）。
 */
@EqualsAndHashCode(callSuper = true)
@Data
public class McpHumanBindingVo extends McpServerConfigVo {

    private Long bindingId;
    private Long humanId;
    private Long mcpServerId;

    @Serial
    private static final long serialVersionUID = 1L;
}
