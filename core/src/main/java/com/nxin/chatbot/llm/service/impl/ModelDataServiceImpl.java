package com.nxin.chatbot.llm.service.impl;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.elasticsearch.ElasticSearchUtil;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.common.utils.CmsUtils;
import com.nxin.chatbot.llm.service.ModelDataService;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import jakarta.annotation.Resource;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * 自定义模板数据管理
 *
 * @author slj
 * @date 2023/10/14 16:11
 **/
@Service
public class ModelDataServiceImpl implements ModelDataService {
    private static final Logger logger = LoggerFactory.getLogger(ModelDataServiceImpl.class);

    public static JSONObject MODEL = ElasticSearchUtil.getInstance().GetRequestFormats("json/ModelFor20231020.json");
    @Resource
    private RedisCache redisCache;

    /**
     * 变更回复模板数据
     *
     * @param model 模板数据
     */
    @Override
    public void addModelCache(JSONObject model) {
        if (null != model) {
            redisCache.setCacheObject(RedisConstants.QA_MODEL_20231020, model, 180, TimeUnit.DAYS);
            logger.info("【回复模板缓存】变更成功！");
        }
    }

    @Override
    public JSONObject getModelCacheData() {
        JSONObject res = redisCache.getCacheObject(RedisConstants.QA_MODEL_20231020);
        if (null == res) {
            return MODEL;
        }
        return res;
    }

    @Override
    public void resetModelCache(String cmsIdStr) {
        if (StringUtils.isBlank(cmsIdStr)) {
            throw new RuntimeException("关联内容中心文章id为空！");
        }
        String[] idArr = cmsIdStr.split(",");
        JSONObject contentFromCms = getContentFromCms(idArr);
        if (contentFromCms.isEmpty()) {
            logger.warn("查询的结果为空,【{}】", contentFromCms);
            throw new RuntimeException("查询结果为空！");
        }
        redisCache.setCacheObject(RedisConstants.QA_MODEL_20231020, contentFromCms);
        logger.info("==========设置成功 cmsIdStr:【{}】 =======", cmsIdStr);
    }

    @Override
    public JSONObject getCmsInfo(String cmsIdStr) {
        return getContentFromCms(cmsIdStr.split(","));
    }

    private JSONObject getContentFromCms(String[] idArr) {
        JSONObject resultObj = new JSONObject();
        List<CompletableFuture<JSONObject>> cmsContentList = new ArrayList<>();
        String url = "https://open.t.nxin.com/api/nxin.information.content.get/1.0";
        for (String id : idArr) {
            CompletableFuture<JSONObject> future = CompletableFuture.supplyAsync(() -> CmsUtils.getInfoByPostId(url, id));
            cmsContentList.add(future);
        }
        Void join = CompletableFuture.allOf(cmsContentList.toArray(new CompletableFuture[0])).join();
        for (CompletableFuture<JSONObject> future : cmsContentList) {
            JSONObject itemObj = null;
            try {
                itemObj = future.get(10, TimeUnit.SECONDS);
            } catch (Exception e) {
                logger.error("发生异常", e);
                continue;
            }
            JSONObject data = itemObj.getJSONObject("data");
            if (null == data) {
                continue;
            }
            String title = data.getString("title");
            String content = data.getString("content");
            if (StringUtils.isBlank(title) || StringUtils.isBlank(content)) {
                logger.info("title:【{}】或者content：【{}】为空", title, content);
                continue;
            }
            content = content.replace("\n ", "").replace("\n", "");
            resultObj.put(title, content);
        }
        logger.info("获取的结果是=====================：【{}】", resultObj);
        return resultObj;
    }

    /**
     * 变更回复模板数据 2025-05-16
     * 新增流式回复模板数据
     *
     * @param model 模板数据
     */
    @Override
    public void addStreamModelCache(JSONObject model) {
        if (null != model) {
            redisCache.setCacheObject(RedisConstants.QA_MODEL_20250516, model, 180, TimeUnit.DAYS);
            HashMap<String,String> keyMap = new HashMap();
            model.forEach((key, value) -> {
                keyMap.put(key,"1");
            });
            redisCache.setCacheObject(RedisConstants.QA_MODEL_20250516_KEY, keyMap, 180, TimeUnit.DAYS);
            logger.info("【流式回复模板缓存】变更成功！");
        }
    }
    /**
     * 流式回复模板数据 2025-05-16
     * @return 模板数据
     */
    @Override
    public HashMap<String,String> getStreamModelKeyCacheData() {
        HashMap<String,String> keyMap = redisCache.getCacheObject(RedisConstants.QA_MODEL_20250516_KEY);
        if (null == keyMap) {
            return new HashMap<>();
        }
        return keyMap;
    }

    /**
     * 流式回复模板数据 2025-05-16
     * @return 模板数据
     */
    @Override
    public JSONObject getStreamModelCacheData() {
        JSONObject res = redisCache.getCacheObject(RedisConstants.QA_MODEL_20250516);
        if (null == res) {
            return new JSONObject();
        }
        return res;
    }
}
