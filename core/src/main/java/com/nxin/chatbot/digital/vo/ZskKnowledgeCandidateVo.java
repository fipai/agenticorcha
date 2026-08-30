package com.nxin.chatbot.digital.vo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

@Data
public class ZskKnowledgeCandidateVo implements Serializable {

    private String businessId;
    private String name;
    private String type;
    private String visibility;
    private Integer knowledgeCount;
    private Integer chunkCount;
    private Boolean isOwner;
    private String memberRole;
    private Boolean alreadyImported;
    private Long localKnowledgeId;

    @Serial
    private static final long serialVersionUID = 1L;
}
