package com.nxin.chatbot.digital.service.impl.function;

import com.ctrip.framework.apollo.ConfigService;
import com.nxin.chatbot.common.constants.ConstantsSystem;
import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.constants.RedisExpireConstants;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.digital.dao.FunctionDetailDao;
import com.nxin.chatbot.digital.dao.SkillSubscribeDao;
import com.nxin.chatbot.digital.dao.SkillSubscribeStatDao;
import com.nxin.chatbot.digital.domain.function.FunctionDetail;
import com.nxin.chatbot.digital.domain.function.SkillSubscribe;
import com.nxin.chatbot.digital.domain.function.SkillSubscribeStat;
import com.nxin.chatbot.digital.domain.param.SkillSubscribeCommandParam;
import com.nxin.chatbot.digital.domain.param.SkillSubscribeQueryParam;
import com.nxin.chatbot.digital.enums.FunctionDetailStateEnum;
import com.nxin.chatbot.digital.enums.SkillSubscribeMatchModeEnum;
import com.nxin.chatbot.digital.service.function.SkillSubscribeService;
import com.nxin.chatbot.digital.vo.SkillSubscribeCountVo;
import com.nxin.chatbot.digital.vo.SkillSubscribeStatusVo;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 技能订阅业务：写 skill_subscribe、维护 skill_subscribe_stat 计数。
 */
@Service
@Slf4j
public class SkillSubscribeServiceImpl implements SkillSubscribeService {

    @Resource
    private SkillSubscribeDao skillSubscribeDao;
    @Resource
    private SkillSubscribeStatDao skillSubscribeStatDao;
    @Resource
    private FunctionDetailDao functionDetailDao;
    @Resource
    private RedisCache redisCache;

    private static final String HAS_ANY_SUBSCRIPTION_CACHE_VALUE = "1";

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysResult<?> subscribe(Long operatorBoId, SkillSubscribeCommandParam param) {
        if (param == null || param.getSkillId() == null) {
            return SysResult.fail("skillId不能为空");
        }
        Optional<String> validateErr = validateSkillForSubscribe(param.getSkillId());
        if (validateErr.isPresent()) {
            return SysResult.fail(validateErr.get());
        }
        long enterpriseId = nullToZero(param.getEnterpriseId());
        long groupId = nullToZero(param.getGroupId());
        SkillSubscribe existing = skillSubscribeDao.selectByUniqueKey(
            param.getSkillId(), operatorBoId, enterpriseId, groupId);
        if (existing != null
            && Objects.equals(existing.getStatus(), ConstantsSystem.FUNCTION_SUBSCRIBE_STATUS_ACTIVE)) {
            markUserHasActiveSubscriptionCache(operatorBoId, param.getEnterpriseId(), param.getGroupId());
            return SysResult.success(null);
        }
        if (subscribeActive(operatorBoId, param.getSkillId(), enterpriseId, groupId)) {
            invalidateUserSubscriptionCaches(operatorBoId, param.getEnterpriseId(), param.getGroupId());
            markUserHasActiveSubscriptionCache(operatorBoId, param.getEnterpriseId(), param.getGroupId());
            log.info("[skill-subscribe] subscribe ok skillId={} userId={} enterpriseId={} groupId={}",
                param.getSkillId(), operatorBoId, enterpriseId, groupId);
        }
        return SysResult.success(null);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysResult<?> unsubscribe(Long operatorBoId, SkillSubscribeCommandParam param) {
        if (param == null || param.getSkillId() == null) {
            return SysResult.fail("skillId不能为空");
        }
        long enterpriseId = nullToZero(param.getEnterpriseId());
        long groupId = nullToZero(param.getGroupId());
        SkillSubscribe existing = skillSubscribeDao.selectByUniqueKey(
            param.getSkillId(), operatorBoId, enterpriseId, groupId);
        if (existing == null
            || !Objects.equals(existing.getStatus(), ConstantsSystem.FUNCTION_SUBSCRIBE_STATUS_ACTIVE)) {
            return SysResult.success(null);
        }
        existing.setStatus(ConstantsSystem.FUNCTION_SUBSCRIBE_STATUS_CANCELLED);
        existing.setUpdateBy(operatorBoId);
        existing.setUpdateTime(new Date());
        skillSubscribeDao.updateByPrimaryKeySelective(existing);
        int userActiveAfter = skillSubscribeDao.countActiveBySkillIdAndUserId(
            param.getSkillId(), operatorBoId);
        int dedupDelta = userActiveAfter == 0 ? -1 : 0;
        ensureStatRowAndIncrement(param.getSkillId(), dedupDelta, -1);
        invalidateUserSubscriptionCaches(operatorBoId, param.getEnterpriseId(), param.getGroupId());
        log.info("[skill-subscribe] unsubscribe ok skillId={} userId={} enterpriseId={} groupId={}",
            param.getSkillId(), operatorBoId, enterpriseId, groupId);
        return SysResult.success(null);
    }

    @Override
    public SkillSubscribeStatusVo getSubscribeStatus(Long userId, SkillSubscribeQueryParam param) {
        SkillSubscribeStatusVo vo = new SkillSubscribeStatusVo();
        vo.setSkillId(param.getSkillId());
        vo.setUserId(userId);
        long enterpriseId = nullToZero(param.getEnterpriseId());
        long groupId = nullToZero(param.getGroupId());
        vo.setEnterpriseId(enterpriseId);
        vo.setGroupId(groupId);
        SkillSubscribeMatchModeEnum matchMode = currentMatchMode();
        vo.setMatchMode(matchMode.getCode());
        if (param.getSkillId() == null || userId == null) {
            vo.setSubscribed(false);
            return vo;
        }
        boolean subscribed;
        if (matchMode == SkillSubscribeMatchModeEnum.USER_ONLY) {
            subscribed = skillSubscribeDao.existsActiveUserOnly(param.getSkillId(), userId);
        } else {
            subscribed = skillSubscribeDao.existsActiveAllContext(
                param.getSkillId(), userId, enterpriseId, groupId);
        }
        vo.setSubscribed(subscribed);
        return vo;
    }

    @Override
    public List<SkillSubscribeStatusVo> batchSubscribeStatus(Long userId, SkillSubscribeQueryParam param) {
        if (param == null || CollectionUtils.isEmpty(param.getSkillIds())) {
            return Collections.emptyList();
        }
        if (param.getSkillIds().size() > ConstantsSystem.FUNCTION_SUBSCRIBE_BATCH_MAX_SIZE) {
            return Collections.emptyList();
        }
        long enterpriseId = nullToZero(param.getEnterpriseId());
        long groupId = nullToZero(param.getGroupId());
        SkillSubscribeMatchModeEnum matchMode = currentMatchMode();
        Set<Long> subscribedIds = intersectActiveSubscribedSkillIdsCached(
            userId, param.getEnterpriseId(), param.getGroupId(), param.getSkillIds());
        List<SkillSubscribeStatusVo> list = new ArrayList<>(param.getSkillIds().size());
        for (Long skillId : param.getSkillIds()) {
            SkillSubscribeStatusVo vo = new SkillSubscribeStatusVo();
            vo.setSkillId(skillId);
            vo.setUserId(userId);
            vo.setEnterpriseId(enterpriseId);
            vo.setGroupId(groupId);
            vo.setMatchMode(matchMode.getCode());
            vo.setSubscribed(subscribedIds.contains(skillId));
            list.add(vo);
        }
        return list;
    }

    @Override
    public SkillSubscribeCountVo getSubscribeCount(Long skillId) {
        SkillSubscribeCountVo vo = new SkillSubscribeCountVo();
        vo.setSkillId(skillId);
        vo.setUserDedupCount(0);
        vo.setSubscribeRowCount(0);
        if (skillId == null) {
            return vo;
        }
        SkillSubscribeStat stat = skillSubscribeStatDao.selectBySkillId(skillId);
        if (stat != null) {
            vo.setUserDedupCount(defaultZero(stat.getUserDedupCount()));
            vo.setSubscribeRowCount(defaultZero(stat.getSubscribeRowCount()));
        }
        return vo;
    }

    @Override
    public List<SkillSubscribeCountVo> batchSubscribeCount(List<Long> skillIds) {
        if (CollectionUtils.isEmpty(skillIds)) {
            return Collections.emptyList();
        }
        if (skillIds.size() > ConstantsSystem.FUNCTION_SUBSCRIBE_BATCH_MAX_SIZE) {
            return Collections.emptyList();
        }
        List<SkillSubscribeStat> stats = skillSubscribeStatDao.selectBySkillIds(skillIds);
        Map<Long, SkillSubscribeStat> statMap = new HashMap<>();
        if (CollectionUtils.isNotEmpty(stats)) {
            for (SkillSubscribeStat stat : stats) {
                statMap.put(stat.getSkillId(), stat);
            }
        }
        List<SkillSubscribeCountVo> list = new ArrayList<>(skillIds.size());
        for (Long skillId : skillIds) {
            SkillSubscribeCountVo vo = new SkillSubscribeCountVo();
            vo.setSkillId(skillId);
            SkillSubscribeStat stat = statMap.get(skillId);
            vo.setUserDedupCount(stat == null ? 0 : defaultZero(stat.getUserDedupCount()));
            vo.setSubscribeRowCount(stat == null ? 0 : defaultZero(stat.getSubscribeRowCount()));
            list.add(vo);
        }
        return list;
    }

    @Override
    public boolean hasAnyActiveSubscriptionCached(Long userId, Long enterpriseId, Long groupId) {
        if (userId == null) {
            return false;
        }
        String cacheKey = RedisConstants.getPortalSkillSubscribeHasAnyCacheKey(userId, enterpriseId, groupId);
        String cached = redisCache.getCacheObject(cacheKey);
        if (HAS_ANY_SUBSCRIPTION_CACHE_VALUE.equals(cached)) {
            return true;
        }
        if (!hasAnyActiveSubscription(userId, enterpriseId, groupId)) {
            return false;
        }
        redisCache.setCacheObject(cacheKey, HAS_ANY_SUBSCRIPTION_CACHE_VALUE,
            RedisExpireConstants.PORTAL_SKILL_SUBSCRIBE_HAS_ANY_CACHE_TTL_SECONDS, TimeUnit.SECONDS);
        return true;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int batchSubscribeSkills(Long operatorBoId, Long enterpriseId, Long groupId, Collection<Long> skillIds) {
        if (operatorBoId == null || CollectionUtils.isEmpty(skillIds)) {
            return 0;
        }
        long ent = nullToZero(enterpriseId);
        long grp = nullToZero(groupId);
        int success = 0;
        for (Long skillId : skillIds) {
            if (skillId == null) {
                continue;
            }
            if (validateSkillForSubscribe(skillId).isPresent()) {
                continue;
            }
            if (subscribeActive(operatorBoId, skillId, ent, grp)) {
                success++;
            }
        }
        if (success > 0) {
            invalidateUserSubscriptionCaches(operatorBoId, enterpriseId, groupId);
            markUserHasActiveSubscriptionCache(operatorBoId, enterpriseId, groupId);
        }
        return success;
    }

    @Override
    public Set<Long> intersectActiveSubscribedSkillIdsCached(Long userId, Long enterpriseId, Long groupId,
        Collection<Long> candidateSkillIds) {
        if (userId == null || CollectionUtils.isEmpty(candidateSkillIds)) {
            return Collections.emptySet();
        }
        Set<Long> userSubscribed = loadActiveSubscribedSkillIdsCached(userId, enterpriseId, groupId);
        if (CollectionUtils.isEmpty(userSubscribed)) {
            return Collections.emptySet();
        }
        if (candidateSkillIds.size() <= userSubscribed.size()) {
            Set<Long> result = new HashSet<>();
            for (Long skillId : candidateSkillIds) {
                if (skillId != null && userSubscribed.contains(skillId)) {
                    result.add(skillId);
                }
            }
            return result;
        }
        Set<Long> result = new HashSet<>(userSubscribed);
        result.retainAll(candidateSkillIds);
        return result;
    }

    private Set<Long> loadActiveSubscribedSkillIdsCached(Long userId, Long enterpriseId, Long groupId) {
        SkillSubscribeMatchModeEnum matchMode = currentMatchMode();
        String cacheKey = RedisConstants.getPortalSkillSubscribeActiveIdsCacheKey(
            userId, enterpriseId, groupId, matchMode.getCode());
        List<Long> cached = redisCache.getCacheObject(cacheKey);
        if (cached != null) {
            return cached.isEmpty() ? Collections.emptySet() : new HashSet<>(cached);
        }
        Set<Long> loaded = loadAllActiveSubscribedSkillIdsFromDb(userId, enterpriseId, groupId, matchMode);
        redisCache.setCacheObject(cacheKey, new ArrayList<>(loaded),
            RedisExpireConstants.PORTAL_SKILL_SUBSCRIBE_ACTIVE_IDS_CACHE_TTL_SECONDS, TimeUnit.SECONDS);
        return loaded;
    }

    private Set<Long> loadAllActiveSubscribedSkillIdsFromDb(Long userId, Long enterpriseId, Long groupId,
        SkillSubscribeMatchModeEnum matchMode) {
        List<Long> ids;
        if (matchMode == SkillSubscribeMatchModeEnum.USER_ONLY) {
            ids = skillSubscribeDao.selectAllActiveSkillIdsUserOnly(userId);
        } else {
            ids = skillSubscribeDao.selectAllActiveSkillIdsAllContext(
                userId, nullToZero(enterpriseId), nullToZero(groupId));
        }
        if (CollectionUtils.isEmpty(ids)) {
            return Collections.emptySet();
        }
        return ids.stream().filter(Objects::nonNull).collect(Collectors.toCollection(HashSet::new));
    }

    private void invalidateUserSubscriptionCaches(Long userId, Long enterpriseId, Long groupId) {
        if (userId == null) {
            return;
        }
        SkillSubscribeMatchModeEnum matchMode = currentMatchMode();
        redisCache.deleteObject(RedisConstants.getPortalSkillSubscribeActiveIdsCacheKey(
            userId, enterpriseId, groupId, matchMode.getCode()));
        redisCache.deleteObject(RedisConstants.getPortalSkillSubscribeHasAnyCacheKey(userId, enterpriseId, groupId));
    }

    private boolean hasAnyActiveSubscription(Long userId, Long enterpriseId, Long groupId) {
        if (userId == null) {
            return false;
        }
        if (currentMatchMode() == SkillSubscribeMatchModeEnum.USER_ONLY) {
            return skillSubscribeDao.existsAnyActiveUserOnly(userId);
        }
        return skillSubscribeDao.existsAnyActiveAllContext(userId, nullToZero(enterpriseId), nullToZero(groupId));
    }

    private void markUserHasActiveSubscriptionCache(Long userId, Long enterpriseId, Long groupId) {
        if (userId == null) {
            return;
        }
        String cacheKey = RedisConstants.getPortalSkillSubscribeHasAnyCacheKey(userId, enterpriseId, groupId);
        redisCache.setCacheObject(cacheKey, HAS_ANY_SUBSCRIPTION_CACHE_VALUE,
            RedisExpireConstants.PORTAL_SKILL_SUBSCRIBE_HAS_ANY_CACHE_TTL_SECONDS, TimeUnit.SECONDS);
    }

    /**
     * 写入/激活单条订阅；已有效订阅时返回 {@code false}（无变更）。
     */
    private boolean subscribeActive(Long operatorBoId, Long skillId, long enterpriseId, long groupId) {
        SkillSubscribe existing = skillSubscribeDao.selectByUniqueKey(skillId, operatorBoId, enterpriseId, groupId);
        if (existing != null
            && Objects.equals(existing.getStatus(), ConstantsSystem.FUNCTION_SUBSCRIBE_STATUS_ACTIVE)) {
            return false;
        }
        int userActiveBefore = skillSubscribeDao.countActiveBySkillIdAndUserId(skillId, operatorBoId);
        Date now = new Date();
        if (existing == null) {
            SkillSubscribe row = new SkillSubscribe();
            row.setSkillId(skillId);
            row.setUserId(operatorBoId);
            row.setEnterpriseId(enterpriseId);
            row.setGroupId(groupId);
            row.setStatus(ConstantsSystem.FUNCTION_SUBSCRIBE_STATUS_ACTIVE);
            row.setCreateBy(operatorBoId);
            row.setUpdateBy(operatorBoId);
            row.setCreateTime(now);
            row.setUpdateTime(now);
            skillSubscribeDao.insertSelective(row);
        } else {
            existing.setStatus(ConstantsSystem.FUNCTION_SUBSCRIBE_STATUS_ACTIVE);
            existing.setUpdateBy(operatorBoId);
            existing.setUpdateTime(now);
            skillSubscribeDao.updateByPrimaryKeySelective(existing);
        }
        int dedupDelta = userActiveBefore == 0 ? 1 : 0;
        ensureStatRowAndIncrement(skillId, dedupDelta, 1);
        return true;
    }

    private Optional<String> validateSkillForSubscribe(Long skillId) {
        if (skillId == null || skillId <= 0) {
            return Optional.of("技能不存在");
        }
        FunctionDetail detail = functionDetailDao.selectByPrimaryKey(skillId);
        if (detail == null || FunctionDetailStateEnum.DELETED.matches(detail.getState())) {
            return Optional.of("技能不存在");
        }
        if (!FunctionDetailStateEnum.PUBLISHED.matches(detail.getState())) {
            return Optional.of("技能未发布，暂不可订阅");
        }
        return Optional.empty();
    }

    private void ensureStatRowAndIncrement(Long skillId, int dedupDelta, int rowDelta) {
        SkillSubscribeStat stat = skillSubscribeStatDao.selectBySkillId(skillId);
        if (stat == null) {
            SkillSubscribeStat insertRow = new SkillSubscribeStat();
            insertRow.setSkillId(skillId);
            insertRow.setUserDedupCount(Math.max(0, dedupDelta));
            insertRow.setSubscribeRowCount(Math.max(0, rowDelta));
            insertRow.setUpdateTime(new Date());
            skillSubscribeStatDao.insertSelective(insertRow);
            return;
        }
        int updated = skillSubscribeStatDao.incrementCounts(skillId, dedupDelta, rowDelta);
        if (updated != 1) {
            throw new IllegalStateException("skill_subscribe_stat increment failed, skillId=" + skillId);
        }
    }

    private SkillSubscribeMatchModeEnum currentMatchMode() {
        String raw = ConfigService.getAppConfig().getProperty(
            ConstantsSystem.FUNCTION_SUBSCRIBE_MATCH_MODE_APOLLO_KEY, SkillSubscribeMatchModeEnum.ALL_CONTEXT.getCode());
        return SkillSubscribeMatchModeEnum.resolve(raw);
    }

    private long nullToZero(Long value) {
        return value == null ? 0L : value;
    }

    private int defaultZero(Integer value) {
        return value == null ? 0 : value;
    }
}
