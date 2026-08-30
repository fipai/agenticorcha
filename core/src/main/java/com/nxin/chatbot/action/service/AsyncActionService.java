package com.nxin.chatbot.action.service;

import com.alibaba.fastjson2.JSONObject;

/**
 * 异步任务服务接口
 * 
 * @author slj
 * @date 2025-12-16
 */
public interface AsyncActionService {
    
    /**
     * 执行巡检任务（异步）
     * 
     * @param params 任务参数
     */
    void executeInspectionTask(JSONObject params);
    
    /**
     * 执行数据处理任务（异步）
     * 
     * @param params 任务参数
     */
    void executeDataProcessingTask(JSONObject params);
}

