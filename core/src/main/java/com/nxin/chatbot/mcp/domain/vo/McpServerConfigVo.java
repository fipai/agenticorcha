package com.nxin.chatbot.mcp.domain.vo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;
import java.util.Map;

/**
 * MCP 服务对外 VO（密钥脱敏）。
 */
@Data
public class McpServerConfigVo implements Serializable {

    private Long id;
    private Long enterpriseId;
    private String name;
    private String alias;
    private String description;
    private Boolean enabled;
    private String transportType;
    private String url;
    private Map<String, String> headers;
    private String authType;
    private String apiKeyHeader;
    /** 是否已配置 api_key */
    private Boolean apiKeyConfigured;
    /** 是否已配置 bearer token */
    private Boolean tokenConfigured;
    private Integer timeout;
    private Integer retryCount;
    private Integer retryDelay;
    private Date createTime;
    private Date updateTime;

    @Serial
    private static final long serialVersionUID = 1L;
}
