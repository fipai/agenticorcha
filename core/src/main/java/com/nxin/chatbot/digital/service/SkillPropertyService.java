package com.nxin.chatbot.digital.service;

import com.nxin.chatbot.digital.domain.SkillProperty;

public interface SkillPropertyService {

    /**
     * 插入或更新技能属性
     * @param skillProperty
     */
    void insertOrUpdateProperty(SkillProperty skillProperty, Long boId);
}
