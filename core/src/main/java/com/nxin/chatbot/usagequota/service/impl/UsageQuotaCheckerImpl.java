package com.nxin.chatbot.usagequota.service.impl;

import com.nxin.chatbot.usagequota.UsageQuotaConstants;
import com.nxin.chatbot.usagequota.dao.OrgTenantSystemConfigDao;
import com.nxin.chatbot.usagequota.dao.OrgUsageQuotaConfigDao;
import com.nxin.chatbot.usagequota.dao.OrgUsageQuotaPackageDao;
import com.nxin.chatbot.usagequota.domain.OrgTenantSystemConfig;
import com.nxin.chatbot.usagequota.domain.OrgUsageQuotaConfig;
import com.nxin.chatbot.usagequota.domain.OrgUsageQuotaPackage;
import com.nxin.chatbot.usagequota.domain.vo.UsageQuotaCheckResult;
import com.nxin.chatbot.usagequota.service.UsageQuotaChecker;
import com.nxin.chatbot.usagequota.support.AttrSwitchesHelper;
import com.nxin.chatbot.usagequota.support.UsageQuotaUsageStore;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * 多配额包瀑布校验 / 扣减。
 * <ul>
 *   <li>候选：status=1 且未过期；关闭包不参与</li>
 *   <li>用量：Redis 按 packageId 分桶；关闭后 key 保留</li>
 *   <li>attr_switches.quotaEnabled=false → 整开通不参与</li>
 * </ul>
 */
@Slf4j
@Service
public class UsageQuotaCheckerImpl implements UsageQuotaChecker {

    @Value("${chatbot.usage-quota.enabled:true}")
    private boolean globalEnabled;

    @Resource
    private OrgUsageQuotaPackageDao quotaPackageDao;
    @Resource
    private OrgUsageQuotaConfigDao quotaConfigDao;
    @Resource
    private OrgTenantSystemConfigDao systemConfigDao;
    @Resource
    private UsageQuotaUsageStore usageStore;

    @Override
    public UsageQuotaCheckResult checkAndConsumeRequest(String enterpriseId, String groupId) {
        if (!globalEnabled) {
            return UsageQuotaCheckResult.pass();
        }
        // Token 已触硬限则阻断新提问（当次已产生的回复不回滚）
        UsageQuotaCheckResult tokenGate = checkHardExhausted(
            enterpriseId, groupId, UsageQuotaConstants.SCHEME_TOKEN, UsageQuotaConstants.METRIC_TOKEN_TOTAL);
        if (tokenGate.isRejected()) {
            return tokenGate;
        }
        return consumeWaterfall(
            enterpriseId, groupId,
            UsageQuotaConstants.SCHEME_REQUEST,
            UsageQuotaConstants.METRIC_REQUEST_COUNT,
            1L,
            true);
    }

    @Override
    public void recordTokenUsage(String enterpriseId, String groupId, long tokenDelta) {
        if (!globalEnabled || tokenDelta <= 0) {
            return;
        }
        UsageQuotaCheckResult r = consumeWaterfall(
            enterpriseId, groupId,
            UsageQuotaConstants.SCHEME_TOKEN,
            UsageQuotaConstants.METRIC_TOKEN_TOTAL,
            tokenDelta,
            false);
        if (r.isNotified()) {
            log.warn("[usage-quota] token soft/notify enterprise={} group={} msg={}",
                enterpriseId, groupId, r.getMessage());
        }
        if (r.isRejected()) {
            // 事后累加：仍尽量记入溢出桶（最后一包），仅打日志
            log.warn("[usage-quota] token exceeded after reply enterprise={} group={} msg={}",
                enterpriseId, groupId, r.getMessage());
        }
    }

    @Override
    public long getPackageUsed(Long packageId, String metricType) {
        return usageStore.getUsed(packageId, metricType);
    }

    /**
     * @param rejectOnExceed true=请求预占（可拒）；false=Token 事后（尽量写入，超额记日志）
     */
    private UsageQuotaCheckResult consumeWaterfall(String enterpriseId, String groupId,
                                                   String scheme, String metric,
                                                   long delta, boolean rejectOnExceed) {
        List<Candidate> candidates = loadCandidates(enterpriseId, groupId, scheme, metric);
        if (candidates.isEmpty()) {
            return UsageQuotaCheckResult.pass();
        }

        long remaining = delta;
        Long firstHit = null;
        boolean softHit = false;
        Candidate last = null;
        List<long[]> takes = new ArrayList<>(); // [packageId, take]

        for (Candidate c : candidates) {
            last = c;
            long used = usageStore.getUsed(c.packageId, metric);
            long hard = c.limitValue == null ? Long.MAX_VALUE : c.limitValue;
            long capacity = Math.max(0L, hard - used);
            if (capacity <= 0) {
                continue;
            }
            long take = Math.min(capacity, remaining);
            long after = usageStore.incrBy(c.packageId, metric, take);
            takes.add(new long[]{c.packageId, take});
            if (firstHit == null) {
                firstHit = c.packageId;
            }
            if (c.softLimit != null && after > c.softLimit) {
                softHit = true;
            }
            remaining -= take;
            if (remaining <= 0) {
                break;
            }
        }

        if (remaining <= 0) {
            if (softHit) {
                return UsageQuotaCheckResult.passNotify("用量已超过软阈值", firstHit);
            }
            UsageQuotaCheckResult ok = UsageQuotaCheckResult.pass();
            ok.setHitPackageId(firstHit);
            return ok;
        }

        // 仍有剩余：全包硬限已满
        boolean anyReject = candidates.stream()
            .anyMatch(c -> UsageQuotaConstants.POLICY_REJECT.equals(c.policyOnExceed));
        if (rejectOnExceed && anyReject) {
            for (long[] t : takes) {
                usageStore.decrBy(t[0], metric, t[1]);
            }
            return UsageQuotaCheckResult.reject(rejectMessage(scheme));
        }

        // NOTIFY_ONLY 或事后 Token：溢出记到最后一包
        if (last != null && remaining > 0) {
            usageStore.incrBy(last.packageId, metric, remaining);
            if (firstHit == null) {
                firstHit = last.packageId;
            }
        }
        return UsageQuotaCheckResult.passNotify(
            rejectOnExceed ? "用量已超限（仅通知）" : "Token 用量已超限（当次仍放行）",
            firstHit);
    }

    private UsageQuotaCheckResult checkHardExhausted(String enterpriseId, String groupId,
                                                     String scheme, String metric) {
        List<Candidate> candidates = loadCandidates(enterpriseId, groupId, scheme, metric);
        if (candidates.isEmpty()) {
            return UsageQuotaCheckResult.pass();
        }
        boolean hasCapacity = false;
        boolean hasReject = false;
        for (Candidate c : candidates) {
            if (UsageQuotaConstants.POLICY_REJECT.equals(c.policyOnExceed)) {
                hasReject = true;
            }
            long used = usageStore.getUsed(c.packageId, metric);
            long hard = c.limitValue == null ? Long.MAX_VALUE : c.limitValue;
            if (used < hard) {
                hasCapacity = true;
                break;
            }
        }
        if (hasCapacity) {
            return UsageQuotaCheckResult.pass();
        }
        if (hasReject) {
            return UsageQuotaCheckResult.reject(rejectMessage(scheme));
        }
        return UsageQuotaCheckResult.passNotify("Token 已达上限（仅通知）", null);
    }

    private List<Candidate> loadCandidates(String enterpriseId, String groupId,
                                           String scheme, String metric) {
        List<Candidate> list = new ArrayList<>();
        // 先企业，再集团
        if (StringUtils.isNotBlank(enterpriseId) && !"0".equals(enterpriseId)) {
            appendScopeCandidates(list, UsageQuotaConstants.SCOPE_ENTERPRISE, enterpriseId, scheme, metric);
        }
        if (StringUtils.isNotBlank(groupId) && !"0".equals(groupId)) {
            appendScopeCandidates(list, UsageQuotaConstants.SCOPE_GROUP, groupId, scheme, metric);
        }
        return list;
    }

    private void appendScopeCandidates(List<Candidate> out, String scopeType, String scopeId,
                                       String scheme, String metric) {
        List<OrgUsageQuotaPackage> packages = quotaPackageDao.selectActiveByScope(scopeType, scopeId);
        if (packages == null || packages.isEmpty()) {
            return;
        }
        Date now = new Date();
        for (OrgUsageQuotaPackage pkg : packages) {
            if (pkg == null || pkg.getId() == null) {
                continue;
            }
            if (!scheme.equalsIgnoreCase(StringUtils.defaultString(pkg.getScheme()))) {
                continue;
            }
            if (pkg.getValidUntil() != null && pkg.getValidUntil().before(now)) {
                continue;
            }
            if (!isQuotaEnabledForProduct(pkg.getProductActivationId())) {
                continue;
            }
            List<OrgUsageQuotaConfig> configs = quotaConfigDao.selectByPackageId(pkg.getId());
            OrgUsageQuotaConfig total = findEnabledTotal(configs, metric);
            if (total == null) {
                continue;
            }
            Candidate c = new Candidate();
            c.packageId = pkg.getId();
            c.limitValue = total.getLimitValue();
            c.softLimit = total.getSoftLimit();
            c.policyOnExceed = StringUtils.defaultIfBlank(
                total.getPolicyOnExceed(), UsageQuotaConstants.POLICY_REJECT);
            out.add(c);
        }
    }

    private boolean isQuotaEnabledForProduct(Long productActivationId) {
        if (productActivationId == null || productActivationId <= 0) {
            return true;
        }
        OrgTenantSystemConfig cfg = systemConfigDao.selectByProductActivationId(productActivationId);
        if (cfg == null) {
            return true;
        }
        return AttrSwitchesHelper.isQuotaEnabled(cfg.getAttrSwitchesJson());
    }

    private static OrgUsageQuotaConfig findEnabledTotal(List<OrgUsageQuotaConfig> configs, String metric) {
        if (configs == null) {
            return null;
        }
        for (OrgUsageQuotaConfig cfg : configs) {
            if (cfg == null) {
                continue;
            }
            if (!Boolean.FALSE.equals(cfg.getEnabled())
                && metric.equals(cfg.getMetricType())
                && UsageQuotaConstants.WINDOW_TOTAL.equals(cfg.getWindowKind())) {
                return cfg;
            }
        }
        return null;
    }

    private static String rejectMessage(String scheme) {
        if (UsageQuotaConstants.SCHEME_TOKEN.equals(scheme)) {
            return "本企业 Token 额度已用尽，请联系管理员授额";
        }
        return "本企业对话次数已达上限，请联系管理员授额";
    }

    private static final class Candidate {
        private Long packageId;
        private Long limitValue;
        private Long softLimit;
        private String policyOnExceed;
    }
}
