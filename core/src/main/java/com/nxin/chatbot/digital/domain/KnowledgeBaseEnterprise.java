package com.nxin.chatbot.digital.domain;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;

/**
 * knowledge_base_enterprise — 知识库与企业多对多归属
 */
@Data
public class KnowledgeBaseEnterprise implements Serializable {

    private Long id;
    private Long knowledgeId;
    /** 企业ID，0=平台共享 */
    private Long enterpriseId;
    /** 企业全名快照（绑定当时），供管理端复查回显 */
    private String enterpriseName;
    private Boolean status;
    private Date createTime;
    private Date updateTime;

    @Serial
    private static final long serialVersionUID = 1L;
}
