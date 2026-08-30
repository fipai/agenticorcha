package com.nxin.chatbot.digital.domain.param;

import com.nxin.chatbot.digital.domain.SkillRelation;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.util.List;

/**
 * @Description: skill relation 请求参数
 * 技能关系
 */
@EqualsAndHashCode(callSuper = true)
@Data
@ToString(callSuper = true)
public class SkillRelationParam extends SkillRelation {

    private List<Long> relationIdList;

}

