package com.nxin.chatbot.digital.service.impl;

import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.digital.dao.DigitalFunctionDao;
import com.nxin.chatbot.digital.dao.DigitalHumanDao;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.domain.function.DigitalFunction;
import com.nxin.chatbot.digital.service.CacheManageService;
import com.nxin.chatbot.digital.service.function.FunctionExternalBindingService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.List;

/**
 * @Description: 缓存管理
 * @Author: wenyongyuan
 * @Date: 2025/9/16
 **/
@Service
@Slf4j
public class CacheManageServiceImpl implements CacheManageService {


    @Resource
    private RedisCache redisCache;
    @Resource
    private DigitalHumanDao digitalHumanDao;
    @Resource
    private DigitalFunctionDao digitalFunctionDao;

    @Lazy
    @Resource
    private FunctionExternalBindingService functionExternalBindingService;

    /**
     * function_detail / function_property 主档写库后统一失效关联 Redis。
     */
    @Override
    public void evictFunctionDetailWriteCaches(String functionCode, Long functionId) {
        if (StringUtils.isNotBlank(functionCode)) {
            String code = functionCode.trim();
            // function_code:{code} — FunctionDetail 整实体（含 state、createState 等）；FunctionDetailService#selectByCode 读
            redisCache.deleteObject(RedisConstants.getFunctionByCodeKey(code));
            // 该技能绑定的各数字人：human:/human:code:/human:account_id:、skills:api:/skills:api_meta:/skills:api_meta_v2:、function:api:
            deleteHumanFunctionCache(code);
        }
        if (functionId != null) {
            // function_id:{id} — 同上，按主键缓存；FunctionDetailService#selectById 读
            redisCache.deleteObject(RedisConstants.getFunctionByIdKey(functionId));
            // function:skill_meta:v5:{id} — 猪小慧 2.0 工具/数据集 meta 基础块（含 state）；FunctionSkillService#getFunctionSkillMetaInfo 读
            redisCache.deleteObject(RedisConstants.getFunctionSkillMetaCacheKey(functionId));
            // function:ext_bind_active:{type}:{externalId} — 按外部 id 反查有效绑定（含 function_detail.state）；绑定写路径 / 主档变更时失效
            functionExternalBindingService.evictActiveBindingCacheForFunctionId(functionId);
        }
        // 门户列表前缀批量删：portal:ai_brain:skill_brief:*、function:by_category:id_code_name:*、homepage_group_tree:* 及推荐全量 key
        deletePortalAIBrainSkillBriefByFunctionCategoryCache();
    }

    @Override
    public void deleteHumanCache(Long id) {
        redisCache.deleteObject(RedisConstants.HUMAN_CACHE + id);
        DigitalHuman digitalHuman = digitalHumanDao.selectByPrimaryKey(id);
        if (digitalHuman != null){
            redisCache.deleteObject(RedisConstants.HUMAN_CODE_CACHE + digitalHuman.getCode());
            redisCache.deleteObject(RedisConstants.getHumanCacheAccountIdKey(digitalHuman.getAccountId()));
        }
        log.info("【数字人缓存】删除成功，id={},human={}", id, digitalHuman);
    }


    @Override
    public void deleteHumanFunctionCache(String functionCode) {
        List<DigitalFunction> digitalFunctions = digitalFunctionDao.selectByFunctionCode(functionCode);
        for (DigitalFunction digitalFunction : digitalFunctions) {
            deleteHumanCache(digitalFunction.getHumanId());
            deleteSkillsApiCache(digitalFunction.getHumanId());
        }
    }
    @Override
    public void deleteSkillsApiCache(Long humanId) {
        if (humanId == null) {
            return;
        }
        redisCache.deleteObject(RedisConstants.SKILLS_API + humanId);
        redisCache.deleteObject(RedisConstants.SKILLS_API_META + humanId);
        redisCache.deleteObject(RedisConstants.SKILLS_API_META_V2 + humanId);
        deleteFunctionApiCache(humanId);
        log.info("【删除数字人skills-api/function-api缓存】humanId = {}成功", humanId);
    }

    @Override
    public void deleteFunctionApiCache(Long humanId) {
        if (humanId == null) {
            return;
        }
        redisCache.deleteObject(RedisConstants.FUNCTION_API + humanId);
        log.info("【删除数字人function-api缓存】humanId = {}成功", humanId);
    }

    @Override
    public void deletePortalAIBrainSkillBriefByFunctionCategoryCache() {
        redisCache.deleteObject(RedisConstants.PORTAL_AI_BRAIN_SKILL_BRIEF_RECOMMENDED_ALL);
        Collection<String> keys = redisCache.keys(RedisConstants.PORTAL_AI_BRAIN_SKILL_BRIEF_BY_FUNCTION_CATEGORY + "*");
        long removedBrief = keys == null || keys.isEmpty() ? 0 : redisCache.deleteObject(keys);
        Collection<String> idCodeNameKeys =
            redisCache.keys(RedisConstants.FUNCTION_BY_CATEGORY_CODE_ID_CODE_NAME + "*");
        long removedIdCodeName = idCodeNameKeys == null || idCodeNameKeys.isEmpty()
            ? 0 : redisCache.deleteObject(idCodeNameKeys);
        Collection<String> businessTypeTreeKeys =
            redisCache.keys(RedisConstants.FUNCTION_BY_CATEGORY_CODE_BUSINESS_TYPE_TREE + "*");
        long removedBusinessTypeTree = businessTypeTreeKeys == null || businessTypeTreeKeys.isEmpty()
            ? 0 : redisCache.deleteObject(businessTypeTreeKeys);
        Collection<String> myCreatedOptionsTreeKeys =
            redisCache.keys(RedisConstants.PORTAL_MY_CREATED_OPTIONS_TREE + "*");
        long removedMyCreatedOptionsTree = myCreatedOptionsTreeKeys == null || myCreatedOptionsTreeKeys.isEmpty()
            ? 0 : redisCache.deleteObject(myCreatedOptionsTreeKeys);
        Collection<String> enterpriseTreeCandidateKeys =
            redisCache.keys(RedisConstants.PORTAL_ENTERPRISE_TREE_CANDIDATE_IDS + "*");
        long removedEnterpriseTreeCandidate = enterpriseTreeCandidateKeys == null || enterpriseTreeCandidateKeys.isEmpty()
            ? 0 : redisCache.deleteObject(enterpriseTreeCandidateKeys);
        log.info(
            "【门户AI大脑按技能分类缓存】推荐全量已删；skill_brief 分类 key 删除 {} 个；function id/code/name 分类 key 删除 {} 个；业务类型树 key 删除 {} 个；我的自建段 key 删除 {} 个；企业树候选 id key 删除 {} 个",
            removedBrief, removedIdCodeName, removedBusinessTypeTree, removedMyCreatedOptionsTree,
            removedEnterpriseTreeCandidate);
    }
}
