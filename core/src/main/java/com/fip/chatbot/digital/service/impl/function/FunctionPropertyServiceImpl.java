package com.nxin.chatbot.digital.service.impl.function;

import com.nxin.chatbot.digital.dao.FunctionPropertyDao;
import com.nxin.chatbot.digital.domain.function.FunctionProperty;
import com.nxin.chatbot.digital.domain.param.FunctionPropertyParam;
import com.nxin.chatbot.digital.event.FunctionChangedEventPublisher;
import com.nxin.chatbot.digital.dao.FunctionDetailDao;
import com.nxin.chatbot.digital.domain.function.FunctionDetail;
import com.nxin.chatbot.digital.service.function.FunctionPropertyService;
import com.nxin.chatbot.digital.service.function.FunctionPropertySkillMdService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Date;
import java.util.List;
import java.util.stream.Collectors;

/**
 * @Description: 功能属性
 * @Author: wenyongyuan
 * @Date: 2025/11/4
 **/
@Service
@Slf4j
public class FunctionPropertyServiceImpl implements FunctionPropertyService {

    @Resource
    private FunctionPropertyDao functionPropertyDao;

    @Resource
    private FunctionChangedEventPublisher functionChangedEventPublisher;

    @Resource
    private FunctionDetailDao functionDetailDao;

    @Resource
    private FunctionPropertySkillMdService functionPropertySkillMdService;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void ensureFunctionPropertyPlaceholder(Long functionId, Long boId) {
        if (functionId == null) {
            return;
        }
        if (functionPropertyDao.selectByFunctionId(functionId) != null) {
            return;
        }
        FunctionPropertyParam placeholder = new FunctionPropertyParam();
        placeholder.setSkillExecuteType(1);
        saveOrUpdateFunctionProperty(placeholder, boId, functionId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void saveOrUpdateFunctionProperty(FunctionPropertyParam param, Long boId, Long functionId) {
        List<String> questions = param.getFrequentQuestionList();
        if (!CollectionUtils.isEmpty(questions)) {
            param.setFrequentQuestions(questions.stream().filter(StringUtils::isNoneBlank).collect(Collectors.joining(";")));
        } else {
            param.setFrequentQuestions("");
        }
        if (param.getShowcaseBadgeText() != null) {
            param.setShowcaseBadgeText(param.getShowcaseBadgeText().trim());
        }
        FunctionProperty functionProperty = functionPropertyDao.selectByFunctionId(functionId);
        Date now = new Date();
        if (null == functionProperty) {
            log.info("functionProperty is null, 新增 functionId: {}", functionId);
            FunctionProperty insertParam = new FunctionProperty();
            BeanUtils.copyProperties(param, insertParam);
            insertParam.setFunctionId(functionId);
            insertParam.setUpdateBy(boId);
            insertParam.setUpdateTime(now);
            if (Boolean.TRUE.equals(insertParam.getIsRecommended())) {
                insertParam.setRecommendUpdateTime(now);
            }
            if (insertParam.getIsRecommended() == null) {
                insertParam.setIsRecommended(false);
            }
            functionPropertyDao.insertSelective(insertParam);
        } else {
            log.info("functionProperty is not null, 更新 functionId: {}", functionId);
            FunctionProperty updateParam = new FunctionProperty();
            BeanUtils.copyProperties(param, updateParam);
            updateParam.setId(functionProperty.getId());
            updateParam.setUpdateBy(boId);
            updateParam.setUpdateTime(now);
            boolean oldRecommended = Boolean.TRUE.equals(functionProperty.getIsRecommended());
            Boolean paramRec = param.getIsRecommended();
            if (paramRec != null) {
                boolean newRecommended = Boolean.TRUE.equals(paramRec);
                if (newRecommended != oldRecommended) {
                    updateParam.setRecommendUpdateTime(now);
                }
            }
            functionPropertyDao.updateByPrimaryKeySelective(updateParam);
        }
        if (param.getProcessDesc() != null) {
            FunctionDetail detail = functionDetailDao.selectByPrimaryKey(functionId);
            String code = detail != null ? detail.getCode() : null;
            Integer versionType = detail != null ? detail.getVersionType() : null;
            functionPropertySkillMdService.syncFromProcessDescIfStandard(
                functionId, versionType, param.getProcessDesc(), code);
        }
        functionChangedEventPublisher.publishChanged(functionId);
    }

    @Override
    public int deleteByFunctionId(Long functionId) {
        return functionPropertyDao.deleteByFunctionId(functionId);
    }

    @Override
    public FunctionPropertyParam selectPropertyParam(Long functionId) {
        FunctionPropertyParam result = new FunctionPropertyParam();
        FunctionProperty functionProperty = functionPropertyDao.selectByFunctionId(functionId);
        if (functionProperty != null) {
            BeanUtils.copyProperties(functionProperty, result);
        }
        return result;
    }
}
