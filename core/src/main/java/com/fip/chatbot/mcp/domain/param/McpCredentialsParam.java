package com.nxin.chatbot.mcp.domain.param;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * MCP 凭据更新（主资源 PUT 不带密钥）。
 */
@Data
public class McpCredentialsParam implements Serializable {

    private String apiKey;
    private String token;

    @Serial
    private static final long serialVersionUID = 1L;
}
