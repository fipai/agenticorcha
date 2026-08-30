package com.nxin.chatbot.digital.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 技能属性表
 * skill_property
 */
@EqualsAndHashCode(callSuper = true)
@Data
public class SkillPropertyVo extends SkillProperty implements Serializable {


   private List<String> frequentQuestionList;

    @Serial
    private static final long serialVersionUID = 2335998058898749723L;
}