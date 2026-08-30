package com.nxin.chatbot.mcp.domain;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;

/**
 * mcp_server_config — 企业/平台 MCP 服务注册
 */
@Data
public class McpServerConfig implements Serializable {

    private Long id;
    /** 企业ID，0=平台共享 */
    private Long enterpriseId;
    /** 英文稳定标识（工具名前缀），企业内唯一，创建后不可改 */
    private String name;
    /** 展示别名，不限字符集，可改 */
    private String alias;
    private String description;
    /** 1启用 0禁用 */
    private Boolean enabled;
    /** sse / http-streamable */
    private String transportType;
    private String url;
    private String headersJson;
    /** none / api_key / bearer */
    private String authType;
    private String authConfigJson;
    private String advancedConfigJson;
    /** 1正常 0删除 */
    private Boolean status;
    private Long createBy;
    private Date createTime;
    private Long updateBy;
    private Date updateTime;

    @Serial
    private static final long serialVersionUID = 1L;
}
