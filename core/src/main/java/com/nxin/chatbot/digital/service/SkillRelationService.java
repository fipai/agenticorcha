package com.nxin.chatbot.digital.service;

import com.nxin.chatbot.digital.domain.param.SkillRelationParam;

/**
 * @Description: 技能关联关系
 * @Author: wenyongyuan
 * @Date: 2024/7/22
 **/
public interface SkillRelationService {


    /**
     * 更新关联关系
     * @param param
     * @param boId
     */
    void  updateSkillHomepageFunctionRelation(SkillRelationParam param, Long boId);
}

