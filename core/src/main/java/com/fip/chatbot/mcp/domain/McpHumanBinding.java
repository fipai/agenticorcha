package com.nxin.chatbot.mcp.domain;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;

/**
 * mcp_human_binding — 数字人 ↔ MCP
 */
@Data
public class McpHumanBinding implements Serializable {

    private Long id;
    private Long humanId;
    private Long mcpServerId;
    /** 绑定落库时 MCP 归属企业（0=平台） */
    private Long enterpriseId;
    private Boolean status;
    private Long createBy;
    private Date createTime;
    private Long updateBy;
    private Date updateTime;

    @Serial
    private static final long serialVersionUID = 1L;
}
