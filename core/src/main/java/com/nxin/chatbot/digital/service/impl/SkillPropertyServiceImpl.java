package com.nxin.chatbot.digital.service.impl;

import com.nxin.chatbot.digital.dao.SkillPropertyDao;
import com.nxin.chatbot.digital.domain.SkillProperty;
import com.nxin.chatbot.digital.service.SkillPropertyService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * @Description: 技能属性
 * @Author: wenyongyuan
 * @Date: 2025/11/11
 **/
@Service
@Slf4j
public class SkillPropertyServiceImpl implements SkillPropertyService {

    @Resource
    private SkillPropertyDao skillPropertyDao;


    @Override
    @Transactional(rollbackFor = Exception.class)
    public void insertOrUpdateProperty(SkillProperty skillProperty, Long boId) {
        skillProperty.setUpdateBy(boId);
        Long skillId = skillProperty.getSkillId();
        SkillProperty property = skillPropertyDao.selectBySkillId(skillId);
        if (property == null) {
            skillPropertyDao.insertSelective(skillProperty);
        } else {
            skillPropertyDao.updateByPrimaryKeySelective(skillProperty);
        }
    }
}
