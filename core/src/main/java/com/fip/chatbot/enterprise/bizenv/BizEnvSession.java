package com.nxin.chatbot.enterprise.bizenv;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 业务环境参数 Session（提一层于 tool-auth 的组织上下文定义）。
 * <p>字段：groupId/enterpriseId 必有；factoryId/systems 有则存；userId 由服务端补齐。
 */
@Data
public class BizEnvSession implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private String sid;
    /** 服务端从登录态写入，禁止客户端指定 */
    private String userId;
    private String enterpriseId;
    private String groupId;
    private String factoryId;
    private Integer systems;
    private String factoryKey;
    private long issuedAt;
    private long expireAt;

    @Data
    public static class TokenResponse {
        private String bizEnvToken;
        private long expireAt;
        private long expiresIn;
        private BizEnvSession context;
    }
}
