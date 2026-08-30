package com.nxin.chatbot.label.controller;

import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.common.user.UserService;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.label.service.LabelService;
import com.nxin.chatbot.label.vo.FeedbackParamDetailVo;
import com.nxin.common.constants.Constants;
import com.nxin.common.entity.SysResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import jakarta.annotation.Resource;

/**
 * 反馈标签管理
 *
 * @author slj
 * @date 2023/08/10 14:16
 **/
@RestController
@RequestMapping("/api/portal/v1/label")
@Slf4j
public class LabelPortalController  extends BaseController {
    @Resource
    private LabelService labelService;
    @Resource
    private UserService userService;

    /**
     * 根据分类（一级分类）
     *
     * @param systemId
     * @return
     */
    @GetMapping("/category/{categoryId}/listByType")
    public SysResult<?> findCategoryListByType(@PathVariable Long categoryId, @RequestParam("boId") Long boId,
                                               @RequestParam(value = "systemId",required = false) String systemId) {
        log.info("根据分类查询类别列表，boId:【{}】，systemId：【{}】,categoryId:【{}】", boId, systemId, categoryId);
        if (StringUtils.isBlank(systemId)){
            systemId = Constants.DEFAULT_SYSTEM_ID;
        }
        return labelService.findPortalCategoryListByType(categoryId, systemId);
    }

    /**
     * 新增用户反馈
     * @param feedbackParamDetailVo
     * @return
     */
    @PostMapping("/userFeedback/add")
    public SysResult<?> updateAll(@RequestParam("boId") Long boId, @RequestBody FeedbackParamDetailVo feedbackParamDetailVo) {
        feedbackParamDetailVo.setCreateBy(boId);
        feedbackParamDetailVo.setCreateName(userService.getName(boId));
        log.info("新增用户反馈，userId:【{}】，feedbackParamDetailVo：【{}】", boId, feedbackParamDetailVo);
        return labelService.addUserFeedback(feedbackParamDetailVo);
    }


}
