package com.nxin.chatbot.digital.service.impl.function;

import com.nxin.chatbot.digital.dao.FunctionRelationDao;
import com.nxin.chatbot.digital.domain.function.FunctionRelation;
import com.nxin.chatbot.digital.domain.param.FunctionRelationParam;
import com.nxin.chatbot.digital.service.function.FunctionRelationService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.ArrayList;
import java.util.List;

import static com.nxin.common.constants.Constants.HOMEPAGE_FUNCTION_RELATION_TYPE;

/**
 * @Description:
 * @Author: wenyongyuan
 * @Date: 2024/7/22
 **/
@Service
@Slf4j
public class FunctionRelationServiceImpl implements FunctionRelationService {


    @Resource
    private FunctionRelationDao functionRelationDao;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateHomepageFunctionRelation(FunctionRelationParam param, Long boId) {
        log.info("更新功能关系 param:[{}]", param);
        Long functionId = param.getFunctionId();
        if (null == functionId) {
            log.warn("功能id为空！");
            throw new RuntimeException("功能id为空！");
        }
        functionRelationDao.deleteByFunctionIdAndRelationType(functionId, HOMEPAGE_FUNCTION_RELATION_TYPE);
        List<Long> relationIdList = param.getRelationIdList();
        if (CollectionUtils.isEmpty(relationIdList)) {
            log.info("关联关系id列表为空！,functionId:[{}], relationType:[{}]", functionId, HOMEPAGE_FUNCTION_RELATION_TYPE);
            return;
        }
        List<FunctionRelation> addList = new ArrayList<>();
        for (Long relationId : relationIdList) {
            FunctionRelation functionRelation = new FunctionRelation();
            functionRelation.setFunctionId(functionId);
            functionRelation.setRelationId(relationId);
            functionRelation.setRelationType(HOMEPAGE_FUNCTION_RELATION_TYPE);
            functionRelation.setCreateBy(boId);
            functionRelation.setUpdateBy(boId);
            addList.add(functionRelation);
        }
        functionRelationDao.insertBatch(addList);
    }
}



