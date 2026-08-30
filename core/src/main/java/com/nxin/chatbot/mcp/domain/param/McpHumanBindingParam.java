package com.nxin.chatbot.mcp.domain.param;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 数字人 MCP 绑定参数。
 */
@Data
public class McpHumanBindingParam implements Serializable {

    private Long humanId;
    private Long mcpServerId;
    /** 批量绑定 */
    private List<Long> mcpServerIds;

    @Serial
    private static final long serialVersionUID = 1L;
}
