package com.nxin.chatbot.llm.openclaw.domain;

import lombok.Data;

import java.io.Serializable;
import java.util.Date;

@Data
public class UserOpenClawBinding implements Serializable {
    private Long id;
    private Integer systemId;
    private Long userId;
    private String baseUrl;
    private String apiKeyEnc;
    private String apiKeyDigest;
    private Integer k8sState;
    private Date lastTime;
    private Integer status;
    private Date createTime;
    private Date updateTime;
}

