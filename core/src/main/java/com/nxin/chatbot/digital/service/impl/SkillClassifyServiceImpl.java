package com.nxin.chatbot.digital.service.impl;

import com.nxin.chatbot.digital.dao.SkillClassifyAttributeDao;
import com.nxin.chatbot.digital.domain.SkillDetailDTO;
import com.nxin.chatbot.digital.domain.SkillClassifyAttribute;
import com.nxin.chatbot.digital.domain.SkillDetail;
import com.nxin.chatbot.digital.service.SkillClassifyService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * @Description:
 * @Author: wenyongyuan
 * @Date: 2024/11/21
 **/
@Service
@Slf4j
public class SkillClassifyServiceImpl implements SkillClassifyService {


    @Resource
    private SkillClassifyAttributeDao skillClassifyAttributeDao;

    @Override
    public void assembleSkillClassify(List<SkillDetailDTO> list) {
        if (CollectionUtils.isEmpty(list)) {
            return;
        }
        List<Long> detailIdList = list.stream().map(SkillDetail::getId).toList();
        List<SkillClassifyAttribute> skillClassifyAttributes = skillClassifyAttributeDao.batchSelect(detailIdList);
        if (CollectionUtils.isEmpty(skillClassifyAttributes)) {
            log.warn("查询技能的分类属性为空！");
            return;
        }
        Map<Long, List<SkillClassifyAttribute>> firstLevelMap = skillClassifyAttributes.stream().filter(s -> s.getLevel() != null && s.getLevel() == 1)
                .collect(Collectors.groupingBy(SkillClassifyAttribute::getDetailId));
        Map<Long, List<SkillClassifyAttribute>> secondLevelMap = skillClassifyAttributes.stream().filter(s -> s.getLevel() != null && s.getLevel() == 2)
                .collect(Collectors.groupingBy(SkillClassifyAttribute::getDetailId));
        for (SkillDetail detail : list) {
            Long detailId = detail.getId();
            List<SkillClassifyAttribute> skillClassifyAttributes1 = firstLevelMap.get(detailId);
            if (!CollectionUtils.isEmpty(skillClassifyAttributes1)){
                detail.setFirstClassifyStr(String.join(",", skillClassifyAttributes1.stream().map(SkillClassifyAttribute::getClassifyName).toList()));
            }
            List<SkillClassifyAttribute> skillClassifyAttributes2 = secondLevelMap.get(detailId);
            if (!CollectionUtils.isEmpty(skillClassifyAttributes2)){
                detail.setSecondClassifyStr(String.join(",", skillClassifyAttributes2.stream().map(SkillClassifyAttribute::getClassifyName).toList()));
            }
        }
    }


    @Override
    public void  updateSkillClassify(SkillDetail skillDetail, Long boId){
        if (null == boId){
            throw new RuntimeException("boId 不能为空！");
        }
        Long id = skillDetail.getId();
        if (null == id){
            throw new RuntimeException("skillDetail id 不能为空！");
        }
        skillClassifyAttributeDao.deleteByDetailId(id);
        List<SkillClassifyAttribute> insertList = new ArrayList<>();
        String firstClassifyStr = skillDetail.getFirstClassifyStr();
        if (StringUtils.isNotBlank(firstClassifyStr)){
            String[] split = firstClassifyStr.replace("，",",").split(",");
            for (String s : split) {
                SkillClassifyAttribute skillClassifyAttribute = new SkillClassifyAttribute();
                skillClassifyAttribute.setClassifyName(s);
                skillClassifyAttribute.setLevel(1);
                skillClassifyAttribute.setCreateBy(boId);
                skillClassifyAttribute.setUpdateBy(boId);
                skillClassifyAttribute.setDetailId(id);
                insertList.add(skillClassifyAttribute);
            }
        }
        String secondClassifyStr = skillDetail.getSecondClassifyStr();
        if (StringUtils.isNotBlank(secondClassifyStr)){
            String[] split = secondClassifyStr.replace("，",",").split(",");
            for (String s : split) {
                SkillClassifyAttribute skillClassifyAttribute = new SkillClassifyAttribute();
                skillClassifyAttribute.setClassifyName(s);
                skillClassifyAttribute.setLevel(2);
                skillClassifyAttribute.setCreateBy(boId);
                skillClassifyAttribute.setUpdateBy(boId);
                skillClassifyAttribute.setDetailId(id);
                insertList.add(skillClassifyAttribute);
            }
        }
        if (CollectionUtils.isEmpty(insertList)){
            return;
        }
        skillClassifyAttributeDao.insertOfBatch(insertList);
    }

    @Override
    public int deleteByDetailId(Long detailId) {
      return  skillClassifyAttributeDao.deleteByDetailId(detailId);
    }

    @Override
    public List<SkillClassifyAttribute> selectByDetailId(Long detailId) {
        return skillClassifyAttributeDao.selectByDetailId(detailId);
    }

}
