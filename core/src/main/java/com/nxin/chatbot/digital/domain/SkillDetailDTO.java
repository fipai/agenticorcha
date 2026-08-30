package com.nxin.chatbot.digital.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.io.Serial;
import java.io.Serializable;

/**
 * skill_detail
 *
 * @author
 */
@EqualsAndHashCode(callSuper = true)
@Data
@ToString(callSuper = true)
public class SkillDetailDTO extends SkillDetail implements Serializable {
    private String scriptId;

    private Integer executionType;

    private String sqlContent;

    private String difyToken;

    @Serial
    private static final long serialVersionUID = 1702015756000L;
}