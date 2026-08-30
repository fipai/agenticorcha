package com.nxin.chatbot.action.controller;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.action.service.AsyncActionService;
import com.nxin.chatbot.llm.domain.LLMCallback;
import com.nxin.chatbot.llm.enums.CallbackType;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.common.constants.Constants;
import com.nxin.common.entity.SysResult;
import com.nxin.common.utils.OkHttpClientManager;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;
import jakarta.annotation.Resource;

/**
 * 异步测试技能类
 * 
 * @author slj
 * @date 2025-12-16
 */
@Slf4j
@RestController
@RequestMapping("/api/portal/action/v1/")
public class AsyncActionController {

    @Resource
    private AsyncActionService asyncActionService;

    @Value("${chatbot.debug.async-callback-test.enabled:false}")
    private boolean asyncCallbackTestEnabled;

    /**
     * 模拟异步任务1：巡检任务
     * 
     * 参数示例：
     * {
     *   "feedback_id": "Cfae6d58886de4fe4a285e46c4fb7ee4f#Q1e7e32624da84f2c9b45fdd1f7200fc9",  // 必传
     *   "callback_api": "https://chatapi.t.nxin.com/api/portal/v1/llm/qa/zxh2/callback",  // 必传
     *   "replyId": "Cfae6d58886de4fe4a285e46c4fb7ee4f",  // 必传
     *   "code": "1e7e32624da84f2c9b45fdd1f7200fc9",  // 必传，任务code
     *   "buildingCount": 5,  // 可选，默认5栋
     *   "delaySeconds": 15   // 可选，每个栋舍巡检延迟秒数，默认15秒
     * }
     * 
     * @param params 请求参数
     * @return 结果
     */
    @PostMapping("inspection/start")
    public SysResult<?> startInspection(@RequestBody JSONObject params) {
        String feedbackId = params.getString("feedback_id");
        String callbackApi = params.getString("callback_api");
        String replyId = params.getString("reply_id");
        String code = params.getString("code");
        
        if (StringUtils.isEmpty(feedbackId)) {
            return SysResult.fail("feedback_id不能为空");
        }
        if (StringUtils.isEmpty(callbackApi)) {
            return SysResult.fail("callback_api不能为空");
        }
        if (StringUtils.isEmpty(replyId)) {
            return SysResult.fail("reply_id不能为空");
        }
        if (StringUtils.isEmpty(code)) {
            return SysResult.fail("code不能为空");
        }
        
        // 设置默认值
        if (params.getInteger("buildingCount") == null || params.getInteger("buildingCount") <= 0) {
            params.put("buildingCount", 5); // 默认巡检5栋
        }
        if (params.getInteger("delaySeconds") == null || params.getInteger("delaySeconds") <= 0) {
            params.put("delaySeconds", 15); // 默认每栋延迟15秒
        }
        
        // 异步执行巡检任务（通过 Service 调用，确保 @Async 生效）
        asyncActionService.executeInspectionTask(params);
        
        Integer buildingCount = params.getInteger("buildingCount");
        log.info("巡检任务已启动---》");
        return SysResult.success("success","巡检任务已启动，将巡检" + buildingCount + "栋舍");
    }

    /**
     * 模拟异步任务2：数据处理任务
     * 
     * 参数示例：
     * {
     *   "feedback_id": "Cfae6d58886de4fe4a285e46c4fb7ee4f#Q1e7e32624da84f2c9b45fdd1f7200fc9",  // 必传
     *   "callback_api": "https://chatapi.t.nxin.com/api/portal/v1/llm/qa/zxh2/callback",  // 必传
     *   "reply_id": "Cfae6d58886de4fe4a285e46c4fb7ee4f",  // 必传
     *   "code": "1e7e32624da84f2c9b45fdd1f7200fc9",  // 必传，任务code
     *   "dataSize": 1000,    // 可选，默认1000条
     *   "batchSize": 200,    // 可选，每批处理数量，默认200条
     *   "delaySeconds": 3    // 可选，每批处理延迟秒数，默认3秒
     * }
     * 
     * @param params 请求参数
     * @return 结果
     */
    @PostMapping("data-processing/start")
    public SysResult<?> startDataProcessing(@RequestBody JSONObject params) {
        String feedbackId = params.getString("feedback_id");
        String callbackApi = params.getString("callback_api");
        String replyId = params.getString("reply_id");
        String code = params.getString("code");
        
        if (StringUtils.isEmpty(feedbackId)) {
            return SysResult.fail("feedback_id不能为空");
        }
        if (StringUtils.isEmpty(callbackApi)) {
            return SysResult.fail("callback_api不能为空");
        }
        if (StringUtils.isEmpty(replyId)) {
            return SysResult.fail("reply_id不能为空");
        }
        if (StringUtils.isEmpty(code)) {
            return SysResult.fail("code不能为空");
        }
        
        // 设置默认值
        if (params.getInteger("dataSize") == null || params.getInteger("dataSize") <= 0) {
            params.put("dataSize", 1000); // 默认处理1000条数据
        }
        if (params.getInteger("batchSize") == null || params.getInteger("batchSize") <= 0) {
            params.put("batchSize", 200); // 默认每批200条
        }
        if (params.getInteger("delaySeconds") == null || params.getInteger("delaySeconds") <= 0) {
            params.put("delaySeconds", 3); // 默认每批延迟3秒
        }
        
        // 异步执行数据处理任务（通过 Service 调用，确保 @Async 生效）
        asyncActionService.executeDataProcessingTask(params);
        
        Integer dataSize = params.getInteger("dataSize");
        return SysResult.success("success","数据处理任务已启动，将处理" + dataSize + "条数据");
    }

    /**
     * 测试回调接口 - 直接发送单次回调用于测试
     * 
     * 参数示例：
     * {
     *   "feedback_id": "Cfae6d58886de4fe4a285e46c4fb7ee4f#Q1e7e32624da84f2c9b45fdd1f7200fc9",  // 必传
     *   "callback_api": "http://localhost:8080/api/portal/v1/llm/qa/zxh2/callback",  // 必传
     *   "reply_id": "reply-test-001",  // 必传
     *   "code": "1e7e32624da84f2c9b45fdd1f7200fc9",  // 必传，任务code
     *   "taskTitle": "测试任务",        // 可选，默认"测试任务"
     *   "process": "1",                // 可选，1-进行中, 2-已完成, 3-失败，默认"1"
     *   "content": "这是测试回调内容"  // 可选，默认"测试回调内容"
     * }
     * 
     * @param request 请求参数
     * @return 结果
     */
    @PostMapping("callback/test")
    public SysResult<?> testCallback(@RequestBody JSONObject request) {
        if (!asyncCallbackTestEnabled) {
            return SysResult.fail("测试回调接口未开启");
        }

        String feedbackId = request.getString("feedback_id");
        String callbackApi = request.getString("callback_api");
        String replyId = request.getString("reply_id");
        String code = request.getString("code");
        String taskTitle = request.getString("taskTitle");
        String process = request.getString("process");
        String content = request.getString("content");
        
        if (StringUtils.isEmpty(feedbackId)) {
            return SysResult.fail("feedback_id不能为空");
        }
        if (StringUtils.isEmpty(callbackApi)) {
            return SysResult.fail("callback_api不能为空");
        }
        if (StringUtils.isEmpty(replyId)) {
            return SysResult.fail("reply_id不能为空");
        }
        if (StringUtils.isEmpty(code)) {
            return SysResult.fail("code不能为空");
        }
        
        if (StringUtils.isEmpty(taskTitle)) {
            taskTitle = "测试任务";
        }
        if (StringUtils.isEmpty(process)) {
            process = "2"; // 默认1次完成
        }
        if (StringUtils.isEmpty(content)) {
            content = "这是测试回调内容----天天开心！";
        }
        
        try {
            String taskCode = code;
            long currentTime = System.currentTimeMillis();
            
            // 构建异步任务
            JSONArray asyncTaskList = new JSONArray();
            JSONObject asyncTask = new JSONObject();
            asyncTask.put("title", taskTitle);
            asyncTask.put("code", taskCode);
            asyncTask.put("process", process);
            asyncTask.put("createTime", String.valueOf(currentTime));
            asyncTask.put("endTime", String.valueOf(currentTime));
            
            // 构建回复内容
            JSONArray replyList = new JSONArray();
            JSONObject replyItem = new JSONObject();
            replyItem.put("content", content);
            replyItem.put("contentType", "text");
            replyItem.put("time", String.valueOf(currentTime));
            replyList.add(replyItem);
            
            asyncTask.put("reply", replyList);
            asyncTaskList.add(asyncTask);
            
            // 构建回调对象
            LLMCallback llmCallback = new LLMCallback();
            llmCallback.setFeedback_id(feedbackId);
            llmCallback.setId(replyId);
            llmCallback.setType(CallbackType.ASYNC_REPLY.getCode());
            llmCallback.setContent("async-reply");
            llmCallback.setAsyncTask(asyncTaskList);
            
            // 发送回调
            String response = OkHttpClientManager.postRequest(callbackApi, JSONObject.toJSONString(llmCallback), null, 5000);
            
            log.info("[测试回调] 发送成功，feedbackId={}, replyId={}, callbackApi={}, response={}", 
                    feedbackId, replyId, callbackApi, response);
            
            return SysResult.success("success","测试回调发送成功，任务码：" + taskCode);
            
        } catch (Exception e) {
            log.error("[测试回调] 发送失败，feedbackId={}, callbackApi={}, error={}", 
                    feedbackId, callbackApi, e.getMessage(), e);
            return SysResult.fail(Constants.FAIL,Constants.FAIL_MSG,"测试回调发送失败：" + e.getMessage());
        }
    }

}
