package com.nxin.chatbot.digital.controller.mindset;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.digital.domain.DigitalExpertMindsetParam;
import com.nxin.chatbot.digital.domain.ExpertMindsetDetailParam;
import com.nxin.chatbot.digital.service.DigitalExpertMindsetService;
import com.nxin.chatbot.digital.service.ExpertMindsetDetailService;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.*;

/**
 * 数字人专家分析管理
 *
 * @author wyy
 * @date 2024/04/28 15:14:25
 **/
@RestController
@RequestMapping("/api/manage/v1/digital/expertMindset/")
public class DigitalExpertMindsetManageController extends BaseController {
    private static final Logger logger = LoggerFactory.getLogger(DigitalExpertMindsetManageController.class);

    @Resource
    private DigitalExpertMindsetService digitalExpertMindsetService;
    @Resource
    private ExpertMindsetDetailService expertMindsetDetailService;


    /**
     * 1、管理：ExpertMindset-api 缓存清理
     *
     * @param humanId 数字人id
     * @return 删除缓存
     */
    @DeleteMapping("human/cache/{humanId}")
    public SysResult<?> deleteDigitalHumanList(@PathVariable("humanId") Long humanId) {
        digitalExpertMindsetService.deleteHumanExpertMindsetCache(humanId);
        return SysResult.success("删除成功！");
    }

    /**
     * 2、管理：ExpertMindset-api 列表
     *
     * @param request request
     * @param humanId 数字人id
     */
    @GetMapping("human/{humanId}/allInfo")
    public SysResult<?> getDigitalHumanList(HttpServletRequest request, @PathVariable("humanId") Long humanId) {
        JSONObject res = digitalExpertMindsetService.getExpertMindsetMetaDataCacheListByHumanId(humanId);
        return SysResult.success(res);
    }

    /**
     * 管理：分页查询所有技能
     *
     * @param request
     * @return
     */
    @PostMapping("pageList")
    public SysResult<?> getExpertMindsetsPageList(HttpServletRequest request, @RequestBody ExpertMindsetDetailParam param) {
        Long boId = getLoginUserBoId(request);
        logger.info("用户 {} 查询 ExpertMindset  category list, ExpertMindsetDetailParam:{}", boId, param);
        return expertMindsetDetailService.getExpertMindsetDetailPageList(param);
    }


    /**
     * 管理：获取数字人的绑定的 ExpertMindset详情
     *
     * @param request
     * @param humanId
     * @return
     */
    @GetMapping("human/info")
    public SysResult<?> getHumanExpertMindsetInfo(HttpServletRequest request, @RequestParam("humanId") Long humanId) {
        Long boId = getLoginUserBoId(request);
        logger.info("用户 {} 查询human metabaseInfo, humanId:{}", boId, humanId);
        return digitalExpertMindsetService.getHumanExpertMindsetInfo(humanId);
    }

    /**
     * 给数字人添加metabase 能力
     *
     * @param request
     * @param param
     * @return
     */
    @PostMapping("human/add")
    public SysResult<?> addHumanExpertMindset(HttpServletRequest request, @RequestBody DigitalExpertMindsetParam param) {
        Long boId = getLoginUserBoId(request);
        param.setCreateBy(boId);
        param.setUpdateBy(boId);
        logger.info("用户 {} 添加ExpertMindset  category list, DigitalExpertMindsetParam:{}", boId, param);
        return digitalExpertMindsetService.addHumanExpertMindset(param);
    }

    /**
     * 删除数字人metabase 能力
     *
     * @param request
     * @param param
     * @return
     */
    @DeleteMapping("human/del")
    public SysResult<?> deleteHumanExpertMindset(HttpServletRequest request, @RequestBody DigitalExpertMindsetParam param) {
        Long boId = getLoginUserBoId(request);
        logger.info("用户 {} 删除ExpertMindset  category list, param:{}", boId, param);
        return digitalExpertMindsetService.deleteHumanExpertMindset(param);
    }

}
