package com.nxin.chatbot.digital.service.impl;

import com.nxin.chatbot.digital.dao.SkillRelationDao;
import com.nxin.chatbot.digital.domain.SkillRelation;
import com.nxin.chatbot.digital.domain.param.SkillRelationParam;
import com.nxin.chatbot.digital.service.SkillRelationService;
import com.nxin.common.constants.Constants;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * @Description:
 * @Author: wenyongyuan
 * @Date: 2024/7/22
 **/
@Service
@Slf4j
public class SkillRelationServiceImpl implements SkillRelationService {


    @Resource
    private SkillRelationDao skillRelationDao;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateSkillHomepageFunctionRelation(SkillRelationParam param, Long boId) {
        log.info("更新技能关系 param:[{}]", param);
        Long skillId = param.getSkillId();
        if (null == skillId) {
            log.warn("技能id为空！");
            throw new RuntimeException("技能id为空！");
        }
        skillRelationDao.deleteBySkillIdAndRelationType(skillId, Constants.HOMEPAGE_FUNCTION_RELATION_TYPE);
        List<Long> relationIdList = param.getRelationIdList();
        if (CollectionUtils.isEmpty(relationIdList)) {
            log.info("关联关系id列表为空！,skillId:[{}], relationType:[{}]", skillId, Constants.HOMEPAGE_FUNCTION_RELATION_TYPE);
            return;
        }
        List<SkillRelation> addList = new ArrayList<>();
        for (Long relationId : relationIdList) {
            SkillRelation skillRelation = new SkillRelation();
            skillRelation.setSkillId(skillId);
            skillRelation.setRelationId(relationId);
            skillRelation.setRelationType(Constants.HOMEPAGE_FUNCTION_RELATION_TYPE);
            skillRelation.setCreateBy(boId);
            skillRelation.setUpdateBy(boId);
            addList.add(skillRelation);
        }
        skillRelationDao.insertBatch(addList);
    }
}

