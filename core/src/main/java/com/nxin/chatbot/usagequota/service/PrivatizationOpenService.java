package com.nxin.chatbot.usagequota.service;

import com.nxin.chatbot.usagequota.domain.param.ActivationStatusParam;
import com.nxin.chatbot.usagequota.domain.param.PrivatizationOpenParam;
import com.nxin.chatbot.usagequota.domain.param.ProductActivationPageParam;
import com.nxin.chatbot.usagequota.domain.param.QuotaConfigSaveParam;
import com.nxin.chatbot.usagequota.domain.param.QuotaPackageCreateParam;
import com.nxin.chatbot.usagequota.domain.param.QuotaPackageLimitsParam;
import com.nxin.chatbot.usagequota.domain.param.QuotaPackageStatusParam;
import com.nxin.chatbot.usagequota.domain.param.TenantSystemConfigSaveParam;
import com.nxin.common.entity.SysResult;

/**
 * 平台端开通编排：产品开通 → 授额 → 系统配置。
 */
public interface PrivatizationOpenService {

    /** ①+默认②+③骨架；产品 ID 默认 2608060929265766701 */
    SysResult<?> open(PrivatizationOpenParam param, Long operatorBoId, String operatorName);

    SysResult<?> pageList(ProductActivationPageParam param);

    SysResult<?> detail(Long productActivationId);

    /** 停用同步停控额；重开仅产品主档，控额需另行授额/启停 */
    SysResult<?> updateStatus(ActivationStatusParam param, Long operatorBoId);

    /** 对已开通记录补授额 / 改配额行（旧接口，兼容保留） */
    SysResult<?> saveQuota(QuotaConfigSaveParam param, Long operatorBoId);

    /** 多配额包列表（含 TOTAL 配置，used=0） */
    SysResult<?> listQuotaPackages(Long productActivationId);

    /** 新建配额包 + TOTAL 配置行 */
    SysResult<?> createQuotaPackage(QuotaPackageCreateParam param, Long operatorBoId, String operatorName);

    /** 仅更新限额行；禁止改 scheme */
    SysResult<?> updateQuotaPackageLimits(Long packageId, QuotaPackageLimitsParam param, Long operatorBoId);

    /** 关闭/重开；重开不可改 scheme */
    SysResult<?> updateQuotaPackageStatus(Long packageId, QuotaPackageStatusParam param, Long operatorBoId);

    SysResult<?> getSystemConfig(Long productActivationId);

    SysResult<?> saveSystemConfig(TenantSystemConfigSaveParam param, Long operatorBoId, String operatorName);

    /**
     * 企业配置输出：数字人 code、权限版本、属性开关、配额用量、开通记录。
     * 优先 productActivationId；否则按 scopeType+scopeId 取最新有效开通。
     */
    /**
     * 管理端企业配置聚合。
     */
    SysResult<?> getEnterpriseConfig(Long productActivationId, String scopeType, String scopeId);

    /**
     * 用户端：按当前选中企业拉取最新有效开通配置（不依赖 BizEnv Token）。
     * 优先企业开通，其次可选集团开通。
     */
    SysResult<?> getConfigBySelectedEnterprise(String enterpriseId, String groupId);

    /**
     * 解析当前企业有效开通的权限模式；无开通记录时默认 {@code legacy}。
     *
     * @see com.nxin.chatbot.usagequota.UsageQuotaConstants#PERMISSION_LEGACY
     * @see com.nxin.chatbot.usagequota.UsageQuotaConstants#PERMISSION_DATA_SPACE
     */
    String resolvePermissionMode(String enterpriseId, String groupId);

    /** 是否为新版数据空间权限（{@code data-space}），对话侧据此决定是否走 ApiSet / PDPI 数据集。 */
    boolean isDataSpacePermission(String enterpriseId, String groupId);
}
