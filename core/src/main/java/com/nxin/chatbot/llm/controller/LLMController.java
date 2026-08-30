package com.nxin.chatbot.llm.controller;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.llm.domain.LLMCallback;
import com.nxin.chatbot.llm.service.AsyncLLMService;
import com.nxin.chatbot.llm.service.ModelDataService;
import com.nxin.chatbot.sse.service.MsgSendService;
import com.nxin.common.entity.SysResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import jakarta.annotation.Resource;

/**
 * 大模型回调接口管理
 *
 * @author slj
 * @date 2023/09/06 13:58
 **/
@RestController
@RequestMapping("/api/portal/v1/llm/qa/")
@Slf4j
public class LLMController {

    @Resource
    private AsyncLLMService asyncLLMService;

    @Resource
    private ModelDataService modelDataService;

    @Resource
    private MsgSendService msgSendService;

    /**
     * 核心接口：猪小慧1.0 {分析模型} 回调消息处理
     *
     * @param llmCallback 回调参数
     * @return 成功
     */
    @PostMapping("callback")
    public SysResult<?> callback(@RequestBody LLMCallback llmCallback) {
        asyncLLMService.sendCallBackToZnt(llmCallback);
        return SysResult.success();
    }

    /**
     * 核心接口：{报告通道} 回调消息处理
     *
     * @param llmCallback 回调参数
     * @return 成功
     */
    @PostMapping("report/callback")
    public SysResult<?> callbackReport(@RequestBody LLMCallback llmCallback) {
        asyncLLMService.sendCallBackReportToZnt(llmCallback);
        return SysResult.success();
    }
    /**
     * 核心接口：{猪小慧2.0} 回调消息处理
     *
     * @param llmCallback 回调参数
     * @return 成功
     */
    @PostMapping("zxh2/callback")
    public SysResult<?> callbackZxh2(@RequestBody LLMCallback llmCallback) {
        asyncLLMService.handleZxh2CallBackMessage(llmCallback);
        return SysResult.success();
    }

    /**
     * 核心接口：{猪小慧2.0} 回调消息处理（兼容路径，处理路径中包含额外路径段的情况）
     * 例如：/api/portal/v1/llm/qa/zxh2/{code}/callback
     *
     * @param code 路径变量（兼容性参数，实际不使用）
     * @param llmCallback 回调参数
     * @return 成功
     */
    @PostMapping("zxh2/{code}/callback")
    public SysResult<?> callbackZxh2WithCode(@PathVariable(required = false) String code, 
                                              @RequestBody LLMCallback llmCallback) {
        log.warn("收到兼容路径的回调请求，路径包含额外参数: code={}, 建议使用标准路径: /api/portal/v1/llm/qa/zxh2/callback", code);
        asyncLLMService.handleZxh2CallBackMessage(llmCallback);
        return SysResult.success();
    }

    /**
     * 增加问答回复模板缓存接口
     *
     * @param model 模板数据
     * @return 成功
     */
    @PostMapping("model/cache/add")
    public SysResult<?> addModelCache(@RequestBody JSONObject model) {
        modelDataService.addModelCache(model);
        return SysResult.success();
    }

    /**
     * 重置问答回复内容
     *
     * @param idStr idStr
     * @return 成功
     */
    @GetMapping("model/cache/reset")
    public SysResult<?> resetModelCache(@RequestParam("idStr") String idStr) {
        modelDataService.resetModelCache(idStr);
        return SysResult.success();
    }

    /**
     * 获取cms的内容
     *
     * @param idStr idStr
     * @return cms内容
     */
    @GetMapping("model/cms/info")
    public SysResult<?> getCmsInfo(@RequestParam("idStr") String idStr) {
        return SysResult.success(modelDataService.getCmsInfo(idStr));
    }

    /**
     * 增加流式问答回复模板缓存接口
     *
     * @param model 模板数据
     * @return 成功
     */
    @PostMapping("stream/model/cache/add")
    public SysResult<?> addStreamModelCache(@RequestBody JSONObject model) {
        modelDataService.addStreamModelCache(model);
        return SysResult.success();
    }


}
