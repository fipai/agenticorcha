package com.nxin.chatbot.digital.controller;

import com.alibaba.fastjson2.JSONArray;
import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.digital.domain.DigitalSkills;
import com.nxin.chatbot.digital.domain.MetabaseSkillsParam;
import com.nxin.chatbot.digital.domain.SkillDetailParam;
import com.nxin.chatbot.digital.service.DigitalHumanSkillsService;
import com.nxin.chatbot.digital.service.SkillDetailService;
import com.nxin.common.entity.SysResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.*;

import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * 数字人技能管理
 *
 * @author slj
 * @date 2023/10/12 17:25
 **/
@RestController
@RequestMapping("/api/manage/v1/digital/skills/")
public class DigitalHumanSkillsManageController extends BaseController {
    private static final Logger logger = LoggerFactory.getLogger(DigitalHumanSkillsManageController.class);

    @Resource
    private DigitalHumanSkillsService digitalHumanSkillsService;
    @Resource
    private SkillDetailService skillDetailService;


    /**
     * 1、管理：skills-api 缓存清理
     * @param request request
     * @param humanId 数字人id
     * @return 删除缓存
     */
    @DeleteMapping("human/{humanId}")
    public SysResult<?> deleteDigitalHumanList(HttpServletRequest request, @PathVariable("humanId") Long humanId) {
        Long boId = getLoginUserBoId(request);
        digitalHumanSkillsService.deleteSkillsApiCache(Collections.singletonList(humanId));
        return SysResult.success(boId);
    }

    /**
     * 2、管理：skills-api 列表
     * @param request request
     * @param humanId 数字人id
     * @return 删除缓存
     */
    @GetMapping("human/{humanId}/list")
    public SysResult<?> getDigitalHumanList(HttpServletRequest request, @PathVariable("humanId") Long humanId) {
        Long boId = getLoginUserBoId(request);
        JSONArray res = digitalHumanSkillsService.getSkillsApiMetaDataCacheListByHumanId(humanId);
        return SysResult.success(res);
    }

    /**
     * 管理：分页查询所有技能
     * @param request
     * @return
     */
    @PostMapping("pageList")
    public SysResult<?> getSkillsPageList(HttpServletRequest request, @RequestBody SkillDetailParam skillDetailParam) {
        Long boId = getLoginUserBoId(request);
        logger.info("用户 {} 查询 skills  category list, skillDetailParam:{}", boId, skillDetailParam);
        return skillDetailService.getSkillDetailPageList(skillDetailParam, getCookie(request), boId);
    }

    /**
     * 管理：分页查询 metabase 所有技能
     * @param request
     * @return
     */
    @PostMapping("metabase/pageList")
    public SysResult<?> getMetabaseSkillsPageList(HttpServletRequest request, @RequestBody MetabaseSkillsParam digitalSkills) {
        Long boId = getLoginUserBoId(request);
        logger.info("用户 {} 查询skills  category list, digitalSkills:{}", boId, digitalSkills);
        return digitalHumanSkillsService.getMetabaseSkillsPageList(digitalSkills);
    }

    /**
     * 管理：获取数字人的绑定的 skill详情
     * @param request
     * @return
     */
    @PostMapping("human/info")
    public SysResult<?> getHumanSkillInfo(HttpServletRequest request, @RequestBody DigitalSkills param) {
        List<Integer> skillTypeList = param.getSkillTypeList();
        if (null  == skillTypeList) {
            skillTypeList = Arrays.asList(1,2);
        }
        Long humanId = param.getHumanId();
        Long boId = getLoginUserBoId(request);
        logger.info("用户 {} 查询human metabaseInfo, humanId:{}", boId, humanId);
        return digitalHumanSkillsService.getHumanSkillInfo(humanId, skillTypeList);
    }

    /**
     * 删除metabase缓存
     * @param request
     * @param humanId
     * @return
     */
    @DeleteMapping("human/metabase/cache/del")
    public SysResult<?> delHumanMetabaseCache(HttpServletRequest request, @RequestParam("humanId") Long humanId) {
        Long boId = getLoginUserBoId(request);
        logger.info("用户 {} 删除human metabase cache, humanId:{}", boId, humanId);
        if (null == humanId){
            return SysResult.fail("数字人id为空！");
        }
        digitalHumanSkillsService.deleteSkillsApiCache(Collections.singletonList(humanId));
        return SysResult.success("删除缓存成功！");
    }

    /**
     * 给数字人添加metabase 能力
     * @param request
     * @param digitalSkills
     * @return
     */
    @PostMapping("human/{humanId}/add")
    public SysResult<?> addHumanSkill(HttpServletRequest request, @PathVariable("humanId") long humanId,
                                         @RequestBody MetabaseSkillsParam digitalSkills) {
        Long boId = getLoginUserBoId(request);
        digitalSkills.setHumanId(humanId);
        digitalSkills.setCreateBy(boId);
        digitalSkills.setUpdateBy(boId);
        logger.info("用户 {} 添加skills  category list, digitalSkills:{}", boId, digitalSkills);
        return digitalHumanSkillsService.addHumanSkill(digitalSkills);
    }

    /**
     * 删除数字人metabase 能力
     * @param request
     * @param digitalSkills
     * @return
     */
    @DeleteMapping("human/{humanId}/del")
    public SysResult<?> deleteHumanSkill(HttpServletRequest request, @PathVariable("humanId") long humanId,
                                            @RequestBody MetabaseSkillsParam digitalSkills) {
        Long boId = getLoginUserBoId(request);
        digitalSkills.setHumanId(humanId);
        logger.info("用户 {} 删除skills  category list, digitalSkills:{}", boId, digitalSkills);
        return digitalHumanSkillsService.deleteHumanSkill(digitalSkills);
    }

}
