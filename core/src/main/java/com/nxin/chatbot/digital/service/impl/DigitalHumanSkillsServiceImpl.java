package com.nxin.chatbot.digital.service.impl;

import com.alibaba.fastjson2.JSONArray;
import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.digital.dao.*;
import com.nxin.chatbot.digital.domain.*;
import com.nxin.chatbot.digital.service.*;
import com.nxin.common.entity.SysResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Lazy;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

import jakarta.annotation.Resource;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * 管理：数字人skills
 *
 * @author slj
 * @date 2023/10/12 14:30
 **/
@Service
public class DigitalHumanSkillsServiceImpl implements DigitalHumanSkillsService {

    private static final Logger logger = LoggerFactory.getLogger(DigitalHumanSkillsServiceImpl.class);

    @Resource
    private RedisCache redisCache;
    @Resource(name = "metabaseCategoryServiceImpl")
    private MetabaseCategoryService<MetabaseSkillsParam> metabaseCategoryService;
    @Resource
    private DigitalSkillsDao digitalSkillsDao;
    @Resource
    private DigitalHumanDao digitalHumanDao;
    @Resource
    private SkillDetailDao skillDetailDao;
    @Lazy
    @Resource
    private SkillDetailService skillDetailService;
    @Resource
    private DigitalExpertMindsetService digitalExpertMindsetService;

    /**
     * 1.0 核心会话：skills-api 元数据列表查询  同时缓存
     *
     * @param humanId 数字人id
     * @return 列表
     */
    @Override
    public JSONArray getSkillsApiMetaDataCacheListByHumanId(Long humanId) {
        //1 获取API元数据缓存数据
        JSONArray res = redisCache.getCacheObject(getSkillsApiMetaDataCacheKey(humanId));
        if (null != res) {
            return res;
        }
        //2.1 获取功能列表
        List<DigitalSkills> skills = getSkillsListByHumanId(humanId);
        if (!skills.isEmpty()) {
            //2.2 获取元数据
//            String metabaseId = skills.stream().map(bean -> bean.getStrategyId()).collect(Collectors.joining(Constants.SEPARATOR_COMMA));
//            JSONArray list = metabaseCategoryService.selectMetadata(metabaseId);
            List<Long> detailList = skills.stream().map(DigitalSkills::getDetailId).collect(Collectors.toList());
            JSONArray list = skillDetailService.getSkillDetailMetaByIdList(detailList);
            res = new JSONArray(list.size());
            if (!list.isEmpty()) {
                for (int i = 0; i < list.size(); i++) {
                    res.add(list.getJSONObject(i).getJSONObject("json"));
                }
                //2.3 缓存API元数据
                redisCache.setCacheObject(getSkillsApiMetaDataCacheKey(humanId), res);
            }
        }
        return res;
    }

    @Override
    public JSONArray getHumanAllSkillMetaDataCache(Long humanId) {
        //1 获取API元数据缓存数据
        String cacheKey = getSkillsApiMetaDataCacheKeyV2(humanId);
        JSONArray res = redisCache.getCacheObject(cacheKey);
        if (null != res) {
            return res;
        }
        res = new JSONArray();
        // 2.1 获取功能列表
        List<DigitalSkills> skills = getSkillsListByHumanId(humanId);
        if (!skills.isEmpty()) {
            List<Long> detailList = skills.stream().map(DigitalSkills::getDetailId).collect(Collectors.toList());
            JSONArray list = skillDetailService.getSkillDetailMetaByIdList(detailList);
            res = new JSONArray(list.size());
            if (!list.isEmpty()) {
                for (int i = 0; i < list.size(); i++) {
                    res.add(list.getJSONObject(i).getJSONObject("json"));
                }
            }
        }
        //2.2 获取专家分析列表
        JSONArray workflowDetailListByHumanId = digitalExpertMindsetService.getWorkflowDetailListByHumanId(humanId);
        if (workflowDetailListByHumanId != null && !workflowDetailListByHumanId.isEmpty()) {
            res.addAll(workflowDetailListByHumanId);
        }
        redisCache.setCacheObject(cacheKey, res, 15L, TimeUnit.DAYS);
        return res;
    }


    /**
     * 1.2 核心会话：skills-api列表查询  同时缓存
     *
     * @param humanId 数字人id
     * @return 列表
     */
    @Override
    public List<DigitalSkills> getSkillsListByHumanId(Long humanId) {
        return digitalSkillsDao.getSkillsListByHumanId(humanId, Collections.emptyList());
    }



    /**
     * 删除skills api 缓存
     *
     * @param humanIdList 数字人人id列表
     * @return
     */
    @Override
    @Async
    public void deleteSkillsApiCache(List<Long> humanIdList) {
        logger.info("【删除数字人skills-api缓存】humanIdList = {}", humanIdList);
        for (Long humanId : humanIdList) {
            redisCache.deleteObject(getSkillsApiMetaDataCacheKey(humanId));
            redisCache.deleteObject(getSkillsApiMetaDataCacheKeyV2(humanId));
        }
    }

    @Override
    public int insertOrUpdateHumanSkills(long humanId, long boId, List<DigitalSkills> list) {
        int num = 0;
        digitalSkillsDao.deleteByHumanId(humanId);
        if (!CollectionUtils.isEmpty(list)) {
            for (DigitalSkills digitalSkills : list) {
                digitalSkills.setCreateBy(boId);
                digitalSkills.setUpdateBy(boId);
                digitalSkills.setHumanId(humanId);
            }
            num = digitalSkillsDao.selectiveBatchInsert(list);
        }
        deleteSkillsApiCache(Collections.singletonList(humanId));
        return num;
    }

    @Override
    public SysResult<?> getMetabaseSkillsPageList(MetabaseSkillsParam digitalSkills) {
        return SysResult.success(metabaseCategoryService.selectPageList(digitalSkills));
    }

    @Override
    public SysResult<?> getHumanSkillInfo(Long humanId, List<Integer> skillTypeList) {
        return SysResult.success(digitalSkillsDao.getSkillsListByHumanId(humanId, skillTypeList));
    }

    @Override
    public SysResult<?> addHumanSkill(MetabaseSkillsParam param) {
        Long humanId = param.getHumanId();
        DigitalHuman digitalHuman = digitalHumanDao.selectByPrimaryKey(humanId);
        if (null == digitalHuman) {
            logger.warn("数字人：【{}】不存在！", humanId);
            return SysResult.fail("数字人不存在！");
        }
        SkillDetail skillDetail = skillDetailDao.selectByPrimaryKey(param.getId());
        if (null == skillDetail) {
            logger.warn("技能：【{}】不存在！", param.getId());
            return SysResult.fail("该技能不存在！");
        }
        Long id = skillDetail.getId();
        DigitalSkills selectByHumanIdAndDetailId = digitalSkillsDao.selectByHumanIdAndDetailId(humanId, id);
        if (null != selectByHumanIdAndDetailId) {
            logger.warn("该技能：【{}】已绑定！", param);
            return SysResult.fail("该技能已绑定！");
        }
        DigitalSkills digitalSkills = new DigitalSkills();
        digitalSkills.setHumanId(humanId);
        digitalSkills.setType(skillDetail.getType());
        digitalSkills.setDetailId(id);
        digitalSkills.setStrategyId(skillDetail.getStrategyId());
        digitalSkills.setStrategyContent(skillDetail.getStrategyContent());
        digitalSkills.setName(skillDetail.getName());
        digitalSkills.setDescription(skillDetail.getDescription());
        digitalSkills.setCreateBy(param.getCreateBy());
        digitalSkills.setUpdateBy(param.getUpdateBy());
        digitalSkillsDao.insertSelective(digitalSkills);
        deleteSkillsApiCache(Collections.singletonList(humanId));
        return SysResult.success("添加成功！");
    }

    @Override
    public SysResult<?> deleteHumanSkill(MetabaseSkillsParam digitalSkills) {
        DigitalSkills selectResult = digitalSkillsDao.selectByHumanIdAndDetailId(digitalSkills.getHumanId(), digitalSkills.getDetailId());
        if (null == selectResult) {
            logger.warn("该技能不存在，digitalSkills：【{}】", digitalSkills);
            return SysResult.fail("该技能不存在！");
        }
        digitalSkillsDao.deleteByPrimaryKey(selectResult.getId());
        deleteSkillsApiCache(Collections.singletonList(selectResult.getHumanId()));
        return SysResult.success("删除成功！");

    }

    private String getSkillsApiMetaDataCacheKey(Long humanId) {
        return RedisConstants.SKILLS_API_META + humanId;
    }

    private String getSkillsApiMetaDataCacheKeyV2(Long humanId) {
        return RedisConstants.SKILLS_API_META_V2 + humanId;
    }




    /**
     * 删除缓存
     */
    @Override
    public void deleteHumanSkillCache() {
        // 数字人技能信息
        Collection<String> apiKeys = redisCache.keys(RedisConstants.SKILLS_API + "*");
        if (!CollectionUtils.isEmpty(apiKeys)) {
            for (String apiKey : apiKeys) {
                redisCache.deleteObject(apiKey);
            }
        }
        // 数字人技能元数据信息
        Collection<String> metaKeysV1 = redisCache.keys(RedisConstants.SKILLS_API_META + "*");
        if (!CollectionUtils.isEmpty(metaKeysV1)) {
            for (String metaKey : metaKeysV1) {
                redisCache.deleteObject(metaKey);
            }
        }
        // 数字人技能元数据信息
        Collection<String> metaKeys = redisCache.keys(RedisConstants.SKILLS_API_META_V2 + "*");
        if (!CollectionUtils.isEmpty(metaKeys)) {
            for (String metaKey : metaKeys) {
                redisCache.deleteObject(metaKey);
            }
        }
    }


}
