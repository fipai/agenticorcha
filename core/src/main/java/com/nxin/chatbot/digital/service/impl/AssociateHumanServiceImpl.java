package com.nxin.chatbot.digital.service.impl;

import com.nxin.chatbot.digital.dao.AssociateHumanDao;
import com.nxin.chatbot.digital.dao.DigitalHumanDao;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.domain.function.AssociateHuman;
import com.nxin.chatbot.digital.service.AssociateHumanService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * @Description: 关联数字人
 * @Author: wenyongyuan
 * @Date: 2025/11/4
 **/
@Service
@Slf4j
public class AssociateHumanServiceImpl implements AssociateHumanService {

    /** {@link com.nxin.chatbot.digital.domain.function.AssociateHuman#getBusinessType()}：功能 */
    private static final int ASSOCIATE_HUMAN_BUSINESS_TYPE_FUNCTION = 1;

    @Resource
    private AssociateHumanDao associateHumanDao;
    @Resource
    private DigitalHumanDao digitalHumanDao;



    @Override
    @Transactional(rollbackFor = Exception.class)
     public void updateAssociateHuman(Long businessId, Integer businessType, List<Long> humanIdList, Long boId){
        if (CollectionUtils.isEmpty(humanIdList)) {
            log.warn("updateAssociateHuman, businessId: {}, businessType: {}, humanIdList is empty", businessId, businessType);
            throw new RuntimeException("humanIdList is empty");
        }
        // 0表示所有
        if (humanIdList.contains(0L)) {
            humanIdList = List.of(0L);
        } else {
            Map<Long, DigitalHuman> longDigitalHumanMap = digitalHumanDao.batchSelectHumanInfo(humanIdList);
            // 过滤出不存在的数字人id
            humanIdList = humanIdList.stream().filter(longDigitalHumanMap::containsKey).collect(Collectors.toList());
        }
        if (CollectionUtils.isEmpty(humanIdList)) {
            log.warn("updateAssociateHuman, businessId: {}, businessType: {}, humanIdList is empty", businessId, businessType);
            throw new RuntimeException("humanIdList is empty");
        }
        // 删除之前的关联数字人
        associateHumanDao.deleteByBusinessIdAndType(businessId, businessType);
        // 批量插入
        List<AssociateHuman> insertParamList = new ArrayList<>();
        for (Long humanId : humanIdList) {
            AssociateHuman associateHuman = new AssociateHuman();
            associateHuman.setBusinessId(businessId);
            associateHuman.setBusinessType(businessType);
            associateHuman.setHumanId(humanId);
            associateHuman.setUpdateBy(boId);
            insertParamList.add(associateHuman);
        }
        associateHumanDao.batchInsert(insertParamList);
    }

    @Override
    public int deleteByBusinessIdAndType(Long businessId, Integer businessType) {
        return associateHumanDao.deleteByBusinessIdAndType(businessId, businessType);
    }

    @Override
    public List<Long> listActiveFunctionIdsByHumanId(Long humanId) {
        if (humanId == null) {
            return List.of();
        }
        List<Long> ids = associateHumanDao.selectBusinessIdListByHumanIdAndType(
            humanId, ASSOCIATE_HUMAN_BUSINESS_TYPE_FUNCTION, true);
        if (CollectionUtils.isEmpty(ids)) {
            return List.of();
        }
        return ids.stream().filter(Objects::nonNull).distinct().toList();
    }
}
