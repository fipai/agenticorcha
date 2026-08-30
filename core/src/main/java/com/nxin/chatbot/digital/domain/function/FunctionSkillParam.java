package com.nxin.chatbot.digital.domain.function;

import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * @Description: 功能技能参数
 * @Author: wenyongyuan
 * @Date: 2025/11/21
 **/
@EqualsAndHashCode(callSuper = true)
@Data
public class FunctionSkillParam extends FunctionSkill implements Serializable {

    @Serial
    private static final long serialVersionUID = 8506981005959833173L;

    /**
     * 功能id
     */
    private Long functionId;


    /**
     * 技能执行类型 1：顺序执行 2：并行执行
     */
    private Integer skillExecuteType;

    /**
     * 功能功能列表
     */
    private List<FunctionSkill> functionSkillList;


    /**
     * 技能类型
     */
    private List<Integer> skillTypeList;

}
