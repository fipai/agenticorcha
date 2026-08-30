package com.nxin.chatbot.usagequota.controller;

import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.usagequota.domain.param.ActivationStatusParam;
import com.nxin.chatbot.usagequota.domain.param.PrivatizationOpenParam;
import com.nxin.chatbot.usagequota.domain.param.ProductActivationPageParam;
import com.nxin.chatbot.usagequota.domain.param.QuotaConfigSaveParam;
import com.nxin.chatbot.usagequota.domain.param.QuotaPackageCreateParam;
import com.nxin.chatbot.usagequota.domain.param.QuotaPackageLimitsParam;
import com.nxin.chatbot.usagequota.domain.param.QuotaPackageStatusParam;
import com.nxin.chatbot.usagequota.domain.param.TenantSystemConfigSaveParam;
import com.nxin.chatbot.usagequota.service.PrivatizationOpenService;
import com.nxin.common.entity.SysResult;
import com.nxin.common.entity.UserVo;
import jakarta.annotation.Resource;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 平台端开通配置：①产品开通 ②授额 ③系统配置。
 */
@RestController
@RequestMapping("/api/manage/v1/privatization")
public class PrivatizationManageController extends BaseController {

    private static final Logger log = LoggerFactory.getLogger(PrivatizationManageController.class);

    @Resource
    private PrivatizationOpenService privatizationOpenService;

    @PostMapping("/open")
    public SysResult<?> open(@RequestBody PrivatizationOpenParam param) {
        UserVo user = getCasLoginUser();
        Long boId = Long.valueOf(user.getBoId());
        String name = StringUtils.defaultIfBlank(user.getName(), user.getLoginName());
        if (param != null && StringUtils.isBlank(param.getCustomerPhone())
            && StringUtils.isNotBlank(user.getPhone())) {
            param.setCustomerPhone(user.getPhone());
        }
        log.info("privatization open by={}, phone={}, scope={}/{}, product={}, isFree={}, trialDay={}",
            boId, param == null ? null : param.getCustomerPhone(),
            param == null ? null : param.getScopeType(),
            param == null ? null : param.getScopeId(),
            param == null ? null : param.getProductCode(),
            param == null ? null : param.getIsFree(),
            param == null ? null : param.getTrialDay());
        return privatizationOpenService.open(param, boId, name);
    }

    @PostMapping("/pageList")
    public SysResult<?> pageList(@RequestBody(required = false) ProductActivationPageParam param) {
        getLoginUserBoId();
        return privatizationOpenService.pageList(param);
    }

    @GetMapping("/detail")
    public SysResult<?> detail(@RequestParam("id") Long id) {
        getLoginUserBoId();
        return privatizationOpenService.detail(id);
    }

    @PutMapping("/status")
    public SysResult<?> status(@RequestBody ActivationStatusParam param) {
        Long boId = getLoginUserBoId();
        log.info("privatization status by={}, id={}, status={}",
            boId, param == null ? null : param.getId(), param == null ? null : param.getStatus());
        return privatizationOpenService.updateStatus(param, boId);
    }

    @PutMapping("/quota/save")
    public SysResult<?> saveQuota(@RequestBody QuotaConfigSaveParam param) {
        Long boId = getLoginUserBoId();
        log.info("privatization quota save by={}, activationId={}",
            boId, param == null ? null : param.getActivationId());
        return privatizationOpenService.saveQuota(param, boId);
    }

    @GetMapping("/{productActivationId}/quota-packages")
    public SysResult<?> listQuotaPackages(@PathVariable("productActivationId") Long productActivationId) {
        getLoginUserBoId();
        return privatizationOpenService.listQuotaPackages(productActivationId);
    }

    @PostMapping("/quota-packages")
    public SysResult<?> createQuotaPackage(@RequestBody QuotaPackageCreateParam param) {
        UserVo user = getCasLoginUser();
        Long boId = Long.valueOf(user.getBoId());
        String name = StringUtils.defaultIfBlank(user.getName(), user.getLoginName());
        log.info("privatization quota-package create by={}, productActivationId={}, scheme={}",
            boId, param == null ? null : param.getProductActivationId(),
            param == null ? null : param.getScheme());
        return privatizationOpenService.createQuotaPackage(param, boId, name);
    }

    @PutMapping("/quota-packages/{id}/limits")
    public SysResult<?> updateQuotaPackageLimits(@PathVariable("id") Long id,
                                                 @RequestBody QuotaPackageLimitsParam param) {
        Long boId = getLoginUserBoId();
        log.info("privatization quota-package limits by={}, packageId={}", boId, id);
        return privatizationOpenService.updateQuotaPackageLimits(id, param, boId);
    }

    @PutMapping("/quota-packages/{id}/status")
    public SysResult<?> updateQuotaPackageStatus(@PathVariable("id") Long id,
                                                 @RequestBody QuotaPackageStatusParam param) {
        Long boId = getLoginUserBoId();
        log.info("privatization quota-package status by={}, packageId={}, status={}",
            boId, id, param == null ? null : param.getStatus());
        return privatizationOpenService.updateQuotaPackageStatus(id, param, boId);
    }

    @GetMapping("/system-config")
    public SysResult<?> getSystemConfig(@RequestParam("productActivationId") Long productActivationId) {
        getLoginUserBoId();
        return privatizationOpenService.getSystemConfig(productActivationId);
    }

    @PutMapping("/system-config")
    public SysResult<?> saveSystemConfig(@RequestBody TenantSystemConfigSaveParam param) {
        UserVo user = getCasLoginUser();
        Long boId = Long.valueOf(user.getBoId());
        String name = StringUtils.defaultIfBlank(user.getName(), user.getLoginName());
        log.info("privatization system-config by={}, productActivationId={}, initHuman={}",
            boId, param == null ? null : param.getProductActivationId(),
            param == null ? null : param.getInitHuman());
        return privatizationOpenService.saveSystemConfig(param, boId, name);
    }

    /** 企业配置聚合输出（权限/数字人/属性开关/配额用量/开通记录） */
    @GetMapping("/enterprise-config")
    public SysResult<?> enterpriseConfig(@RequestParam(value = "productActivationId", required = false) Long productActivationId,
                                         @RequestParam(value = "scopeType", required = false) String scopeType,
                                         @RequestParam(value = "scopeId", required = false) String scopeId) {
        getLoginUserBoId();
        return privatizationOpenService.getEnterpriseConfig(productActivationId, scopeType, scopeId);
    }
}
