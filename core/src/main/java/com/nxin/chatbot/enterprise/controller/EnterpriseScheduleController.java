package com.nxin.chatbot.enterprise.controller;

import com.nxin.chatbot.enterprise.param.EnterpriseBizEnvParam;
import com.nxin.chatbot.enterprise.support.EnterpriseMenuPermissionSupport;
import com.nxin.chatbot.enterprise.support.EnterpriseOrgContext;
import com.nxin.chatbot.schedule.dto.SchedulePageRequest;
import com.nxin.chatbot.schedule.service.ScheduleTaskService;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;

/**
 * 企业端任务编排运行态列表。
 */
@RestController
@RequestMapping("/api/ent/v1/schedule/")
public class EnterpriseScheduleController extends EnterpriseBaseController {

    @Resource
    private ScheduleTaskService scheduleTaskService;

    @PostMapping("list")
    public SysResult<?> list(HttpServletRequest request, @RequestBody(required = false) SchedulePageRequest body) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_STATISTICS);

        SchedulePageRequest query = body != null ? body : new SchedulePageRequest();
        query.setUserId(boId);
        if (query.getParams() == null) {
            query.setParams(new HashMap<>());
        }
        query.getParams().put("userId", boId);
        return SysResult.success(scheduleTaskService.listMyTasks(query));
    }
}
