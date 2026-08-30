package com.nxin.chatbot.llm.service;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.constants.RedisConstants;

import java.util.HashMap;

/**
 * 自定义回复模板数据管理
 */
public interface ModelDataService {

    /**
     * 变更回复模板数据
     *
     * @param model 模板数据
     */
    void addModelCache(JSONObject model);

    /**
     * 获取回复模板数据
     */
    JSONObject getModelCacheData();


    /**
     * 重置回复模板数据（从内容中心取）
     *
     * @param cmsIdStr
     */
    void resetModelCache(String cmsIdStr);


    /**
     * 获取内容中心内容
     *
     * @param cmsIdStr
     * @return
     */
    JSONObject getCmsInfo(String cmsIdStr);

    /**
     * 变更流式回复模板数据 2025-05-16
     *
     * @param model 模板数据
     */
    void addStreamModelCache(JSONObject model);

    /**
     * 获取问题集合 2025-05-16
     * @return 问题集合数据
     */
    HashMap<String,String> getStreamModelKeyCacheData();

    /**
     * 流式回复模板数据 2025-05-16
     *
     * @return 模板数据
     */
    JSONObject getStreamModelCacheData();
}
