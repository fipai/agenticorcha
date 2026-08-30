package com.nxin.chatbot.digital.vo;

import com.nxin.chatbot.digital.domain.function.FunctionSkill;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.io.Serial;
import java.io.Serializable;

/**
 * function_skills_info
 * 数字人技能
 *
 * @author
 */
@EqualsAndHashCode(callSuper = true)
@Data
@ToString(callSuper = true)
public class FunctionSkillsVo extends FunctionSkill implements Serializable {


    /**
     * 技能类型
     */
    private String skillType;


    /**
     * 技能描述
     */
    private String summary;

    /**
     * 名称
     */
    private String name;


    /**
     * 描述
     */
    private String description;



    @Serial
    private static final long serialVersionUID = 1696989328000L;
}