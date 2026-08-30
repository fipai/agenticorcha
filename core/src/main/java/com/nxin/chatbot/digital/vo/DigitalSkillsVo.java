package com.nxin.chatbot.digital.vo;

import com.nxin.chatbot.digital.domain.DigitalSkills;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.io.Serial;
import java.io.Serializable;

/**
 * digital_skills
 * 数字人技能
 *
 * @author
 */
@EqualsAndHashCode(callSuper = true)
@Data
@ToString(callSuper = true)
public class DigitalSkillsVo extends DigitalSkills implements Serializable {


    /**
     * 技能类型
     */
    private String skillType;


    /**
     * 技能描述
     */
    private String summary;


    @Serial
    private static final long serialVersionUID = 1696989328000L;
}