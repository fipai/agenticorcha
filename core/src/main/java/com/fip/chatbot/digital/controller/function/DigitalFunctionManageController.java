package com.nxin.chatbot.digital.controller.function;

import com.alibaba.fastjson2.JSONArray;
import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.digital.domain.function.DigitalFunction;
import com.nxin.chatbot.digital.domain.param.FunctionDetailParam;
import com.nxin.chatbot.digital.service.DigitalFunctionService;
import com.nxin.chatbot.digital.service.function.FunctionDetailService;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.*;

/**
 * 数字人功能管理
 *
 * @author slj
 * @date 2023/10/12 17:25
 **/
@RestController
@RequestMapping("/api/manage/v1/digital/function/")
public class DigitalFunctionManageController extends BaseController {
    private static final Logger logger = LoggerFactory.getLogger(DigitalFunctionManageController.class);

    @Resource
    private DigitalFunctionService digitalFunctionService;
    @Resource
    private FunctionDetailService functionDetailService;

    /**
     * 1、管理：skills-api 缓存清理
     * @param request request
     * @param humanId 数字人id
     * @return 删除缓存
     */
    @DeleteMapping("human/{humanId}/cache")
    public SysResult<?> deleteDigitalHumanFunction(HttpServletRequest request, @PathVariable("humanId") Long humanId) {
        Long boId = getLoginUserBoId(request);
        digitalFunctionService.deleteFunctionApiCache(humanId);
        return SysResult.success(boId);
    }

    /**
     * 2、管理：skills-api 列表
     * @param request request
     * @param humanId 数字人id
     * @return skills-api 列表
     */
    @GetMapping("human/{humanId}/list")
    public SysResult<?> getDigitalHumanList(HttpServletRequest request, @PathVariable("humanId") Long humanId) {
        JSONArray res = digitalFunctionService.getFunctionApiMetaDataCacheListByHumanId(humanId);
        return SysResult.success(res);
    }

    /**
     * 管理：分页查询所有功能
     * @param request request
     * @return 功能
     */
    @PostMapping("pageList")
    public SysResult<?> getFunctionPageList(HttpServletRequest request, @RequestBody FunctionDetailParam functionDetailParam) {
        Long boId = getLoginUserBoId(request);
        logger.info("用户 {} 查询 skills  category list, functionDetailParam:{}", boId, functionDetailParam);
        return functionDetailService.getManageFunctionDetailPageList(functionDetailParam, boId, getCookie(request));
    }


    /**
     * 管理：获取数字人的绑定的 function详情
     * @param request request
     * @param humanId 数字人id
     * @return 功能详情
     */
    @GetMapping("human/info")
    public SysResult<?> getHumanFunctionInfo(HttpServletRequest request, @RequestParam("humanId") Long humanId) {
        Long boId = getLoginUserBoId(request);
        logger.info("用户 {} 查询human metabaseInfo, humanId:{}", boId, humanId);
        return digitalFunctionService.getHumanFunctionInfo(humanId);
    }


    /**
     * 给数字人添加function 能力
     * @param request         request
     * @param digitalFunction 数字人能力
     * @return  数字人能力
     */
    @PostMapping("human/{humanId}/add")
    public SysResult<?> addHumanFunction(HttpServletRequest request, @PathVariable("humanId") long humanId,
                                         @RequestBody DigitalFunction digitalFunction) {
        Long boId = getLoginUserBoId(request);
        digitalFunction.setHumanId(humanId);
        digitalFunction.setCreateBy(boId);
        digitalFunction.setUpdateBy(boId);
        logger.info("用户 {} 添加 function list, digitalFunction:{}", boId, digitalFunction);
        return digitalFunctionService.addHumanFunction(digitalFunction);
    }

    /**
     * 删除数字人function 能力
     * @param request         request
     * @param digitalFunction 数字人能力
     * @return 成功/失败
     */
    @DeleteMapping("human/{humanId}/del")
    public SysResult<?> deleteHumanSkill(HttpServletRequest request, @PathVariable("humanId") long humanId,
                                            @RequestBody DigitalFunction digitalFunction) {
        Long boId = getLoginUserBoId(request);
        digitalFunction.setHumanId(humanId);
        logger.info("用户 {} 删除function list, digitalFunction:{}", boId, digitalFunction);
        return digitalFunctionService.deleteHumanFunction(digitalFunction);
    }

}
