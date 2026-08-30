package com.nxin.chatbot.digital.service.impl.function;

import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.constants.RedisExpireConstants;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.digital.dao.FunctionDetailDao;
import com.nxin.chatbot.digital.domain.function.FunctionSkillMetaInfo;
import com.nxin.chatbot.digital.enums.FunctionVersionTypeEnum;
import com.nxin.chatbot.digital.service.function.FunctionAIBrainService;
import com.nxin.chatbot.digital.service.function.FunctionSkillService;
import com.nxin.chatbot.digital.service.function.UserGeneralSkillsResolver;
import com.nxin.chatbot.digital.support.GeneralSkillsMetaMergeRules;
import com.nxin.chatbot.digital.vo.FunctionStandardSkillDescRowVo;
import jakarta.annotation.Resource;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.TimeUnit;

@Service
public class UserGeneralSkillsResolverImpl implements UserGeneralSkillsResolver {

    private static final Logger logger = LoggerFactory.getLogger(UserGeneralSkillsResolverImpl.class);

    @Resource
    private FunctionAIBrainService functionAIBrainService;

    @Resource
    private FunctionDetailDao functionDetailDao;

    @Resource
    private RedisCache redisCache;


    @Override
    public Map<String, String> resolveDescriptionMap(Long userId, Long groupId, Long enterpriseId, Long humanId,
        Boolean isFarm) {
        if (userId == null || groupId == null) {
            return Map.of();
        }
        Set<Long> functionIds = functionAIBrainService.getPortalGeneralSkillsFunctionIds(
            userId, groupId, enterpriseId, isFarm, true, FunctionVersionTypeEnum.STANDARD.getCode());
        functionAIBrainService.mergeAssociateHumanBoundSkillIds(functionIds, humanId);
        if (CollectionUtils.isEmpty(functionIds)) {
            return Map.of();
        }
        List<FunctionStandardSkillDescRowVo> rows =
            loadStandardSkillDescRowsWithCache(new ArrayList<>(functionIds));
        if (CollectionUtils.isEmpty(rows)) {
            return Map.of();
        }
        Map<Long, FunctionStandardSkillDescRowVo> rowByFunctionId = new HashMap<>(rows.size());
        List<FunctionSkillMetaInfo> mergeCandidates = new ArrayList<>(rows.size());
        for (FunctionStandardSkillDescRowVo row : rows) {
            if (row == null || row.getFunctionId() == null || !isStandardWithDescription(row)) {
                continue;
            }
            rowByFunctionId.put(row.getFunctionId(), row);
            FunctionSkillMetaInfo shell = new FunctionSkillMetaInfo();
            shell.setFunctionId(row.getFunctionId());
            shell.setSkillEnglishName(row.getEnglishName());
            shell.setOwnerType(row.getOwnerType());
            shell.setVersionType(row.getVersionType());
            mergeCandidates.add(shell);
        }
        if (mergeCandidates.isEmpty()) {
            return Map.of();
        }
        List<FunctionSkillMetaInfo> merged = GeneralSkillsMetaMergeRules.resolveByEnglishName(mergeCandidates);
        Map<String, String> result = new LinkedHashMap<>();
        for (FunctionSkillMetaInfo meta : merged) {
            if (meta == null || meta.getFunctionId() == null) {
                continue;
            }
            FunctionStandardSkillDescRowVo row = rowByFunctionId.get(meta.getFunctionId());
            if (row == null) {
                continue;
            }
            result.put(StringUtils.trimToEmpty(row.getEnglishName()), row.getSkillMdDescription().trim());
        }
        logger.info("[general-skills-resolver] description map userId={}, groupId={}, size={}",
            userId, groupId, result.size());
        return result;
    }

    private List<FunctionStandardSkillDescRowVo> loadStandardSkillDescRowsWithCache(List<Long> functionIds) {
        List<Long> orderedIds = functionIds.stream().filter(Objects::nonNull).distinct().toList();
        if (orderedIds.isEmpty()) {
            return List.of();
        }
        List<String> cacheKeys = new ArrayList<>(orderedIds.size());
        for (Long functionId : orderedIds) {
            cacheKeys.add(RedisConstants.getFunctionStandardSkillDescCacheKey(functionId));
        }
        List<FunctionStandardSkillDescRowVo> cachedList = redisCache.multiGetCacheObject(cacheKeys);
        Map<Long, FunctionStandardSkillDescRowVo> hitsByFunctionId = new HashMap<>(orderedIds.size());
        List<Long> missIds = new ArrayList<>();
        for (int i = 0; i < orderedIds.size(); i++) {
            Long functionId = orderedIds.get(i);
            FunctionStandardSkillDescRowVo cached = cachedList != null && i < cachedList.size()
                ? cachedList.get(i) : null;
            if (cached != null && functionId.equals(cached.getFunctionId())) {
                hitsByFunctionId.put(functionId, cached);
            } else {
                missIds.add(functionId);
            }
        }
        if (!missIds.isEmpty()) {
            List<FunctionStandardSkillDescRowVo> loaded =
                functionDetailDao.selectStandardSkillDescRowsByFunctionIds(missIds);
            if (!CollectionUtils.isEmpty(loaded)) {
                for (FunctionStandardSkillDescRowVo row : loaded) {
                    if (row == null || row.getFunctionId() == null) {
                        continue;
                    }
                    hitsByFunctionId.put(row.getFunctionId(), row);
                    redisCache.setCacheObject(
                        RedisConstants.getFunctionStandardSkillDescCacheKey(row.getFunctionId()),
                        row,
                        RedisExpireConstants.FUNCTION_STANDARD_SKILL_DESC_CACHE_TTL_SECONDS,
                        TimeUnit.SECONDS);
                }
            }
        }
        List<FunctionStandardSkillDescRowVo> result = new ArrayList<>(orderedIds.size());
        for (Long functionId : orderedIds) {
            FunctionStandardSkillDescRowVo row = hitsByFunctionId.get(functionId);
            if (row != null) {
                result.add(row);
            }
        }
        return result;
    }

    private static boolean isStandardWithDescription(FunctionStandardSkillDescRowVo row) {
        if (!FunctionVersionTypeEnum.isStandard(row.getVersionType())) {
            return false;
        }
        return StringUtils.isNotBlank(row.getSkillMdDescription());
    }
}
