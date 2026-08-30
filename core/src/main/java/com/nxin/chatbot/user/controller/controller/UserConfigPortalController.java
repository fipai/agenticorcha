package com.nxin.chatbot.user.controller.controller;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.service.*;
import com.nxin.chatbot.user.domain.UserCardConfig;
import com.nxin.chatbot.user.domain.param.UserCardConfigParam;
import com.nxin.chatbot.user.domain.param.UserCardConfigVoParam;
import com.nxin.chatbot.user.service.UserCardConfigService;
import com.nxin.chatbot.user.vo.UserCardConfigVo;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 用户配置
 */
@RestController
@RequestMapping("/api/portal/v1/userConfig/")
public class UserConfigPortalController extends BaseController {
    private static final Logger logger = LoggerFactory.getLogger(UserConfigPortalController.class);

    @Resource
    private UserCardConfigService userCardConfigService;
    @Resource
    private DigitalHumanService digitalHumanService;


    /**
     * 用户card列表
     * @param request
     * @param param
     * @return
     */
    @PostMapping("card/selected/list")
    public SysResult<?> getUserSelectedCardListByCode(HttpServletRequest request, @RequestBody UserCardConfigParam param) {
        String humanCode = param.getHumanCode();
        Long boId = getLoginUserBoId(request);
        param.setUserId(boId);
        if (StringUtils.isBlank(humanCode)) {
            logger.warn("查询用户card列表，humanCode为空 params:[{}]", param);
            return SysResult.success("数字人code为空");
        }
        logger.info("查询用户card列表， params:[{}]", param);
        JSONObject resultObj = new JSONObject();
        List<UserCardConfigVo> jsonObjects = userCardConfigService.selectPortalUserSelectedCardList(humanCode, boId);
        resultObj.put("selectedCardList", jsonObjects);
        resultObj.put("humanInfo", new DigitalHuman());
        boolean returnHumanInfo = param.isReturnHumanInfo();
        if (returnHumanInfo) {
            DigitalHuman human = digitalHumanService.getPortalDigitalHumanByCode(humanCode);
            resultObj.put("humanInfo", human);
        }
        return SysResult.success(resultObj);
    }

    /**
     * 所有的card列表（会返回已经选中的）
     * @param request
     * @param param
     * @return
     */
    @PostMapping("card/allList")
    public SysResult<?> getAllCardListByCode(HttpServletRequest request, @RequestBody UserCardConfigParam param) {
        String humanCode = param.getHumanCode();
        Long boId = getLoginUserBoId(request);
        if (null == boId) {
            logger.warn("getAllCardListByCode()， boId为空 params:[{}]", param);
            return SysResult.fail("boId为空");
        }
        param.setUserId(boId);
        if (StringUtils.isBlank(humanCode)) {
            logger.warn("查询用户card列表，humanCode为空 params:[{}]", param);
            return SysResult.success("数字人code为空");
        }
        logger.info("查询用户card列表， params:[{}]", param);
        JSONObject resultObj = new JSONObject();
        List<UserCardConfigVo> jsonObjects = userCardConfigService.selectPortalUserSelectedCardList(humanCode, boId);
        List<UserCardConfigVo> allCardList = userCardConfigService.selectHumanAllCardConfig(humanCode);
        resultObj.put("selectedCardList", jsonObjects);
        resultObj.put("allCardList", allCardList);
        return SysResult.success(resultObj);
    }

    /**
     * 编辑用户card
     *
     * @param request
     * @param param
     * @return
     */
    @PostMapping("card/edit")
    public SysResult<?> editUserCard(HttpServletRequest request, @RequestBody UserCardConfigVoParam param) {
        String humanCode = param.getHumanCode();
        Long boId = getLoginUserBoId(request);
        if (null  == boId) {
            logger.warn("editUserCard() boId为空 params:[{}]", param);
            return SysResult.fail("boId为空");
        }
        if (null == param.getUserId()) {
            param.setUserId(boId);
        }
        param.setUserId(boId);
        if (StringUtils.isBlank(humanCode)) {
            logger.warn("查询用户card列表，humanCode为空 params:[{}]", param);
            return SysResult.success("数字人code为空");
        }
        return userCardConfigService.updateUserCardConfig(param);
    }

    /**
     * 删除 card
     *
     * @param request
     * @param param
     * @return
     */
    @PostMapping("card/remove")
    public SysResult<?> removeUserCard(HttpServletRequest request, @RequestBody UserCardConfig param) {
        String humanCode = param.getHumanCode();
        Long boId = getLoginUserBoId(request);
        if (null  == boId) {
            logger.warn("removeUserCard() boId为空 params:[{}]", param);
            return SysResult.fail("boId为空");
        }
        param.setUserId(boId);
        if (StringUtils.isBlank(humanCode)) {
            logger.warn("查询用户card列表，humanCode为空 params:[{}]", param);
            return SysResult.success("数字人code为空");
        }
        Long businessId = param.getBusinessId();
        if (null  == businessId) {
           return SysResult.success("businessId为空");
        }
        return userCardConfigService.removeUserCardConfig(param);
    }

}
