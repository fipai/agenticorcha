package com.nxin.chatbot.enterprise.controller;

import com.nxin.chatbot.digital.domain.param.StatisticParam;
import com.nxin.chatbot.digital.service.HumanStatisticService;
import com.nxin.chatbot.enterprise.param.EnterpriseBizEnvParam;
import com.nxin.chatbot.enterprise.support.EnterpriseMenuPermissionSupport;
import com.nxin.chatbot.enterprise.support.EnterpriseOrgContext;
import com.nxin.chatbot.enterprise.support.EnterpriseQuotaOverviewSupport;
import com.nxin.chatbot.usagequota.service.PrivatizationOpenService;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 企业端数据分析（强制当前企业）。
 * <p>仅保留本企业汇总 / 日明细 / 控额只读；平台型 ranking/structure 不下放。
 */
@RestController
@RequestMapping("/api/ent/v1/statistics/")
public class EnterpriseStatisticsController extends EnterpriseBaseController {

    @Resource
    private HumanStatisticService humanStatisticService;
    @Resource
    private PrivatizationOpenService privatizationOpenService;

    private StatisticParam forceOrg(StatisticParam body, EnterpriseOrgContext org) {
        StatisticParam param = body != null ? body : new StatisticParam();
        param.setEnterpriseId(String.valueOf(org.enterpriseId()));
        param.setGroupId(String.valueOf(org.groupId()));
        return param;
    }

    @PostMapping({"totalData", "list"})
    public SysResult<?> totalData(HttpServletRequest request, @RequestBody(required = false) StatisticParam body) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_STATISTICS);
        return humanStatisticService.getTotalData(forceOrg(body, org));
    }

    @PostMapping("question/dayDetailList")
    public SysResult<?> questionDayDetail(HttpServletRequest request, @RequestBody(required = false) StatisticParam body) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_STATISTICS);
        return SysResult.success(humanStatisticService.getQeustionDayDetailList(forceOrg(body, org)));
    }

    @PostMapping("token/dayDetailList")
    public SysResult<?> tokenDayDetail(HttpServletRequest request, @RequestBody(required = false) StatisticParam body) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_STATISTICS);
        return SysResult.success(humanStatisticService.getTokenDayDetailList(forceOrg(body, org)));
    }

    /**
     * 控额只读：对接 PrivatizationOpen / usage-quota，口径 ENTERPRISE &gt; GROUP。
     */
    @GetMapping("quota/overview")
    public SysResult<?> quotaOverview(HttpServletRequest request) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_STATISTICS);
        SysResult<?> config = privatizationOpenService.getConfigBySelectedEnterprise(
            String.valueOf(org.enterpriseId()),
            String.valueOf(org.groupId()));
        return SysResult.success(EnterpriseQuotaOverviewSupport.fromConfig(org, config));
    }
}
