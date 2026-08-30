package com.nxin.chatbot.business.controller;

import com.nxin.chatbot.business.domain.param.BusinessObjectParam;
import com.nxin.chatbot.business.service.BusinessObjectService;
import com.nxin.chatbot.common.base.BaseController;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.*;


/**
 * businessObject 管理
 */
@RestController
@RequestMapping("/api/portal/v1/businessObject/")
public class BusinessObjectPortalController extends BaseController {
    private static final Logger logger = LoggerFactory.getLogger(BusinessObjectPortalController.class);

    @Resource
    private BusinessObjectService businessObjectService;

    /**
     * 查询详情
     * @param request
     * @param param
     * @return
     */
    @PostMapping("info")
    public SysResult<?> getBusinessObjectInfo(HttpServletRequest request, @RequestBody BusinessObjectParam param) {
        Long boId = getLoginUserBoId(request);
        logger.info("查询详情：{}", param);
        return businessObjectService.getBusinessObjectPortalInfo(param);
    }




}
