package com.fip.chatbot.usagequota.service.impl;

import com.alibaba.fastjson2.JSONObject;
import com.ctrip.framework.apollo.ConfigService;
import com.fip.chatbot.common.usercenter.ActionResult;
import com.fip.chatbot.common.usercenter.OrgDetail;
import com.fip.chatbot.common.usercenter.UserArchive;
import com.fip.chatbot.common.usercenter.UserDirectoryClient;
import com.fip.chatbot.digital.dao.DigitalHumanDao;
import com.fip.chatbot.digital.domain.DigitalHuman;
import com.fip.chatbot.enterprise.service.EnterpriseHumanService;
import com.fip.chatbot.enterprise.support.EnterpriseOrgContext;
import com.fip.chatbot.usagequota.UsageQuotaConstants;
import com.fip.chatbot.usagequota.client.AppMarketOpenFreeClient;
import com.fip.chatbot.usagequota.dao.OrgProductActivationDao;
import com.fip.chatbot.usagequota.dao.OrgTenantSystemConfigDao;
import com.fip.chatbot.usagequota.dao.OrgUsageActivationDao;
import com.fip.chatbot.usagequota.dao.OrgUsageQuotaConfigDao;
import com.fip.chatbot.usagequota.dao.OrgUsageQuotaPackageDao;
import com.fip.chatbot.usagequota.domain.OrgProductActivation;
import com.fip.chatbot.usagequota.domain.OrgTenantSystemConfig;
import com.fip.chatbot.usagequota.domain.OrgUsageActivation;
import com.fip.chatbot.usagequota.domain.OrgUsageQuotaConfig;
import com.fip.chatbot.usagequota.domain.OrgUsageQuotaPackage;
import com.fip.chatbot.usagequota.domain.param.ActivationStatusParam;
import com.fip.chatbot.usagequota.domain.param.PrivatizationOpenParam;
import com.fip.chatbot.usagequota.domain.param.ProductActivationPageParam;
import com.fip.chatbot.usagequota.domain.param.QuotaConfigItemParam;
import com.fip.chatbot.usagequota.domain.param.QuotaConfigSaveParam;
import com.fip.chatbot.usagequota.domain.param.QuotaPackageCreateParam;
import com.fip.chatbot.usagequota.domain.param.QuotaPackageLimitsParam;
import com.fip.chatbot.usagequota.domain.param.QuotaPackageStatusParam;
import com.fip.chatbot.usagequota.domain.param.TenantSystemConfigSaveParam;
import com.fip.chatbot.usagequota.domain.vo.EnterpriseConfigVo;
import com.fip.chatbot.usagequota.domain.vo.PrivatizationOpenResult;
import com.fip.chatbot.usagequota.domain.vo.ProductActivationDetailVo;
import com.fip.chatbot.usagequota.domain.vo.QuotaPackageVo;
import com.fip.chatbot.usagequota.service.PrivatizationOpenService;
import com.fip.chatbot.usagequota.service.UsageQuotaChecker;
import com.fip.chatbot.usagequota.support.AttrSwitchesHelper;
import com.fip.chatbot.usagequota.support.DefaultQuotaTemplates;
import com.fip.common.entity.SysResult;
import jakarta.annotation.Resource;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.UUID;

@Service
public class PrivatizationOpenServiceImpl implements PrivatizationOpenService {

    private static final Logger log = LoggerFactory.getLogger(PrivatizationOpenServiceImpl.class);

    @Resource
    private OrgProductActivationDao productActivationDao;
    @Resource
    private OrgUsageActivationDao usageActivationDao;
    @Resource
    private OrgUsageQuotaConfigDao quotaConfigDao;
    @Resource
    private OrgUsageQuotaPackageDao quotaPackageDao;
    @Resource
    private OrgTenantSystemConfigDao systemConfigDao;
    @Resource
    private EnterpriseHumanService enterpriseHumanService;
    @Resource
    private UserDirectoryClient userCenterClient;
    @Resource
    private DigitalHumanDao digitalHumanDao;
    @Resource
    private UsageQuotaChecker usageQuotaChecker;
    @Resource
    private AppMarketOpenFreeClient appMarketOpenFreeClient;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysResult<?> open(PrivatizationOpenParam param, Long operatorBoId, String operatorName) {
        String enrichErr = enrichEnterpriseParentGroup(param);
        if (enrichErr != null) {
            return SysResult.fail(enrichErr);
        }
        String err = validateOpen(param);
        if (err != null) {
            return SysResult.fail(err);
        }
        String productCode = resolveProductCode(param.getProductCode());
        OrgProductActivation exist = productActivationDao.selectByScopeAndProduct(
            param.getScopeType(), param.getScopeId().trim(), productCode);
        if (exist != null && Integer.valueOf(UsageQuotaConstants.STATUS_ACTIVE).equals(exist.getStatus())) {
            return SysResult.fail("该作用域已开通此产品，请勿重复开通");
        }

        Date now = new Date();
        Long boId = operatorBoId == null ? 0L : operatorBoId;
        String name = StringUtils.defaultString(operatorName);

        String marketErr = ensureAppMarketOrder(param, productCode, boId);
        if (marketErr != null) {
            return SysResult.fail(marketErr);
        }

        String externalOrderNo = StringUtils.isNotBlank(param.getExternalOrderNo())
            ? param.getExternalOrderNo().trim()
            : "LOCAL-" + UUID.randomUUID().toString().replace("-", "");

        int isFree = resolveIsFree(param.getIsFree());
        int trialDay = resolveTrialDay(isFree, param.getTrialDay());
        Date validUntil = resolveValidUntil(isFree, trialDay, now);
        Long customerId = parseCustomerIdLong(param.getCustomerId(), param.getCustomerPhone(), boId);

        OrgProductActivation product;
        if (exist != null) {
            product = exist;
            product.setScopeName(StringUtils.defaultString(param.getScopeName()));
            product.setParentGroupId(StringUtils.defaultString(param.getParentGroupId()));
            product.setProductName(StringUtils.defaultString(param.getProductName(), "大脑-only"));
            product.setMenuPackageId(StringUtils.defaultIfBlank(param.getMenuPackageId(),
                UsageQuotaConstants.MENU_PKG_BRAIN_ONLY));
            product.setExternalOrderNo(externalOrderNo);
            product.setIsFree(isFree);
            product.setTrialDay(trialDay);
            product.setValidUntil(validUntil);
            product.setCustomerId(customerId);
            product.setStatus(UsageQuotaConstants.STATUS_ACTIVE);
            product.setRemark(StringUtils.defaultString(param.getRemark()));
            product.setActivatedBy(boId);
            product.setActivatedByName(name);
            product.setActivatedAt(now);
            product.setUpdateBy(boId);
            product.setUpdateTime(now);
            productActivationDao.updateByPrimaryKeySelective(product);
        } else {
            product = new OrgProductActivation();
            product.setScopeType(param.getScopeType());
            product.setScopeId(param.getScopeId().trim());
            product.setScopeName(StringUtils.defaultString(param.getScopeName()));
            product.setParentGroupId(StringUtils.defaultString(param.getParentGroupId()));
            product.setProductCode(productCode);
            product.setProductName(StringUtils.defaultString(param.getProductName(), "大脑-only"));
            product.setMenuPackageId(StringUtils.defaultIfBlank(param.getMenuPackageId(),
                UsageQuotaConstants.MENU_PKG_BRAIN_ONLY));
            product.setExternalOrderNo(externalOrderNo);
            product.setIsFree(isFree);
            product.setTrialDay(trialDay);
            product.setValidUntil(validUntil);
            product.setCustomerId(customerId);
            product.setStatus(UsageQuotaConstants.STATUS_ACTIVE);
            product.setQuotaGrantStatus(UsageQuotaConstants.QUOTA_PENDING);
            product.setRemark(StringUtils.defaultString(param.getRemark()));
            product.setActivatedBy(boId);
            product.setActivatedByName(name);
            product.setActivatedAt(now);
            product.setCreateBy(boId);
            product.setUpdateBy(boId);
            product.setCreateTime(now);
            product.setUpdateTime(now);
            productActivationDao.insertSelective(product);
        }

        PrivatizationOpenResult result = new PrivatizationOpenResult();
        result.setProductActivation(product);

        // 新版权限默认不授额；也可用开通入参 grantQuota / 后续系统配置「配额开关」控制
        boolean legacy = AttrSwitchesHelper.isLegacy(
            StringUtils.defaultIfBlank(param.getPermissionMode(), UsageQuotaConstants.PERMISSION_LEGACY));
        boolean grantQuota = param.getGrantQuota() == null ? legacy : param.getGrantQuota();
        if (grantQuota) {
            try {
                grantOrRefreshQuota(product, param.getQuotaConfigs(), boId, name, now);
                product.setQuotaGrantStatus(UsageQuotaConstants.QUOTA_GRANTED);
                product.setUpdateBy(boId);
                product.setUpdateTime(now);
                productActivationDao.updateByPrimaryKeySelective(product);
            } catch (RuntimeException ex) {
                log.warn("开通授额失败，标记 PENDING_QUOTA, productActivationId={}", product.getId(), ex);
                product.setQuotaGrantStatus(UsageQuotaConstants.QUOTA_PENDING);
                productActivationDao.updateByPrimaryKeySelective(product);
            }
        } else {
            product.setQuotaGrantStatus("SKIPPED");
            product.setUpdateBy(boId);
            product.setUpdateTime(now);
            productActivationDao.updateByPrimaryKeySelective(product);
        }

        OrgUsageActivation usage = usageActivationDao.selectByProductActivationId(product.getId());
        result.setUsageActivation(usage);
        if (usage != null) {
            result.setQuotaConfigs(quotaConfigDao.selectByActivationId(usage.getId()));
        }

        OrgTenantSystemConfig sysCfg = ensureSystemConfigSkeleton(product, param, boId, now);
        result.setSystemConfig(sysCfg);
        return SysResult.success(result);
    }

    @Override
    public SysResult<?> pageList(ProductActivationPageParam param) {
        if (param == null) {
            param = new ProductActivationPageParam();
        }
        int total = productActivationDao.countByPage(param);
        List<OrgProductActivation> list = total > 0
            ? productActivationDao.selectByPage(param) : List.of();
        JSONObject page = new JSONObject(4);
        page.put("total", total);
        page.put("rows", list);
        // PageInfo.getPageNum() 是 SQL offset，对外返回页码用 getPageIndex()
        page.put("pageNum", param.getPageIndex());
        page.put("pageSize", param.getPageSize());
        return SysResult.success(page);
    }

    @Override
    public SysResult<?> detail(Long productActivationId) {
        if (productActivationId == null) {
            return SysResult.fail("开通主档 id 不能为空");
        }
        OrgProductActivation product = productActivationDao.selectByPrimaryKey(productActivationId);
        if (product == null) {
            return SysResult.fail("开通记录不存在");
        }
        ProductActivationDetailVo vo = new ProductActivationDetailVo();
        BeanUtils.copyProperties(product, vo);
        OrgUsageActivation usage = usageActivationDao.selectByProductActivationId(productActivationId);
        vo.setUsageActivation(usage);
        if (usage != null) {
            vo.setQuotaConfigs(quotaConfigDao.selectByActivationId(usage.getId()));
        }
        vo.setSystemConfig(systemConfigDao.selectByProductActivationId(productActivationId));
        return SysResult.success(vo);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysResult<?> updateStatus(ActivationStatusParam param, Long operatorBoId) {
        if (param == null || param.getId() == null || param.getStatus() == null) {
            return SysResult.fail("id / status 不能为空");
        }
        if (param.getStatus() != UsageQuotaConstants.STATUS_ACTIVE
            && param.getStatus() != UsageQuotaConstants.STATUS_INACTIVE) {
            return SysResult.fail("status 仅支持 0/1");
        }
        OrgProductActivation product = productActivationDao.selectByPrimaryKey(param.getId());
        if (product == null) {
            return SysResult.fail("开通记录不存在");
        }
        Long boId = operatorBoId == null ? 0L : operatorBoId;
        Date now = new Date();
        product.setStatus(param.getStatus());
        product.setUpdateBy(boId);
        product.setUpdateTime(now);
        productActivationDao.updateByPrimaryKeySelective(product);

        // 停用规格同步停控额与配额包；重新开启不同步自动开控额（避免误放量）
        if (param.getStatus() == UsageQuotaConstants.STATUS_INACTIVE) {
            usageActivationDao.updateStatusByProductActivationId(
                product.getId(), UsageQuotaConstants.STATUS_INACTIVE, boId);
            quotaPackageDao.updateStatusByProductActivationId(
                product.getId(), UsageQuotaConstants.STATUS_INACTIVE, boId);
        }
        return SysResult.success(productActivationDao.selectByPrimaryKey(product.getId()));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysResult<?> saveQuota(QuotaConfigSaveParam param, Long operatorBoId) {
        if (param == null) {
            return SysResult.fail("参数不能为空");
        }
        Long boId = operatorBoId == null ? 0L : operatorBoId;
        Date now = new Date();
        OrgUsageActivation usage = null;
        OrgProductActivation product = null;
        if (param.getActivationId() != null) {
            usage = usageActivationDao.selectByPrimaryKey(param.getActivationId());
            if (usage == null) {
                return SysResult.fail("用量开通不存在");
            }
            if (usage.getProductActivationId() != null && usage.getProductActivationId() > 0) {
                product = productActivationDao.selectByPrimaryKey(usage.getProductActivationId());
            }
        } else if (param.getProductActivationId() != null) {
            product = productActivationDao.selectByPrimaryKey(param.getProductActivationId());
            if (product == null) {
                return SysResult.fail("开通记录不存在");
            }
            usage = usageActivationDao.selectByProductActivationId(product.getId());
            if (usage == null) {
                usage = usageActivationDao.selectByScope(product.getScopeType(), product.getScopeId());
            }
        } else {
            return SysResult.fail("activationId 或 productActivationId 不能为空");
        }

        if (product != null) {
            OrgTenantSystemConfig sysCfg = systemConfigDao.selectByProductActivationId(product.getId());
            if (sysCfg != null && !AttrSwitchesHelper.isQuotaEnabled(sysCfg.getAttrSwitchesJson())) {
                return SysResult.fail("配额开关已关闭，无法授额");
            }
        } else if (usage.getProductActivationId() != null && usage.getProductActivationId() > 0) {
            OrgTenantSystemConfig sysCfg = systemConfigDao.selectByProductActivationId(usage.getProductActivationId());
            if (sysCfg != null && !AttrSwitchesHelper.isQuotaEnabled(sysCfg.getAttrSwitchesJson())) {
                return SysResult.fail("配额开关已关闭，无法授额");
            }
        }

        List<QuotaConfigItemParam> items = param.getConfigs();
        if (items == null || items.isEmpty()) {
            items = DefaultQuotaTemplates.trialDefaults();
        }
        String validate = validateQuotaItems(items);
        if (validate != null) {
            return SysResult.fail(validate);
        }
        if (usage == null) {
            if (product == null) {
                return SysResult.fail("无法创建用量开通");
            }
            grantOrRefreshQuota(product, items, boId, "", now);
            product.setQuotaGrantStatus(UsageQuotaConstants.QUOTA_GRANTED);
            product.setUpdateBy(boId);
            product.setUpdateTime(now);
            productActivationDao.updateByPrimaryKeySelective(product);
            usage = usageActivationDao.selectByProductActivationId(product.getId());
            return SysResult.success(usage == null ? List.of() : quotaConfigDao.selectByActivationId(usage.getId()));
        }
        replaceQuotaRows(usage, items, boId, now);
        if (usage.getProductActivationId() != null && usage.getProductActivationId() > 0) {
            OrgProductActivation p = productActivationDao.selectByPrimaryKey(usage.getProductActivationId());
            if (p != null) {
                p.setQuotaGrantStatus(UsageQuotaConstants.QUOTA_GRANTED);
                p.setUpdateBy(boId);
                p.setUpdateTime(now);
                productActivationDao.updateByPrimaryKeySelective(p);
            }
        }
        usage.setStatus(UsageQuotaConstants.STATUS_ACTIVE);
        usage.setUpdateBy(boId);
        usage.setUpdateTime(now);
        usageActivationDao.updateByPrimaryKeySelective(usage);
        return SysResult.success(quotaConfigDao.selectByActivationId(usage.getId()));
    }

    @Override
    public SysResult<?> listQuotaPackages(Long productActivationId) {
        if (productActivationId == null) {
            return SysResult.fail("productActivationId 不能为空");
        }
        OrgProductActivation product = productActivationDao.selectByPrimaryKey(productActivationId);
        if (product == null) {
            return SysResult.fail("开通记录不存在");
        }
        return SysResult.success(buildQuotaPackageVos(productActivationId));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysResult<?> createQuotaPackage(QuotaPackageCreateParam param, Long operatorBoId, String operatorName) {
        if (param == null || param.getProductActivationId() == null) {
            return SysResult.fail("productActivationId 不能为空");
        }
        String scheme = StringUtils.upperCase(StringUtils.trimToEmpty(param.getScheme()));
        if (!UsageQuotaConstants.SCHEME_REQUEST.equals(scheme)
            && !UsageQuotaConstants.SCHEME_TOKEN.equals(scheme)) {
            return SysResult.fail("scheme 仅支持 REQUEST / TOKEN");
        }
        if (param.getLimitValue() == null || param.getLimitValue() <= 0) {
            return SysResult.fail("配额硬上限 limitValue 必须 > 0");
        }
        if (param.getSoftLimit() != null && param.getSoftLimit() >= param.getLimitValue()) {
            return SysResult.fail("softLimit 须小于 limitValue");
        }
        String policy = StringUtils.defaultIfBlank(param.getPolicyOnExceed(), UsageQuotaConstants.POLICY_REJECT);
        if (!UsageQuotaConstants.POLICY_REJECT.equals(policy)
            && !UsageQuotaConstants.POLICY_NOTIFY_ONLY.equals(policy)) {
            return SysResult.fail("policyOnExceed 仅支持 REJECT / NOTIFY_ONLY");
        }
        String source = StringUtils.upperCase(StringUtils.defaultIfBlank(param.getSource(),
            UsageQuotaConstants.SOURCE_PLATFORM));
        if (!UsageQuotaConstants.SOURCE_PLATFORM.equals(source)
            && !UsageQuotaConstants.SOURCE_PURCHASE.equals(source)
            && !UsageQuotaConstants.SOURCE_TRIAL.equals(source)) {
            return SysResult.fail("source 仅支持 PLATFORM / PURCHASE / TRIAL");
        }

        OrgProductActivation product = productActivationDao.selectByPrimaryKey(param.getProductActivationId());
        if (product == null) {
            return SysResult.fail("开通记录不存在");
        }
        OrgTenantSystemConfig sysCfg = systemConfigDao.selectByProductActivationId(product.getId());
        if (sysCfg != null && !AttrSwitchesHelper.isQuotaEnabled(sysCfg.getAttrSwitchesJson())) {
            return SysResult.fail("配额开关已关闭，无法新建配额包");
        }

        Long boId = operatorBoId == null ? 0L : operatorBoId;
        String name = StringUtils.defaultString(operatorName);
        Date now = new Date();

        int priority;
        if (param.getPriority() != null && param.getPriority() > 0) {
            priority = param.getPriority();
        } else {
            Integer maxPriority = quotaPackageDao.selectMaxPriorityByScope(product.getScopeType(), product.getScopeId());
            priority = maxPriority == null
                ? UsageQuotaConstants.PACKAGE_PRIORITY_DEFAULT
                : maxPriority + UsageQuotaConstants.PACKAGE_PRIORITY_STEP;
        }

        OrgUsageQuotaPackage pkg = new OrgUsageQuotaPackage();
        pkg.setProductActivationId(product.getId());
        pkg.setScopeType(product.getScopeType());
        pkg.setScopeId(product.getScopeId());
        pkg.setScopeName(StringUtils.defaultString(product.getScopeName()));
        pkg.setParentGroupId(StringUtils.defaultString(product.getParentGroupId()));
        pkg.setScheme(scheme);
        pkg.setPriority(priority);
        pkg.setStatus(UsageQuotaConstants.STATUS_ACTIVE);
        pkg.setValidUntil(param.getValidUntil());
        pkg.setSource(source);
        pkg.setExternalOrderNo(StringUtils.defaultString(param.getExternalOrderNo()));
        pkg.setRemark(StringUtils.defaultString(param.getRemark()));
        pkg.setActivatedBy(boId);
        pkg.setActivatedByName(name);
        pkg.setActivatedAt(now);
        pkg.setCreateBy(boId);
        pkg.setUpdateBy(boId);
        pkg.setCreateTime(now);
        pkg.setUpdateTime(now);
        quotaPackageDao.insertSelective(pkg);

        String metricType = UsageQuotaConstants.SCHEME_REQUEST.equals(scheme)
            ? UsageQuotaConstants.METRIC_REQUEST_COUNT
            : UsageQuotaConstants.METRIC_TOKEN_TOTAL;
        QuotaConfigItemParam item = new QuotaConfigItemParam();
        item.setMetricType(metricType);
        item.setWindowKind(UsageQuotaConstants.WINDOW_TOTAL);
        item.setLimitValue(param.getLimitValue());
        item.setSoftLimit(param.getSoftLimit());
        item.setPolicyOnExceed(policy);
        item.setEnabled(param.getEnabled() == null || param.getEnabled());
        // activation_id 与 package_id 同值，便于新链路查询且兼容旧唯一键
        quotaConfigDao.insertSelective(DefaultQuotaTemplates.toEntity(
            item, pkg.getId(), pkg.getId(), pkg.getScopeType(), pkg.getScopeId(), boId, now));

        product.setQuotaGrantStatus(UsageQuotaConstants.QUOTA_GRANTED);
        product.setUpdateBy(boId);
        product.setUpdateTime(now);
        productActivationDao.updateByPrimaryKeySelective(product);

        List<OrgUsageQuotaConfig> configs = quotaConfigDao.selectByPackageId(pkg.getId());
        return SysResult.success(QuotaPackageVo.from(pkg, configs));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysResult<?> updateQuotaPackageLimits(Long packageId, QuotaPackageLimitsParam param, Long operatorBoId) {
        if (packageId == null) {
            return SysResult.fail("packageId 不能为空");
        }
        if (param == null) {
            return SysResult.fail("参数不能为空");
        }
        OrgUsageQuotaPackage pkg = quotaPackageDao.selectByPrimaryKey(packageId);
        if (pkg == null) {
            return SysResult.fail("配额包不存在");
        }
        List<OrgUsageQuotaConfig> configs = quotaConfigDao.selectByPackageId(packageId);
        OrgUsageQuotaConfig total = findTotalConfig(configs, pkg.getScheme());
        if (total == null) {
            return SysResult.fail("配额包缺少 TOTAL 配置行");
        }
        Long limitValue = param.getLimitValue() != null ? param.getLimitValue() : total.getLimitValue();
        if (limitValue == null || limitValue <= 0) {
            return SysResult.fail("配额硬上限 limitValue 必须 > 0");
        }
        Long softLimit = param.getSoftLimit() != null ? param.getSoftLimit() : total.getSoftLimit();
        if (softLimit != null && softLimit >= limitValue) {
            return SysResult.fail("softLimit 须小于 limitValue");
        }
        if (param.getPolicyOnExceed() != null) {
            String policy = param.getPolicyOnExceed().trim();
            if (!UsageQuotaConstants.POLICY_REJECT.equals(policy)
                && !UsageQuotaConstants.POLICY_NOTIFY_ONLY.equals(policy)) {
                return SysResult.fail("policyOnExceed 仅支持 REJECT / NOTIFY_ONLY");
            }
            total.setPolicyOnExceed(policy);
        }
        Long boId = operatorBoId == null ? 0L : operatorBoId;
        Date now = new Date();
        total.setLimitValue(limitValue);
        if (param.getSoftLimit() != null || softLimit != null) {
            total.setSoftLimit(softLimit);
        }
        if (param.getEnabled() != null) {
            total.setEnabled(param.getEnabled());
        }
        total.setUpdateBy(boId);
        total.setUpdateTime(now);
        quotaConfigDao.updateByPrimaryKeySelective(total);

        pkg.setUpdateBy(boId);
        pkg.setUpdateTime(now);
        quotaPackageDao.updateByPrimaryKeySelective(pkg);

        return SysResult.success(QuotaPackageVo.from(
            quotaPackageDao.selectByPrimaryKey(packageId),
            quotaConfigDao.selectByPackageId(packageId)));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysResult<?> updateQuotaPackageStatus(Long packageId, QuotaPackageStatusParam param, Long operatorBoId) {
        if (packageId == null || param == null || param.getStatus() == null) {
            return SysResult.fail("packageId / status 不能为空");
        }
        if (param.getStatus() != UsageQuotaConstants.STATUS_ACTIVE
            && param.getStatus() != UsageQuotaConstants.STATUS_INACTIVE) {
            return SysResult.fail("status 仅支持 0/1");
        }
        OrgUsageQuotaPackage pkg = quotaPackageDao.selectByPrimaryKey(packageId);
        if (pkg == null) {
            return SysResult.fail("配额包不存在");
        }
        Long boId = operatorBoId == null ? 0L : operatorBoId;
        Date now = new Date();
        pkg.setStatus(param.getStatus());
        pkg.setUpdateBy(boId);
        pkg.setUpdateTime(now);
        quotaPackageDao.updateByPrimaryKeySelective(pkg);
        return SysResult.success(QuotaPackageVo.from(
            quotaPackageDao.selectByPrimaryKey(packageId),
            quotaConfigDao.selectByPackageId(packageId)));
    }

    @Override
    public SysResult<?> getSystemConfig(Long productActivationId) {
        if (productActivationId == null) {
            return SysResult.fail("productActivationId 不能为空");
        }
        OrgTenantSystemConfig cfg = systemConfigDao.selectByProductActivationId(productActivationId);
        if (cfg == null) {
            return SysResult.fail("系统配置不存在，请先开通");
        }
        return SysResult.success(cfg);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysResult<?> saveSystemConfig(TenantSystemConfigSaveParam param, Long operatorBoId, String operatorName) {
        if (param == null || param.getProductActivationId() == null) {
            return SysResult.fail("productActivationId 不能为空");
        }
        OrgTenantSystemConfig cfg = systemConfigDao.selectByProductActivationId(param.getProductActivationId());
        if (cfg == null) {
            return SysResult.fail("系统配置不存在，请先开通");
        }
        OrgProductActivation product = productActivationDao.selectByPrimaryKey(param.getProductActivationId());
        if (product == null) {
            return SysResult.fail("开通记录不存在");
        }
        Long boId = operatorBoId == null ? 0L : operatorBoId;
        Date now = new Date();
        if (StringUtils.isNotBlank(param.getPermissionMode())) {
            cfg.setPermissionMode(param.getPermissionMode().trim());
        }
        if (StringUtils.isNotBlank(param.getAuthMode())) {
            cfg.setAuthMode(param.getAuthMode().trim());
        }
        if (StringUtils.isNotBlank(param.getDatahubMode())) {
            cfg.setDatahubMode(param.getDatahubMode().trim());
        }
        if (StringUtils.isNotBlank(param.getMetricsMode())) {
            cfg.setMetricsMode(param.getMetricsMode().trim());
        }
        if (param.getKbEngine() != null) {
            cfg.setKbEngine(param.getKbEngine());
        }
        if (param.getDataSpaceId() != null) {
            cfg.setDataSpaceId(param.getDataSpaceId());
        }
        if (param.getAttrSwitchesJson() != null) {
            JSONObject switches = AttrSwitchesHelper.parseOrDefault(param.getAttrSwitchesJson());
            if (Boolean.TRUE.equals(switches.getBoolean("knowledgeEnabled"))) {
                String kbType = AttrSwitchesHelper.normalizeKbType(switches.getString("kbType"));
                switches.put("kbType", kbType);
                cfg.setKbEngine(kbType);
            }
            if (!Boolean.TRUE.equals(switches.getBoolean("voiceEnabled"))) {
                switches.put("voiceType", null);
                switches.put("voiceId", null);
            }
            cfg.setAttrSwitchesJson(switches.toJSONString());
        }
        if (param.getRemark() != null) {
            cfg.setRemark(param.getRemark());
        }
        cfg.setUpdateBy(boId);
        cfg.setUpdateTime(now);
        systemConfigDao.updateByPrimaryKeySelective(cfg);

        if (Boolean.TRUE.equals(param.getInitHuman())) {
            initHumanIfNeeded(product, cfg, param.getHumanName(), boId, operatorName, now);
        }
        return SysResult.success(systemConfigDao.selectByProductActivationId(param.getProductActivationId()));
    }

    @Override
    public SysResult<?> getEnterpriseConfig(Long productActivationId, String scopeType, String scopeId) {
        OrgProductActivation product = null;
        if (productActivationId != null) {
            product = productActivationDao.selectByPrimaryKey(productActivationId);
        } else if (StringUtils.isNotBlank(scopeType) && StringUtils.isNotBlank(scopeId)) {
            product = findLatestActiveActivation(scopeType.trim(), scopeId.trim());
            if (product == null) {
                List<OrgProductActivation> list = productActivationDao.selectListByScope(scopeType.trim(), scopeId.trim());
                if (list != null && !list.isEmpty()) {
                    product = list.get(0);
                }
            }
        }
        if (product == null) {
            return SysResult.fail("开通记录不存在");
        }

        OrgTenantSystemConfig cfg = systemConfigDao.selectByProductActivationId(product.getId());
        EnterpriseConfigVo vo = new EnterpriseConfigVo();
        vo.setProductActivationId(product.getId());
        vo.setScopeType(product.getScopeType());
        vo.setScopeId(product.getScopeId());
        vo.setScopeName(product.getScopeName());
        vo.setParentGroupId(product.getParentGroupId());
        vo.setActivatedAt(product.getActivatedAt());
        vo.setExternalOrderNo(product.getExternalOrderNo());
        vo.setProductCode(product.getProductCode());
        vo.setProductName(product.getProductName());
        vo.setStatus(product.getStatus());
        vo.setQuotaGrantStatus(product.getQuotaGrantStatus());
        vo.setActivationRecords(productActivationDao.selectListByScope(product.getScopeType(), product.getScopeId()));

        if (cfg != null) {
            vo.setPermissionMode(cfg.getPermissionMode());
            vo.setAuthMode(cfg.getAuthMode());
            vo.setDatahubMode(cfg.getDatahubMode());
            vo.setMetricsMode(cfg.getMetricsMode());
            vo.setKbEngine(cfg.getKbEngine());
            vo.setHumanInitStatus(cfg.getHumanInitStatus());
            vo.setHumanId(cfg.getHumanId());
            vo.setAttrSwitches(AttrSwitchesHelper.parseOrDefault(cfg.getAttrSwitchesJson()));
            vo.setQuotaEnabled(AttrSwitchesHelper.isQuotaEnabled(cfg.getAttrSwitchesJson()));
            if (cfg.getHumanId() != null && cfg.getHumanId() > 0) {
                DigitalHuman human = digitalHumanDao.selectByPrimaryKey(cfg.getHumanId());
                if (human != null) {
                    vo.setHumanCode(human.getCode());
                    vo.setHumanName(human.getName());
                }
            }
        } else {
            vo.setPermissionMode(UsageQuotaConstants.PERMISSION_LEGACY);
            vo.setAttrSwitches(AttrSwitchesHelper.defaults());
            vo.setQuotaEnabled(true);
        }

        if (vo.isQuotaEnabled()) {
            List<QuotaPackageVo> packages = buildQuotaPackageVos(product.getId());
            vo.setQuotaPackages(packages);
            // 兼容旧字段：扁平化 TOTAL 用量；无包时回退旧 activation 配置
            List<EnterpriseConfigVo.QuotaUsageItem> usages = new ArrayList<>();
            if (packages != null && !packages.isEmpty()) {
                for (QuotaPackageVo pkg : packages) {
                    if (pkg.getConfigs() == null) {
                        continue;
                    }
                    for (QuotaPackageVo.ConfigUsageItem c : pkg.getConfigs()) {
                        EnterpriseConfigVo.QuotaUsageItem item = new EnterpriseConfigVo.QuotaUsageItem();
                        item.setMetricType(c.getMetricType());
                        item.setWindowKind(c.getWindowKind());
                        item.setLimitValue(c.getLimitValue());
                        item.setSoftLimit(c.getSoftLimit());
                        item.setPolicyOnExceed(c.getPolicyOnExceed());
                        item.setEnabled(c.getEnabled());
                        item.setUsedValue(c.getUsedValue());
                        item.setRemainValue(c.getRemainValue());
                        usages.add(item);
                    }
                }
            } else {
                OrgUsageActivation usage = usageActivationDao.selectByProductActivationId(product.getId());
                if (usage == null) {
                    usage = usageActivationDao.selectByScope(product.getScopeType(), product.getScopeId());
                }
                if (usage != null) {
                    List<OrgUsageQuotaConfig> quotas = quotaConfigDao.selectByActivationId(usage.getId());
                    if (quotas != null) {
                        for (OrgUsageQuotaConfig q : quotas) {
                            usages.add(EnterpriseConfigVo.QuotaUsageItem.from(q, 0L));
                        }
                    }
                }
            }
            vo.setQuotaUsages(usages);
        }
        return SysResult.success(vo);
    }

    @Override
    public SysResult<?> getConfigBySelectedEnterprise(String enterpriseId, String groupId) {
        if (StringUtils.isBlank(enterpriseId) || "0".equals(enterpriseId.trim())) {
            return SysResult.fail("enterpriseId 不能为空");
        }
        OrgProductActivation product = resolveActiveProductActivation(enterpriseId, groupId);
        if (product == null) {
            return SysResult.fail("当前企业未开通或已停用");
        }
        return getEnterpriseConfig(product.getId(), null, null);
    }

    @Override
    public String resolvePermissionMode(String enterpriseId, String groupId) {
        OrgProductActivation product = resolveActiveProductActivation(enterpriseId, groupId);
        if (product == null) {
            return UsageQuotaConstants.PERMISSION_LEGACY;
        }
        OrgTenantSystemConfig cfg = systemConfigDao.selectByProductActivationId(product.getId());
        if (cfg == null || StringUtils.isBlank(cfg.getPermissionMode())) {
            return UsageQuotaConstants.PERMISSION_LEGACY;
        }
        return cfg.getPermissionMode().trim();
    }

    @Override
    public boolean isDataSpacePermission(String enterpriseId, String groupId) {
        OrgProductActivation product = resolveActiveProductActivation(enterpriseId, groupId);
        if (product == null) {
            // 未走开通台的企业：保持历史行为（仍可调 ApiSet），避免影响存量环境
            return true;
        }
        return !AttrSwitchesHelper.isLegacy(resolvePermissionMode(enterpriseId, groupId));
    }

    /**
     * 企业开通优先，其次集团开通；与 {@link #getConfigBySelectedEnterprise} 命中规则一致。
     */
    private OrgProductActivation resolveActiveProductActivation(String enterpriseId, String groupId) {
        if (StringUtils.isBlank(enterpriseId) || "0".equals(enterpriseId.trim())) {
            return null;
        }
        OrgProductActivation product = findLatestActiveActivation(
            UsageQuotaConstants.SCOPE_ENTERPRISE, enterpriseId.trim());
        if (product == null && StringUtils.isNotBlank(groupId) && !"0".equals(groupId.trim())) {
            product = findLatestActiveActivation(UsageQuotaConstants.SCOPE_GROUP, groupId.trim());
        }
        return product;
    }

    /** 同作用域最新一条有效开通（status=1 且未过期） */
    private OrgProductActivation findLatestActiveActivation(String scopeType, String scopeId) {
        List<OrgProductActivation> list = productActivationDao.selectListByScope(scopeType, scopeId);
        if (list == null || list.isEmpty()) {
            return null;
        }
        Date now = new Date();
        for (OrgProductActivation row : list) {
            if (row != null && Integer.valueOf(UsageQuotaConstants.STATUS_ACTIVE).equals(row.getStatus())
                && !isProductExpired(row, now)) {
                return row;
            }
        }
        return null;
    }

    private static boolean isProductExpired(OrgProductActivation row, Date now) {
        if (row == null || row.getValidUntil() == null) {
            return false;
        }
        return row.getValidUntil().before(now);
    }

    private static int resolveIsFree(Integer isFree) {
        if (isFree == null) {
            return UsageQuotaConstants.PRODUCT_IS_FREE;
        }
        return isFree == 0 ? UsageQuotaConstants.PRODUCT_NOT_FREE : UsageQuotaConstants.PRODUCT_IS_FREE;
    }

    private static int resolveTrialDay(int isFree, Integer trialDay) {
        if (isFree == UsageQuotaConstants.PRODUCT_IS_FREE) {
            return 0;
        }
        if (trialDay == null || trialDay < 1) {
            return UsageQuotaConstants.APP_MARKET_DEFAULT_TRIAL_DAY;
        }
        return trialDay;
    }

    /**
     * 有效期：免费永久（null）；计期为开通日起含当日共 trialDay 天，截止日 23:59:59。
     */
    private static Date resolveValidUntil(int isFree, int trialDay, Date from) {
        if (isFree == UsageQuotaConstants.PRODUCT_IS_FREE || trialDay < 1) {
            return null;
        }
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.setTime(from == null ? new Date() : from);
        c.set(java.util.Calendar.HOUR_OF_DAY, 23);
        c.set(java.util.Calendar.MINUTE, 59);
        c.set(java.util.Calendar.SECOND, 59);
        c.set(java.util.Calendar.MILLISECOND, 0);
        c.add(java.util.Calendar.DAY_OF_MONTH, trialDay - 1);
        return c.getTime();
    }

    private Long parseCustomerIdLong(String customerId, String customerPhone, Long operatorBoId) {
        String resolved = resolveCustomerId(customerId, customerPhone, operatorBoId);
        if (StringUtils.isBlank(resolved)) {
            return 0L;
        }
        try {
            return Long.parseLong(resolved.trim());
        } catch (NumberFormatException ex) {
            log.warn("customerId 非数字: {}", resolved);
            return 0L;
        }
    }

    private List<QuotaPackageVo> buildQuotaPackageVos(Long productActivationId) {
        List<OrgUsageQuotaPackage> packages = quotaPackageDao.selectByProductActivationId(productActivationId);
        List<QuotaPackageVo> result = new ArrayList<>();
        if (packages == null || packages.isEmpty()) {
            return result;
        }
        for (OrgUsageQuotaPackage pkg : packages) {
            List<OrgUsageQuotaConfig> configs = quotaConfigDao.selectByPackageId(pkg.getId());
            QuotaPackageVo vo = QuotaPackageVo.from(pkg, configs);
            // 关闭包也回填 Redis 已用量（历史保留）；校验时不选 status=0
            if (vo.getConfigs() != null) {
                for (QuotaPackageVo.ConfigUsageItem c : vo.getConfigs()) {
                    long used = usageQuotaChecker.getPackageUsed(pkg.getId(), c.getMetricType());
                    long limit = c.getLimitValue() == null ? 0L : c.getLimitValue();
                    c.setUsedValue(used);
                    c.setRemainValue(Math.max(0L, limit - used));
                }
            }
            result.add(vo);
        }
        return result;
    }

    private static OrgUsageQuotaConfig findTotalConfig(List<OrgUsageQuotaConfig> configs, String scheme) {
        if (configs == null || configs.isEmpty()) {
            return null;
        }
        String metric = UsageQuotaConstants.SCHEME_TOKEN.equals(scheme)
            ? UsageQuotaConstants.METRIC_TOKEN_TOTAL
            : UsageQuotaConstants.METRIC_REQUEST_COUNT;
        for (OrgUsageQuotaConfig cfg : configs) {
            if (metric.equals(cfg.getMetricType())
                && UsageQuotaConstants.WINDOW_TOTAL.equals(cfg.getWindowKind())) {
                return cfg;
            }
        }
        for (OrgUsageQuotaConfig cfg : configs) {
            if (UsageQuotaConstants.WINDOW_TOTAL.equals(cfg.getWindowKind())) {
                return cfg;
            }
        }
        return configs.get(0);
    }

    private void grantOrRefreshQuota(OrgProductActivation product, List<QuotaConfigItemParam> custom,
                                     Long boId, String operatorName, Date now) {
        List<QuotaConfigItemParam> items = (custom == null || custom.isEmpty())
            ? DefaultQuotaTemplates.trialDefaults() : custom;
        String validate = validateQuotaItems(items);
        if (validate != null) {
            throw new IllegalArgumentException(validate);
        }

        OrgUsageActivation usage = usageActivationDao.selectByScope(product.getScopeType(), product.getScopeId());
        if (usage == null) {
            usage = new OrgUsageActivation();
            usage.setProductActivationId(product.getId());
            usage.setScopeType(product.getScopeType());
            usage.setScopeId(product.getScopeId());
            usage.setScopeName(product.getScopeName());
            usage.setParentGroupId(product.getParentGroupId());
            usage.setProductCode(product.getProductCode());
            usage.setExternalOrderNo(product.getExternalOrderNo());
            usage.setStatus(UsageQuotaConstants.STATUS_ACTIVE);
            usage.setRemark("");
            usage.setActivatedBy(boId);
            usage.setActivatedByName(operatorName);
            usage.setActivatedAt(now);
            usage.setCreateBy(boId);
            usage.setUpdateBy(boId);
            usage.setCreateTime(now);
            usage.setUpdateTime(now);
            usageActivationDao.insertSelective(usage);
        } else {
            usage.setProductActivationId(product.getId());
            usage.setScopeName(product.getScopeName());
            usage.setParentGroupId(product.getParentGroupId());
            usage.setProductCode(product.getProductCode());
            usage.setExternalOrderNo(product.getExternalOrderNo());
            usage.setStatus(UsageQuotaConstants.STATUS_ACTIVE);
            usage.setUpdateBy(boId);
            usage.setUpdateTime(now);
            usageActivationDao.updateByPrimaryKeySelective(usage);
        }
        replaceQuotaRows(usage, items, boId, now);
    }

    private void replaceQuotaRows(OrgUsageActivation usage, List<QuotaConfigItemParam> items,
                                  Long boId, Date now) {
        quotaConfigDao.deleteByActivationId(usage.getId());
        for (QuotaConfigItemParam item : items) {
            quotaConfigDao.insertSelective(
                DefaultQuotaTemplates.toEntity(item, usage.getId(), usage.getScopeType(), usage.getScopeId(), boId, now));
        }
    }

    private OrgTenantSystemConfig ensureSystemConfigSkeleton(OrgProductActivation product,
                                                             PrivatizationOpenParam param,
                                                             Long boId, Date now) {
        OrgTenantSystemConfig cfg = systemConfigDao.selectByProductActivationId(product.getId());
        if (cfg != null) {
            return cfg;
        }
        cfg = new OrgTenantSystemConfig();
        cfg.setProductActivationId(product.getId());
        cfg.setScopeType(product.getScopeType());
        cfg.setScopeId(product.getScopeId());
        cfg.setPermissionMode(StringUtils.defaultIfBlank(param.getPermissionMode(),
            UsageQuotaConstants.PERMISSION_LEGACY));
        cfg.setAuthMode(StringUtils.defaultIfBlank(param.getAuthMode(), "CAS"));
        cfg.setDatahubMode(StringUtils.defaultIfBlank(param.getDatahubMode(), "off"));
        cfg.setMetricsMode(StringUtils.defaultIfBlank(param.getMetricsMode(), "off"));
        cfg.setKbEngine(StringUtils.defaultString(param.getKbEngine(), AttrSwitchesHelper.KB_ZSK));
        cfg.setDataSpaceId(StringUtils.defaultString(param.getDataSpaceId()));
        cfg.setAttrSwitchesJson(StringUtils.isNotBlank(param.getAttrSwitchesJson())
            ? AttrSwitchesHelper.parseOrDefault(param.getAttrSwitchesJson()).toJSONString()
            : AttrSwitchesHelper.defaultsJson());
        cfg.setHumanInitStatus(UsageQuotaConstants.HUMAN_INIT_PENDING);
        cfg.setHumanId(0L);
        cfg.setRemark("");
        cfg.setCreateBy(boId);
        cfg.setUpdateBy(boId);
        cfg.setCreateTime(now);
        cfg.setUpdateTime(now);
        systemConfigDao.insertSelective(cfg);
        return cfg;
    }

    private void initHumanIfNeeded(OrgProductActivation product, OrgTenantSystemConfig cfg,
                                   String humanName, Long boId, String operatorName, Date now) {
        if (!UsageQuotaConstants.SCOPE_ENTERPRISE.equals(product.getScopeType())) {
            cfg.setHumanInitStatus(UsageQuotaConstants.HUMAN_INIT_FAILED);
            cfg.setRemark("集团作用域不初始化企业数字人");
            cfg.setUpdateBy(boId);
            cfg.setUpdateTime(now);
            systemConfigDao.updateByPrimaryKeySelective(cfg);
            return;
        }
        try {
            Long enterpriseId = Long.valueOf(product.getScopeId());
            Long groupId = StringUtils.isNotBlank(product.getParentGroupId())
                ? Long.valueOf(product.getParentGroupId()) : 0L;
            EnterpriseOrgContext org = new EnterpriseOrgContext(enterpriseId, groupId, null, null, null);
            SysResult<?> initResult = enterpriseHumanService.init(org, humanName, boId, operatorName);
            if (initResult == null || initResult.isFail()) {
                cfg.setHumanInitStatus(UsageQuotaConstants.HUMAN_INIT_FAILED);
                cfg.setRemark(initResult == null ? "数字人初始化失败" : StringUtils.defaultString(initResult.getMsg()));
            } else {
                cfg.setHumanInitStatus(UsageQuotaConstants.HUMAN_INIT_DONE);
                Object data = initResult.getData();
                if (data instanceof DigitalHuman human && human.getId() != null) {
                    cfg.setHumanId(human.getId());
                }
                cfg.setRemark("");
            }
        } catch (RuntimeException ex) {
            log.warn("系统配置-数字人初始化异常 productActivationId={}", product.getId(), ex);
            cfg.setHumanInitStatus(UsageQuotaConstants.HUMAN_INIT_FAILED);
            cfg.setRemark(StringUtils.abbreviate(ex.getMessage(), 200));
        }
        cfg.setUpdateBy(boId);
        cfg.setUpdateTime(now);
        systemConfigDao.updateByPrimaryKeySelective(cfg);
    }

    /**
     * 调应用市场内网 openfree.manage，回填 externalOrderNo。
     * 已有外部单号或显式 {@code callAppMarket=false} 时跳过。
     *
     * @return 错误文案；null 表示可继续落本地主档
     */
    private String ensureAppMarketOrder(PrivatizationOpenParam param, String productCode, Long operatorBoId) {
        if (param == null) {
            return "开通参数不能为空";
        }
        if (StringUtils.isNotBlank(param.getExternalOrderNo())) {
            return null;
        }
        if (Boolean.FALSE.equals(param.getCallAppMarket())) {
            return null;
        }
        String customerId = resolveCustomerId(param.getCustomerId(), param.getCustomerPhone(), operatorBoId);
        if (StringUtils.isBlank(customerId)) {
            return "无法解析开通人 customerId：请选择开通人或传入手机号";
        }
        int openType = resolveOpenType(param);
        AppMarketOpenFreeClient.OpenFreeRequest req = new AppMarketOpenFreeClient.OpenFreeRequest();
        req.setNumericalOrder(productCode);
        req.setPriceMode(param.getPriceMode());
        req.setEnterpriseId(param.getScopeId().trim());
        req.setCustomerId(customerId);
        req.setOpenType(openType);
        req.setIsFree(param.getIsFree() == null ? 1 : param.getIsFree());
        req.setTrialDay(param.getTrialDay());
        AppMarketOpenFreeClient.OpenFreeResult market = appMarketOpenFreeClient.openFree(req);
        if (market == null || !market.isSuccess()) {
            return market == null ? "应用市场开通失败" : StringUtils.defaultIfBlank(market.getMsg(), "应用市场开通失败");
        }
        param.setExternalOrderNo(market.getExternalOrderNo());
        return null;
    }

    /**
     * 开通人：优先入参 customerId → 手机号查用户中心 → 回退操作人 boId。
     */
    private String resolveCustomerId(String customerId, String customerPhone, Long operatorBoId) {
        if (StringUtils.isNotBlank(customerId)) {
            return customerId.trim();
        }
        String phone = StringUtils.trimToEmpty(customerPhone);
        if (StringUtils.isNotBlank(phone)) {
            try {
                ActionResult<UserArchive> ar = userCenterClient.findByAuthorizedPhone(phone);
                if (ar != null && ar.getData() != null && ar.getData().getId() != null) {
                    return String.valueOf(ar.getData().getId());
                }
                log.warn("findByAuthorizedPhone 未命中 phone={}", phone);
            } catch (RuntimeException ex) {
                log.warn("findByAuthorizedPhone 异常 phone={}", phone, ex);
            }
        }
        if (operatorBoId != null && operatorBoId > 0) {
            return String.valueOf(operatorBoId);
        }
        return null;
    }

    /**
     * OpenType 须与开通对象一致：企业/集团规格 → 0；显式个人 → 1。
     */
    private static int resolveOpenType(PrivatizationOpenParam param) {
        if (param.getOpenType() != null) {
            return param.getOpenType();
        }
        // 当前开通台仅 GROUP / ENTERPRISE，产品规格为企业范围时固定 0
        return UsageQuotaConstants.APP_MARKET_OPEN_TYPE_ENTERPRISE;
    }

    /**
     * 企业开通：所属集团必填。若未传则从用户中心 OrgDetail.groupId 补齐；仍无则拒绝。
     */
    private String enrichEnterpriseParentGroup(PrivatizationOpenParam param) {
        if (param == null || !UsageQuotaConstants.SCOPE_ENTERPRISE.equals(param.getScopeType())) {
            return null;
        }
        if (StringUtils.isBlank(param.getScopeId())) {
            return null;
        }
        String parent = StringUtils.trimToEmpty(param.getParentGroupId());
        if (StringUtils.isNotBlank(parent) && !"0".equals(parent)) {
            param.setParentGroupId(parent);
            return null;
        }
        try {
            long orgId = Long.parseLong(param.getScopeId().trim());
            ActionResult<OrgDetail> result = userCenterClient.getOrgDetail(orgId);
            if (result == null || result.getData() == null) {
                return "企业开通须记录所属集团：用户中心未查到该企业";
            }
            long groupId = result.getData().getGroupId();
            if (groupId <= 0) {
                return "企业开通须记录所属集团：用户中心未返回有效 groupId";
            }
            param.setParentGroupId(String.valueOf(groupId));
            if (StringUtils.isBlank(param.getScopeName()) && StringUtils.isNotBlank(result.getData().getName())) {
                param.setScopeName(result.getData().getName());
            }
            log.info("enterprise open filled parentGroupId={} from user-center, enterpriseId={}",
                groupId, param.getScopeId());
            return null;
        } catch (NumberFormatException ex) {
            return "企业开通须记录所属集团：企业ID无效";
        } catch (RuntimeException ex) {
            log.warn("fill parentGroupId from user-center failed, enterpriseId={}", param.getScopeId(), ex);
            return "企业开通须记录所属集团：用户中心查询失败，请显式传入 parentGroupId";
        }
    }

    private static String validateOpen(PrivatizationOpenParam param) {
        if (param == null) {
            return "开通参数不能为空";
        }
        if (!UsageQuotaConstants.SCOPE_GROUP.equals(param.getScopeType())
            && !UsageQuotaConstants.SCOPE_ENTERPRISE.equals(param.getScopeType())) {
            return "scopeType 仅支持 GROUP / ENTERPRISE";
        }
        if (StringUtils.isBlank(param.getScopeId())) {
            return "scopeId 不能为空";
        }
        if (UsageQuotaConstants.SCOPE_ENTERPRISE.equals(param.getScopeType())) {
            String parent = StringUtils.trimToEmpty(param.getParentGroupId());
            if (StringUtils.isBlank(parent) || "0".equals(parent)) {
                return "企业开通须传有效 parentGroupId（所属集团，企业必有归属）";
            }
        }
        return null;
    }

    private static String validateQuotaItems(List<QuotaConfigItemParam> items) {
        for (QuotaConfigItemParam item : items) {
            if (item == null || StringUtils.isBlank(item.getMetricType()) || StringUtils.isBlank(item.getWindowKind())) {
                return "配额行 metricType / windowKind 不能为空";
            }
            if (item.getLimitValue() == null || item.getLimitValue() <= 0) {
                return "配额硬上限 limitValue 必须 > 0";
            }
            if (item.getSoftLimit() != null && item.getSoftLimit() >= item.getLimitValue()) {
                return "softLimit 须小于 limitValue";
            }
        }
        return null;
    }

    private static String resolveProductCode(String productCode) {
        if (StringUtils.isNotBlank(productCode)) {
            return productCode.trim();
        }
        return ConfigService.getAppConfig().getProperty(
            UsageQuotaConstants.APOLLO_DEFAULT_PRODUCT_CODE,
            UsageQuotaConstants.DEFAULT_PRODUCT_CODE);
    }
}
