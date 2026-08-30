package com.nxin.chatbot.digital.vo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 回填 skill_md_description 候选行。
 */
@Data
public class SkillMdDescriptionBackfillCandidateVo implements Serializable {

    private Long functionId;

    private String code;

    private Long propertyId;

    private String processDesc;

    private String skillMdDescription;

    @Serial
    private static final long serialVersionUID = 1L;
}
