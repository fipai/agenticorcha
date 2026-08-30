package com.nxin.chatbot.mcp.domain.param;

import com.nxin.common.entity.PageInfo;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.util.Map;

/**
 * MCP 服务创建/更新/查询参数。
 * <p>
 * 密钥字段（apiKey/token）仅写入凭据接口或创建时可选；列表/详情响应脱敏。
 */
@EqualsAndHashCode(callSuper = true)
@Data
public class McpServerConfigParam extends PageInfo {

    private Long id;
    /** 企业ID，0=平台；查询时返回本企业+平台 */
    private Long enterpriseId;
    private String name;
    private String alias;
    private String description;
    private Boolean enabled;
    private String transportType;
    private String url;
    /** 额外 HTTP headers */
    private Map<String, String> headers;
    private String authType;
    /** api_key 时的 header 名，默认 X-API-Key */
    private String apiKeyHeader;
    /** 创建时可带；更新主资源忽略，走 credentials */
    private String apiKey;
    private String token;
    private Integer timeout;
    private Integer retryCount;
    private Integer retryDelay;
    /** 名称模糊查询 */
    private String keyword;

    @Serial
    private static final long serialVersionUID = 1L;
}
