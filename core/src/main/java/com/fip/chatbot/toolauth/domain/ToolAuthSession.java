package com.nxin.chatbot.toolauth.domain;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.Set;

@Data
public class ToolAuthSession implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private String sid;
    private String userId;
    private String enterpriseId;
    private String groupId;
    private Integer systems;
    private String factoryId;
    private String factoryKey;
    private Long humanId;
    private String humanCode;
    private String accountId;
    private String conversationId;
    private Set<String> allowedToolCodes;
    private long issuedAt;
    private long expireAt;
    private String actor;

    @Data
    public static class TokenResponse {
        private String toolToken;
        private long expireAt;
        private long expiresIn;
        private ToolAuthSession context;
    }
}
