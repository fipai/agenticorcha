package com.nxin.chatbot.digital.controller;

import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.digital.domain.param.ActivationRecordParam;
import com.nxin.chatbot.digital.domain.param.FunctionSquareParam;
import com.nxin.chatbot.digital.service.ActivationRecordService;
import com.nxin.chatbot.digital.service.function.FunctionDetailService;
import com.nxin.chatbot.digital.vo.FunctionDetailVo;
import com.nxin.common.entity.SysResult;
import com.nxin.common.entity.UserVo;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;


@RestController
@RequestMapping("/api/portal/v1/activation-record")
public class ActivationRecordPortalController extends BaseController {
    private static final Logger logger = LoggerFactory.getLogger(ActivationRecordPortalController.class);


    @Resource
    private ActivationRecordService activationRecordService;


    /**
     * 添加数字人功能开通记录
     * @param request
     * @param activationRecordParam
     * @return
     */
    @PostMapping("/add")
    public SysResult<?> addActivationRecord(HttpServletRequest request,@Validated @RequestBody ActivationRecordParam activationRecordParam) {
        Long loginUserBoId = getLoginUserBoId();
        String name = getName();
        activationRecordParam.setUserName(name);
        activationRecordParam.setBoId(loginUserBoId);
        logger.info("addActivationRecord() activationRecordParam:[{}]", activationRecordParam);
        activationRecordService.addActivationRecord(activationRecordParam);
        return SysResult.success();
    }



}
