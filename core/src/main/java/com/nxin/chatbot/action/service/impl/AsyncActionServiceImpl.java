package com.nxin.chatbot.action.service.impl;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.action.service.AsyncActionService;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.llm.domain.LLMCallback;
import com.nxin.chatbot.llm.enums.CallbackType;
import com.nxin.common.utils.OkHttpClientManager;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

/**
 * 异步任务服务实现类
 * 
 * @author slj
 * @date 2025-12-16
 */
@Slf4j
@Service
public class AsyncActionServiceImpl implements AsyncActionService {

    /**
     * 执行巡检任务（异步）
     */
    @Async("asyncServiceExecutor")
    @Override
    public void executeInspectionTask(JSONObject params) {
        try {
            // 从params中提取参数
            String feedbackId = params.getString("feedback_id");
            String replyId = params.getString("reply_id");
            String callbackApi = params.getString("callback_api");
            String taskCode = params.getString("code");
            Integer buildingCount = params.getInteger("buildingCount");
            Integer delaySeconds = params.getInteger("delaySeconds");
            
            // 任务信息
            long createTime = System.currentTimeMillis();
            String taskTitle = "巡检任务";
            
            log.info("[模拟巡检任务] 开始执行，feedbackId={}, callbackApi={}, buildingCount={}, taskCode={}",
                    feedbackId, callbackApi, buildingCount, taskCode);
            
            // 模拟巡检多个栋舍
            for (int i = 1; i <= buildingCount; i++) {
                try {
                    // 模拟巡检延迟
                    Thread.sleep(delaySeconds * 1000L);
                    
                    long currentTime = System.currentTimeMillis();
                    String inspectionResult = String.format("2025-12-19 14:%02d-2025-12-19 16:%02d 巡检栋舍%d 发现：温度正常、湿度正常、通风良好、饲料充足", 
                            (14 + i), (16 + i), i);
                    
                    // 内部组织异步任务数据结构
                    JSONArray asyncTaskList = buildAsyncTaskList(taskCode, replyId, taskTitle, createTime, currentTime, 
                            (i == buildingCount) ? 2 : 1, inspectionResult);
                    
                    // 构建回调对象
                    LLMCallback llmCallback = new LLMCallback();
                    llmCallback.setFeedback_id(feedbackId);
                    llmCallback.setId(replyId);
                    llmCallback.setType(CallbackType.ASYNC_REPLY.getCode());
                    llmCallback.setContent("async-reply");
                    llmCallback.setAsyncTask(asyncTaskList);
                    
                    // 发送异步回调
                    if (StringUtils.isNotEmpty(callbackApi)) {
                        OkHttpClientManager.postRequest(callbackApi, JSONObject.toJSONString(llmCallback), null, 5000);
                        log.info("[模拟巡检任务] 栋舍{}巡检完成，进度：{}/{}", i, i, buildingCount);
                    } else {
                        log.warn("[模拟巡检任务] callbackApi为空，无法发送回调，栋舍{}巡检完成", i);
                    }
                    
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    log.error("[模拟巡检任务] 任务被中断", e);
                    // 发送失败回调
                    sendFailedCallback(callbackApi, feedbackId, replyId, taskCode, createTime, "巡检任务被中断");
                    return;
                } catch (Exception e) {
                    log.error("[模拟巡检任务] 栋舍{}巡检异常", i, e);
                    // 发送失败回调
                    sendFailedCallback(callbackApi, feedbackId, replyId, taskCode, createTime, "巡检任务执行异常：" + e.getMessage());
                    return;
                }
            }
            
            log.info("[模拟巡检任务] 全部完成，共巡检{}栋舍", buildingCount);
            
        } catch (Exception e) {
            log.error("[模拟巡检任务] 执行异常", e);
        }
    }

    /**
     * 执行数据处理任务（异步）
     */
    @Async("asyncServiceExecutor")
    @Override
    public void executeDataProcessingTask(JSONObject params) {
        try {
            // 从params中提取参数
            String feedbackId = params.getString("feedback_id");
            String replyId = params.getString("reply_id");
            String callbackApi = params.getString("callback_api");
            String taskCode = params.getString("code");
            Integer dataSize = params.getInteger("dataSize");
            Integer batchSize = params.getInteger("batchSize");
            Integer delaySeconds = params.getInteger("delaySeconds");
            
            // 任务信息
            long createTime = System.currentTimeMillis();
            String taskTitle = "数据处理任务";
            
            log.info("[模拟数据处理任务] 开始执行，feedbackId={}, callbackApi={}, dataSize={}, batchSize={}, taskCode={}", 
                    feedbackId, callbackApi, dataSize, batchSize, taskCode);
            
            int totalBatches = (int) Math.ceil((double) dataSize / batchSize);
            
            // 模拟分批处理数据
            for (int batchIndex = 1; batchIndex <= totalBatches; batchIndex++) {
                try {
                    // 模拟处理延迟
                    Thread.sleep(5 * 1000L);
                    
                    long currentTime = System.currentTimeMillis();
                    int startIndex = (batchIndex - 1) * batchSize + 1;
                    int endIndex = Math.min(batchIndex * batchSize, dataSize);
                    int processedCount = endIndex - startIndex + 1;
                    int totalProcessed = endIndex;
                    
                    // 构建处理结果描述
                    String processResult = String.format("批次%d/%d处理完成：处理数据%d-%d条，共%d条。数据清洗完成、去重完成、格式转换完成、统计分析完成。累计处理进度：%d/%d (%.1f%%)",
                            batchIndex, totalBatches, startIndex, endIndex, processedCount, 
                            totalProcessed, dataSize, (totalProcessed * 100.0 / dataSize));
                    
                    // 内部组织异步任务数据结构
                    JSONArray asyncTaskList = buildAsyncTaskList(taskCode, replyId, taskTitle, createTime, currentTime, 
                            (batchIndex == totalBatches) ? 2 : 1, processResult);
                    
                    // 构建回调对象
                    LLMCallback llmCallback = new LLMCallback();
                    llmCallback.setFeedback_id(feedbackId);
                    llmCallback.setId(replyId);
                    llmCallback.setType(CallbackType.ASYNC_REPLY.getCode());
                    llmCallback.setContent("async-reply");
                    llmCallback.setAsyncTask(asyncTaskList);
                    
                    // 发送异步回调
                    if (StringUtils.isNotEmpty(callbackApi)) {
                        OkHttpClientManager.postRequest(callbackApi, JSONObject.toJSONString(llmCallback), null, 5000);
                        log.info("[模拟数据处理任务] 批次{}/{}处理完成，进度：{}/{}", 
                                batchIndex, totalBatches, totalProcessed, dataSize);
                    } else {
                        log.warn("[模拟数据处理任务] callbackApi为空，无法发送回调，批次{}/{}处理完成", batchIndex, totalBatches);
                    }
                    
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    log.error("[模拟数据处理任务] 任务被中断", e);
                    // 发送失败回调
                    sendFailedCallback(callbackApi, feedbackId, replyId, taskCode, createTime, "数据处理任务被中断");
                    return;
                } catch (Exception e) {
                    log.error("[模拟数据处理任务] 批次{}处理异常", batchIndex, e);
                    // 发送失败回调
                    sendFailedCallback(callbackApi, feedbackId, replyId, taskCode, createTime, "数据处理任务执行异常：" + e.getMessage());
                    return;
                }
            }
            
            log.info("[模拟数据处理任务] 全部完成，共处理{}条数据，分{}批次", dataSize, totalBatches);
            
        } catch (Exception e) {
            log.error("[模拟数据处理任务] 执行异常", e);
        }
    }

    /**
     * 构建异步任务列表数据结构
     * 
     * @param taskCode 任务code
     * @param replyId 回复ID
     * @param taskTitle 任务标题
     * @param createTime 创建时间
     * @param endTime 结束时间
     * @param process 任务状态 1-进行中 2-已完成 3-失败
     * @param content 回复内容
     * @return 异步任务列表
     */
    private JSONArray buildAsyncTaskList(String taskCode, String replyId, String taskTitle, 
                                         long createTime, long endTime, int process, String content) {
        JSONArray asyncTaskList = new JSONArray();
        JSONObject asyncTask = new JSONObject();
        asyncTask.put("title", taskTitle);
        asyncTask.put("code", taskCode);
        asyncTask.put("replyId", replyId);
        asyncTask.put("process", String.valueOf(process));
        asyncTask.put("createTime", String.valueOf(createTime));
        asyncTask.put("endTime", String.valueOf(endTime));
        
        // 构建回复内容
        JSONArray replyList = new JSONArray();
        JSONObject replyItem = new JSONObject();
        replyItem.put("content", content);
        replyItem.put("contentType", "text");
        replyItem.put("time", String.valueOf(endTime));
        replyList.add(replyItem);
        
        asyncTask.put("reply", replyList);
        asyncTaskList.add(asyncTask);
        
        return asyncTaskList;
    }

    /**
     * 发送失败回调
     */
    private void sendFailedCallback(String callbackApi, String feedbackId, String replyId, String taskCode,
                                    long createTime, String errorMessage) {
        try {
            if (StringUtils.isEmpty(callbackApi)) {
                log.warn("[发送失败回调] callbackApi为空，无法发送失败回调");
                return;
            }
            
            long currentTime = System.currentTimeMillis();
            
            // 使用统一的构建方法组织失败回调数据结构
            JSONArray asyncTaskList = buildAsyncTaskList(taskCode, replyId, "任务执行失败", 
                    createTime, currentTime, 3, "任务执行失败：" + errorMessage);
            
            LLMCallback llmCallback = new LLMCallback();
            llmCallback.setFeedback_id(feedbackId);
            llmCallback.setId(replyId);
            llmCallback.setType(CallbackType.ASYNC_REPLY.getCode());
            llmCallback.setContent("async-reply");
            llmCallback.setAsyncTask(asyncTaskList);
            
            OkHttpClientManager.postRequest(callbackApi, JSONObject.toJSONString(llmCallback), null, 5000);
            log.info("[发送失败回调] 已发送，feedbackId={}, error={}", feedbackId, errorMessage);
            
        } catch (Exception e) {
            log.error("[发送失败回调] 异常，feedbackId={}, error={}", feedbackId, e.getMessage(), e);
        }
    }
}

