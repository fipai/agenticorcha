package com.nxin.chatbot.digital.service.impl;

import com.alibaba.fastjson2.JSONArray;
import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.constants.RedisExpireConstants;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.digital.dao.DigitalHumanDao;
import com.nxin.chatbot.digital.dao.DigitalFunctionDao;
import com.nxin.chatbot.digital.dao.FunctionDetailDao;
import com.nxin.chatbot.digital.domain.*;
import com.nxin.chatbot.digital.domain.function.DigitalFunction;
import com.nxin.chatbot.digital.domain.function.FunctionDetail;
import com.nxin.chatbot.digital.service.CacheManageService;
import com.nxin.chatbot.digital.service.DigitalFunctionService;
import com.nxin.chatbot.digital.vo.DigitalFunctionVo;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

import java.util.*;
import java.util.concurrent.TimeUnit;

/**
 * 管理：数字人function
 *
 * @author slj
 * @date 2023/10/12 14:30
 **/
@Service
public class DigitalFunctionServiceImpl implements DigitalFunctionService {
    private static final Logger logger = LoggerFactory.getLogger(DigitalFunctionServiceImpl.class);
    @Resource
    private RedisCache redisCache;
    @Resource
    private DigitalFunctionDao digitalFunctionDao;
    @Resource
    private DigitalHumanDao digitalHumanDao;
    @Resource
    private FunctionDetailDao functionDetailDao;
    @Resource
    private CacheManageService cacheManageService;

    /**
     * 1.0 核心会话：function-api 元数据列表查询  同时缓存
     *
     * @param humanId 数字人id
     * @return 列表
     */
    @Override
    public JSONArray getFunctionApiMetaDataCacheListByHumanId(Long humanId) {
        //1 获取API元数据缓存数据
//        JSONArray res = redisCache.getCacheObject(getFunctionApiMetaDataCacheKey(humanId));
//        if (null != res) {
//            return res;
//        }
//        //2.1 获取功能列表
//        List<DigitalFunction> function = getFunctionCacheListByHumanId(humanId);
//        if (function.size() > 0) {
//            //2.2 获取元数据
////            String metabaseId = function.stream().map(bean -> bean.getStrategyId()).collect(Collectors.joining(Constants.SEPARATOR_COMMA));
////            JSONArray list = metabaseCategoryService.selectMetadata(metabaseId);
//            List<Long> detailList = function.stream().map(DigitalFunction::getDetailId).collect(Collectors.toList());
//            JSONArray list = selectDigitalFunctionDetail(detailList);
//            res = new JSONArray(list.size());
//            if (list.size() > 0) {
//                for (int i = 0; i < list.size(); i++) {
//                    res.add(list.getJSONObject(i).getJSONObject("json"));
//                }
//                //2.3 缓存API元数据
//                redisCache.setCacheObject(getFunctionApiMetaDataCacheKey(humanId), res);
//            }
//        }
        return new JSONArray();
    }

    /**
     * 1.1 核心会话：function-api列表查询
     *
     * @param humanId 数字人id
     * @return 列表
     */
    @Override
    public List<DigitalFunctionVo> getFunctionCacheListByHumanId(Long humanId) {
        String cacheKey = getFunctionApiCacheKey(humanId);
        List<DigitalFunctionVo> cached = redisCache.getCacheObject(cacheKey);
        if (cached != null) {
            return cached;
        }
        return getFunctionListByHumanId(humanId);
    }

    /**
     * 1.2 核心会话：function-api列表查询  同时缓存
     *
     * @param humanId 数字人id
     * @return 列表
     */
    @Override
    public List<DigitalFunctionVo> getFunctionListByHumanId(Long humanId) {
        List<DigitalFunctionVo> function = digitalFunctionDao.getFunctionListByHumanId(humanId);
        if (function == null) {
            function = List.of();
        }
        redisCache.setCacheObject(getFunctionApiCacheKey(humanId), function,
            RedisExpireConstants.DIGITAL_FUNCTION_API_CACHE_TTL_SECONDS, TimeUnit.SECONDS);
        return function;
    }




    /**
     * 删除function api 缓存
     *
     * @param humanId 数据人id
     * @return
     */
    @Override
    public void deleteFunctionApiCache(Long humanId) {
        cacheManageService.deleteFunctionApiCache(humanId);
    }


    @Override
    public SysResult<?> getHumanFunctionInfo(Long humanId) {
        return SysResult.success(digitalFunctionDao.getFunctionListByHumanId(humanId));
    }

    @Override
    public SysResult<?> addHumanFunction(DigitalFunction param) {
        Long humanId = param.getHumanId();
        DigitalHuman digitalHuman = digitalHumanDao.selectByPrimaryKey(humanId);
        if (null == digitalHuman) {
            logger.warn("数字人：【{}】不存在！", humanId);
            return SysResult.fail("数字人不存在！");
        }
        FunctionDetail functionDetail = functionDetailDao.selectByPrimaryKey(param.getId());
        if (null == functionDetail) {
            logger.warn("功能：【{}】不存在！", param.getId());
            return SysResult.fail("该功能不存在！");
        }
        String functionCode = functionDetail.getCode();
        DigitalFunction selectByHumanIdAndDetailId = digitalFunctionDao.selectByHumanIdAndFunctionCode(humanId, functionCode);
        if (null != selectByHumanIdAndDetailId){
            logger.warn("该功能：【{}】已绑定！", param);
            return SysResult.fail("该功能已绑定！");
        }
        DigitalFunction digitalFunction = new DigitalFunction();
        digitalFunction.setHumanId(humanId);
        digitalFunction.setFunctionCode(functionCode);
        digitalFunction.setCreateBy(param.getCreateBy());
        digitalFunction.setUpdateBy(param.getUpdateBy());
        digitalFunctionDao.insertSelective(digitalFunction);
        deleteFunctionApiCache(humanId);
        cacheManageService.deleteHumanCache(humanId);
        cacheManageService.deletePortalAIBrainSkillBriefByFunctionCategoryCache();
        return SysResult.success("添加成功！");
    }

    @Override
    public SysResult<?> deleteHumanFunction(DigitalFunction digitalFunction) {
        DigitalFunction selectResult = digitalFunctionDao.selectByHumanIdAndFunctionCode(digitalFunction.getHumanId(), digitalFunction.getFunctionCode());
        if (null == selectResult) {
            logger.warn("该功能不存在，digitalFunction：【{}】", digitalFunction);
            return SysResult.fail("该功能不存在！");
        }
        digitalFunctionDao.deleteByPrimaryKey(selectResult.getId());
        deleteFunctionApiCache(selectResult.getHumanId());
        cacheManageService.deleteHumanCache(digitalFunction.getHumanId());
        cacheManageService.deletePortalAIBrainSkillBriefByFunctionCategoryCache();
        return SysResult.success("删除成功！");
    }

    @Override
    public List<FunctionDetail> selectDigitalFunctionDetail(List<Long> idList) {
        logger.info("从数据库获取function detail, idList:【{}】", idList);
        List<FunctionDetail> functionDetails = functionDetailDao.selectBatchOfId(idList);
        if (CollectionUtils.isEmpty(functionDetails)) {
            return new ArrayList<>();
        }
        return functionDetails;
    }



    private String getFunctionApiCacheKey(Long humanId) {
        return RedisConstants.FUNCTION_API + humanId;
    }


    /**
     * 删除缓存
     */
    @Override
    public void deleteHumanFunctionCache() {
        // 数字人功能信息
        Collection<String> apiKeys = redisCache.keys(RedisConstants.FUNCTION_API + "*");
        if (!CollectionUtils.isEmpty(apiKeys)) {
            for (String apiKey : apiKeys) {
                redisCache.deleteObject(apiKey);
            }
        }
    }


}
