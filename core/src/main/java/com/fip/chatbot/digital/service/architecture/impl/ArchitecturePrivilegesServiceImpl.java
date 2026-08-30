package com.nxin.chatbot.digital.service.architecture.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.client.ApiSetClient;
import com.nxin.chatbot.common.client.ArchitecturePdpiToken;
import com.nxin.chatbot.common.client.ArchitecturePrivilegesClient;
import com.nxin.chatbot.common.config.ArchitecturePrivilegesConfigAccessor;
import com.nxin.chatbot.common.constants.ConstantsSystem;
import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.constants.RedisExpireConstants;
import com.nxin.chatbot.common.jwt.JwtExternalProperties;
import com.nxin.chatbot.common.jwt.JwtPayloadSnapshot;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.digital.dao.FunctionExternalBindingDao;
import com.nxin.chatbot.digital.dao.ToolExternalBindingDao;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.domain.SkillDetail;
import com.nxin.chatbot.digital.domain.ToolExternalBinding;
import com.nxin.chatbot.digital.domain.function.*;
import com.nxin.chatbot.digital.enums.DatasetFetchModeEnum;
import com.nxin.chatbot.digital.enums.UniSphereCrudPositionalBit;
import com.nxin.chatbot.digital.service.CacheManageService;
import com.nxin.chatbot.digital.service.ToolExternalBindingService;
import com.nxin.chatbot.digital.service.architecture.ArchitecturePrivilegesService;
import com.nxin.chatbot.digital.service.function.FunctionExternalBindingService;
import com.nxin.chatbot.schedule.config.ScheduleDatasetTokenProperties;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.jetbrains.annotations.Nullable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

/**
 * 开放平台架构权限与 UniSphere 注册相关业务实现。
 *
 * @author wenyongyuan
 * @date 2026/4/17
 */
@Service
@Slf4j
public class ArchitecturePrivilegesServiceImpl implements ArchitecturePrivilegesService {

    private static final String JWT_CLAIM_EXP = "exp";

    /** skillConfig：业务域（权限树 query domain） */
    private static final String SKILL_CFG_BUSINESS_DOMAIN_RELS = "businessDomainRels";

    /** skillConfig：技能挂载节点 id（在第 1 层匹配） */
    private static final String SKILL_CFG_FUNCTION_CATEGORY_ID = "functionCategoryRels";

    /** skillConfig：数字人挂载节点 id（UniSphere 注册体 {@code functionCategoryRels} 字段取值来源） */
    private static final String SKILL_CFG_HUMAN_CATEGORY_ID = "humanCategoryRels";

    /** skillConfig：数据集父节点 id（原接口 / datasetFetchMode=1，在第 1 层匹配） */
    private static final String SKILL_CFG_DATA_SET_PARENT_NODE_ID = "datasetParentNodeId";

    /** skillConfig：DataHub 数据集父节点 id（datasetFetchMode=2） */
    private static final String SKILL_CFG_NEW_DATA_SET_PARENT_NODE_ID = "newDatasetParentNodeId";

    /** skillConfig：系统级技能注册功能点 id（PDPI query m） */
    private static final String SKILL_CFG_REGISTER_FUNCTION_FUNCTION_ID = "registerFunctionFunctionId";

    /** skillConfig：个人级技能注册功能点 id（PDPI query m） */
    private static final String SKILL_CFG_REGISTER_PERSON_SKILL_FUNCTION_ID = "registerPersonSkillFunctionId";

    /** skillConfig：管理端协助编辑用户端技能功能点 id（PDPI query m） */
    private static final String SKILL_CFG_ASSIST_EDIT_SKILL_FUNCTION_ID = "assistEditSkillFunctionId";

    /** toolConfig：业务域（权限树 query domain） */
    private static final String TOOL_CFG_BUSINESS_DOMAIN_RELS = "businessDomainRels";

    /** toolConfig：工具挂载节点 id */
    private static final String TOOL_CFG_TOOL_CATEGORY_RELS = "toolCategoryRels";

    /** toolConfig：工具注册功能点 id（PDPI query m） */
    private static final String TOOL_CFG_REGISTER_TOOL_FUNCTION_ID = "registerToolFunctionId";

    /**
     * Apollo {@code env=dev} 且 {@code ai.brain.home.options-tree.use-local-ai-brain-skills=true} 时，
     * 注册类权限校验直接放行（与 {@code FunctionAIBrainServiceImpl#useLocalAIBrainSkills} 一致）。
     */
    @Value("${env:dev}")
    private String env;

    @Value("${ai.brain.home.options-tree.use-local-ai-brain-skills:false}")
    private boolean homeOptionsTreeUseLocalAIBrainSkills;

    @Resource
    private ArchitecturePrivilegesConfigAccessor architecturePrivilegesConfigAccessor;

    @Resource
    private ArchitecturePrivilegesClient architecturePrivilegesClient;

    @Resource
    private JwtExternalProperties jwtExternalProperties;

    @Resource
    private FunctionExternalBindingDao functionExternalBindingDao;

    @Resource
    private RedisCache redisCache;

    /** 延迟注入，避免与 {@code FunctionExternalBindingServiceImpl} → {@code FunctionDetailService} → 本类形成环 */
    @Lazy
    @Resource
    private FunctionExternalBindingService functionExternalBindingService;

    @Lazy
    @Resource
    private CacheManageService cacheManageService;

    @Resource
    private ToolExternalBindingDao toolExternalBindingDao;

    @Lazy
    @Resource
    private ToolExternalBindingService toolExternalBindingService;

    @Resource
    private ApiSetClient apiSetClient;

    @Resource
    private ScheduleDatasetTokenProperties scheduleDatasetTokenProperties;

    @Override
    public SysResult<?> registerFunctionForManage(Long boId, String cookieHeader, UniSphereFunctionRegisterParam param) {
        if (boId == null) {
            return SysResult.fail("用户未登录");
        }
        if (StringUtils.isBlank(cookieHeader)) {
            return SysResult.fail("Cookie 不能为空");
        }
        if (param == null || StringUtils.isBlank(param.getName())) {
            return SysResult.fail("功能名称 name 不能为空");
        }
        JSONObject skillConfig = architecturePrivilegesConfigAccessor.getSkillConfigOrNull();
        if (skillConfig == null) {
            return SysResult.fail(ArchitecturePrivilegesConfigAccessor.skillConfigMissingUserHint());
        }
        String menuId = StringUtils.defaultString(
            architecturePrivilegesConfigAccessor.readSkillConfigTrimmedString(skillConfig,
                SKILL_CFG_REGISTER_FUNCTION_FUNCTION_ID));
        String groupId = StringUtils.defaultString(
            architecturePrivilegesConfigAccessor.readSkillConfigTrimmedString(skillConfig, "defaultGroupId"));
        if (StringUtils.isAnyBlank(menuId, groupId)) {
            return SysResult.fail("请在 Apollo 配置项 " + ArchitecturePrivilegesConfigAccessor.APOLLO_PRIVILEGES_CONFIG_KEY
                + " 的 JSON 中，于 skillConfig 下填写 registerFunctionFunctionId 与 defaultGroupId（架构 PDPI 菜单与集团）");
        }
        if (!hasRegisterFunctionPermission(cookieHeader, UniSphereCrudPositionalBit.CREATE, Long.valueOf(groupId), null)) {
            log.warn("对不起，您没有注册功能权限, boId={}", boId);
            return SysResult.fail("您没有权限注册功能");
        }
        ArchitecturePdpiToken pdpiToken = fetchPdpiTokenBySkillConfigFunctionId(cookieHeader,
            SKILL_CFG_REGISTER_FUNCTION_FUNCTION_ID, Long.valueOf(groupId), null);
        if (pdpiToken == null) {
            return SysResult.fail("未获取到架构访问令牌，请确认已登录门户且具备对应菜单/集团权限（Cookie 有效）");
        }
        log.info("architecture function register, boId={}, name={}", boId, param.getName());
        String authorization = pdpiToken.authorizationValue();
        String raw = architecturePrivilegesClient.registerFunction(param, authorization);
        if (raw == null) {
            return SysResult.fail("UniSphere 调用失败");
        }
        return SysResult.success(JSON.parse(raw));
    }

    @Override
    public boolean hasRegisterFunctionPermission(String cookieHeader, UniSphereCrudPositionalBit requiredBit, Long groupId, Long enterpriseId) {
        if (useLocalAIBrainSkills()) {
            return true;
        }
        return hasSkillFunctionPermission(cookieHeader, SKILL_CFG_REGISTER_FUNCTION_FUNCTION_ID, requiredBit, groupId, enterpriseId);
    }

    @Override
    public boolean hasRegisterPersonSkillPermission(String cookieHeader, UniSphereCrudPositionalBit requiredBit, Long groupId, Long enterpriseId) {
        if (useLocalAIBrainSkills()) {
            return true;
        }
        return hasSkillFunctionPermission(cookieHeader, SKILL_CFG_REGISTER_PERSON_SKILL_FUNCTION_ID, requiredBit, groupId, enterpriseId);
    }

    @Override
    public boolean canRegisterFunctionForManage(String cookieHeader) {
        JSONObject skillConfig = architecturePrivilegesConfigAccessor.getSkillConfigOrNull();
        if (skillConfig == null) {
            return false;
        }
        String groupId = StringUtils.defaultString(
            architecturePrivilegesConfigAccessor.readSkillConfigTrimmedString(skillConfig, "defaultGroupId"));
        if (StringUtils.isBlank(groupId)) {
            return false;
        }
        return hasRegisterFunctionPermission(cookieHeader, UniSphereCrudPositionalBit.CREATE, Long.valueOf(groupId), null);
    }

    @Override
    public boolean canAssistEditSkillForManage(String cookieHeader) {
        if (useLocalAIBrainSkills()) {
            return true;
        }
        JSONObject skillConfig = architecturePrivilegesConfigAccessor.getSkillConfigOrNull();
        if (skillConfig == null) {
            return false;
        }
        String groupId = StringUtils.defaultString(
            architecturePrivilegesConfigAccessor.readSkillConfigTrimmedString(skillConfig, "defaultGroupId"));
        if (StringUtils.isBlank(groupId)) {
            return false;
        }
        return hasSkillFunctionPermission(cookieHeader, SKILL_CFG_ASSIST_EDIT_SKILL_FUNCTION_ID,
            UniSphereCrudPositionalBit.CREATE, Long.valueOf(groupId), null);
    }

    private boolean useLocalAIBrainSkills() {
        return "dev".equals(env) && homeOptionsTreeUseLocalAIBrainSkills;
    }

    @Override
    public JSONObject queryRegisterSkillPermissions(String cookieHeader, FunctionAIBrainParam param) {
        JSONObject result = new JSONObject();
        result.put("registerSystemSkill",
            hasRegisterFunctionPermission(cookieHeader, UniSphereCrudPositionalBit.CREATE, param.getGroupId(), param.getEnterpriseId()));
        result.put("registerPersonSkill",
            hasRegisterPersonSkillPermission(cookieHeader, UniSphereCrudPositionalBit.CREATE, param.getGroupId(), param.getEnterpriseId()));
        return result;
    }

    @Override
    public boolean canManageCreateSystemSkill(Long boId) {
        if (boId == null) {
            return false;
        }
        return architecturePrivilegesConfigAccessor.readManageSystemSkillCreatorBoIds().contains(boId);
    }

    @Override
    public SysResult<?> getManageSkillCreatePermissions(Long boId) {
        JSONObject data = new JSONObject();
        data.put("registerPersonSkill", true);
        data.put("registerSystemSkill", canManageCreateSystemSkill(boId));
        return SysResult.success(data);
    }

    /**
     * 按 skillConfig 下指定功能点 id 与 defaultGroupId 换取 PDPI 令牌，并校验 JWT {@code permissions} 位。
     *
     * @param skillConfigFunctionIdKey skillConfig 下功能点 id 配置键
     */
    private boolean hasSkillFunctionPermission(String cookieHeader, String skillConfigFunctionIdKey,
        UniSphereCrudPositionalBit requiredBit, Long groupId, Long enterpriseId) {
        if (StringUtils.isBlank(cookieHeader) || StringUtils.isBlank(skillConfigFunctionIdKey) || requiredBit == null) {
            return false;
        }
        ArchitecturePdpiToken pdpiToken = fetchPdpiTokenBySkillConfigFunctionId(cookieHeader, skillConfigFunctionIdKey, groupId, enterpriseId);
        if (pdpiToken == null) {
            return false;
        }
        JwtPayloadSnapshot jwtSnapshot = architecturePrivilegesClient.parseJwtBasicInfo(pdpiToken.token());
        if (jwtSnapshot == null || isJwtExpiredByExpClaim(jwtSnapshot)) {
            return false;
        }
        Object permissions = jwtSnapshot.getClaim("permissions");
        if (permissions == null) {
            return false;
        }
        int permission = Integer.parseInt(permissions.toString());
        return (permission & requiredBit.getPositionalValue()) > 0;
    }

    /**
     * 按 skillConfig 指定功能点 id / defaultGroupId 换取 PDPI 令牌；配置或 Cookie 无效时 null。
     *
     * @param skillConfigFunctionIdKey skillConfig 下功能点 id 配置键，如 registerFunctionFunctionId
     */
    @Nullable
    private ArchitecturePdpiToken fetchPdpiTokenBySkillConfigFunctionId(String cookieHeader,
        String skillConfigFunctionIdKey, Long groupId, Long enterpriseId) {
        if (StringUtils.isBlank(cookieHeader) || StringUtils.isBlank(skillConfigFunctionIdKey)) {
            return null;
        }
        if (null == groupId) {
            log.warn("fetchPdpiTokenBySkillConfigFunctionId() groupId is null");
            return null;
        }
        JSONObject skillConfig = architecturePrivilegesConfigAccessor.getSkillConfigOrNull();
        if (skillConfig == null) {
            log.warn("fetchPdpiTokenBySkillConfigFunctionId() 未获取到 skillConfig 配置");
            return null;
        }
        String menuId = StringUtils.defaultString(
            architecturePrivilegesConfigAccessor.readSkillConfigTrimmedString(skillConfig, skillConfigFunctionIdKey));
        if (StringUtils.isBlank(menuId)) {
            log.warn("fetchPdpiTokenBySkillConfigFunctionId() 未获取到 menuId 配置");
            return null;
        }
        return architecturePrivilegesClient.fetchPdpiAccessToken(cookieHeader, menuId, groupId, enterpriseId);
    }

    @Override
    public SysResult<?> invokeUniSphereRegisterAndPersistBinding(FunctionDetail detail, Long functionId,
        Long operatorBoId, String cookieHeader) {
        String[] domainAndCategoryRels = new String[2];
        Optional<String> configFail = resolveSkillDomainAndCategoryRels(domainAndCategoryRels,
            SKILL_CFG_FUNCTION_CATEGORY_ID);
        if (configFail.isPresent()) {
            return SysResult.fail(configFail.get());
        }
        String domainRels = domainAndCategoryRels[0];
        String categoryRels = domainAndCategoryRels[1];
        // 组装 skill_ 前缀 code 等，与 Apollo 中传入的域/分类 rels 一并提交
        UniSphereFunctionRegisterParam registerParam = buildUniSphereRegisterParamForSkill(detail, domainRels,
            categoryRels);
        // 经本服务 registerFunctionForManage 通道调用 UniSphere 注册（Cookie 透传）
        SysResult<?> sysResult = registerFunctionForManage(operatorBoId, cookieHeader, registerParam);
        if (!sysResult.isSuccess()) {
            return sysResult;
        }
        Object responseBody = sysResult.getData();
        // 校验 success 与 data.id，失败时打 warn 并映射为用户可见原因（失败文案写入 singleParseError[0]）
        String[] singleParseError = new String[1];
        String externalId = parseUniSphereRegisterManageResponseToExternalId(functionId, responseBody,
            singleParseError);
        if (singleParseError[0] != null) {
            return SysResult.fail(singleParseError[0]);
        }
        Integer maxSort = functionExternalBindingDao.getMaxSort(functionId, ConstantsSystem.FUNCTION_EXTERNAL_BINDING_TYPE_UNISPHERE);
        FunctionExternalBinding row = new FunctionExternalBinding();
        row.setFunctionId(functionId);
        row.setBindingType(ConstantsSystem.FUNCTION_EXTERNAL_BINDING_TYPE_UNISPHERE);
        row.setExternalId(externalId);
        row.setSort(maxSort == null ? 1 : maxSort + 1);
        row.setRemark("UniSphere function-register");
        row.setStatus(ConstantsSystem.FUNCTION_EXTERNAL_BINDING_STATUS_NORMAL);
        row.setCreateBy(operatorBoId);
        row.setUpdateBy(operatorBoId);
        // 落库：外部系统绑定行（期望 insert 回填主键）
        functionExternalBindingDao.insertSelective(row);
        if (row.getId() == null) {
            log.error("registerSkillToUniSphere insert 未回填主键, functionId={}", functionId);
            return SysResult.fail("本地绑定写入异常");
        }
        // 使按 functionId 缓存的技能元数据失效
        redisCache.deleteObject(RedisConstants.getFunctionSkillMetaCacheKey(functionId));
        functionExternalBindingService.evictActiveBindingCacheForExternalId(
            ConstantsSystem.FUNCTION_EXTERNAL_BINDING_TYPE_UNISPHERE, externalId);
        cacheManageService.deletePortalAIBrainSkillBriefByFunctionCategoryCache();
        JSONObject result = new JSONObject();
        result.put("bindingId", row.getId());
        result.put("uniSphereExternalId", externalId);
        return SysResult.success(result);
    }

    @Override
    public SysResult<?> invokeUniSphereRegisterForDigitalHuman(DigitalHuman human, Long humanId, Long operatorBoId,
        String cookieHeader) {
        String[] domainAndCategoryRels = new String[2];
        Optional<String> configFail = resolveSkillDomainAndCategoryRels(domainAndCategoryRels,
            SKILL_CFG_HUMAN_CATEGORY_ID);
        if (configFail.isPresent()) {
            return SysResult.fail(configFail.get());
        }
        // 1. human_ 前缀 code + humanCategoryRels 写入下游 functionCategoryRels 字段
        UniSphereFunctionRegisterParam registerParam = buildUniSphereRegisterParamForHuman(human, domainAndCategoryRels[0],
            domainAndCategoryRels[1]);
        SysResult<?> sysResult = registerFunctionForManage(operatorBoId, cookieHeader, registerParam);
        if (!sysResult.isSuccess()) {
            return sysResult;
        }
        Object responseBody = sysResult.getData();
        String[] singleParseError = new String[1];
        String externalId = parseUniSphereRegisterManageResponseToExternalId(humanId, responseBody, singleParseError);
        if (singleParseError[0] != null) {
            return SysResult.fail(singleParseError[0]);
        }
        JSONObject result = new JSONObject();
        result.put("uniSphereExternalId", externalId);
        return SysResult.success(result);
    }

    @Override
    public List<JSONObject> listFirstLevelChildrenByNodeIdWithApiKey(Long userId, ArchitecturePrivilegeParam param) {
        if (param == null || param.getLevel() == null) {
            log.error("缺少 groupId, domain, nodeId, level，跳过权限树过滤(API Key 通道)");
            throw new IllegalArgumentException("缺少 groupId, domain, nodeId, level");
        }
        if (null == userId) {
            log.error("缺少 userId，跳过权限树过滤(API Key 通道)");
            throw new IllegalArgumentException("缺少 userId");
        }
        try {
            return architecturePrivilegesClient.listFirstLevelChildrenByNodeIdWithApiKey(userId, param.getGroupId(),
                param.getDomain(), param.getNodeId(), param.getLevel(), param.getNodeType());
        } catch (RuntimeException e) {
            log.warn("[architecture-privileges-api-key] 权限树业务封装层捕获异常，降级返回空列表, groupId={}, nodeId={}",
                param.getGroupId(), param.getNodeId(), e);
            return Collections.emptyList();
        }
    }

    @Override
    public List<JSONObject> listUserArchitectureFunctions(Long userId, Long groupId,
        String relatedLog) {
        if (userId == null) {
            log.error("缺少 userId，跳过权限树过滤, relatedLog={}", relatedLog);
            throw new IllegalArgumentException("缺少 userId");
        }
        if (groupId == null) {
            log.error("缺少 groupId，跳过权限树过滤, relatedLog={}", relatedLog);
            throw new IllegalArgumentException("缺少 groupId");
        }
        ArchitecturePrivilegeParam privilegeParam =
            buildSkillCategoryPrivilegeParam(groupId, relatedLog, SKILL_CFG_FUNCTION_CATEGORY_ID);
        // 只要具体的功能,不要分类
        privilegeParam.setNodeType("privilege");
        return listFirstLevelChildrenByNodeIdWithApiKey(userId, privilegeParam);
    }

    @Override
    public List<JSONObject> listUserArchitectureHumanPrivilegesWithCache(Long userId, Long groupId,
        String relatedLog) {
        if (userId == null) {
            log.error("缺少 userId，跳过权限树过滤(数字人挂载树), relatedLog={}", relatedLog);
            throw new IllegalArgumentException("缺少 userId");
        }
        if (groupId == null) {
            log.error("缺少 groupId，跳过权限树过滤(数字人挂载树), relatedLog={}", relatedLog);
            throw new IllegalArgumentException("缺少 groupId");
        }
        // 1. 与下游 API 一致：仅 userId + groupId（及 Apollo 中 domain/nodeId）决定结果；relatedLog 仅排障
        String cacheKey = RedisConstants.getArchitectureUserHumanPrivilegesCacheKey(userId, groupId);
        List<JSONObject> cached = redisCache.getCacheObject(cacheKey);
        if (cached != null) {
//            return cached;
        }
        ArchitecturePrivilegeParam privilegeParam =
            buildSkillCategoryPrivilegeParam(groupId, relatedLog, SKILL_CFG_HUMAN_CATEGORY_ID);
        privilegeParam.setNodeType("privilege");
        List<JSONObject> fresh = listFirstLevelChildrenByNodeIdWithApiKey(userId, privilegeParam);
        redisCache.setCacheObject(cacheKey, fresh, RedisExpireConstants.ARCHITECTURE_USER_HUMAN_PRIVILEGES_CACHE_TTL_MINUTES,
            TimeUnit.MINUTES);
        return fresh;
    }

    @Override
    public List<JSONObject> treeUserArchitectureFunctions(Long userId, Long groupId, String relatedLog) {
        if (userId == null) {
            log.error("缺少 userId，跳过权限树过滤, relatedLog={}", relatedLog);
            throw new IllegalArgumentException("缺少 userId");
        }
        if (groupId == null) {
            log.error("缺少 groupId，跳过权限树过滤, relatedLog={}", relatedLog);
            throw new IllegalArgumentException("缺少 groupId");
        }
        ArchitecturePrivilegeParam privilegeParam =
            buildSkillCategoryPrivilegeParam(groupId, relatedLog, SKILL_CFG_FUNCTION_CATEGORY_ID);
        return listFirstLevelChildrenByNodeIdWithApiKey(userId, privilegeParam);
    }

    /**
     * Apollo {@code skillConfig}：挂载节点（不含 {@code nodeType}，由调用方决定是否过滤 privilege）。
     *
     * @param skillConfigCategoryRelsKey {@code skillConfig} 下分类根节点键，如 {@code functionCategoryRels} 或
     *                                     {@code humanCategoryRels}
     */
    private ArchitecturePrivilegeParam buildSkillCategoryPrivilegeParam(Long groupId, String relatedLog,
        String skillConfigCategoryRelsKey) {
        JSONObject skillConfig = architecturePrivilegesConfigAccessor.getSkillConfigOrNull();
        if (skillConfig == null) {
            log.error("缺少 skillConfig，跳过权限树过滤, relatedLog={}", relatedLog);
            throw new IllegalArgumentException("缺少 skillConfig");
        }
        if (groupId == null) {
            log.error("缺少 groupId，跳过权限树过滤, relatedLog={}", relatedLog);
            throw new IllegalArgumentException("缺少 groupId");
        }
        String domain = architecturePrivilegesConfigAccessor.readSkillConfigTrimmedString(skillConfig,
            SKILL_CFG_BUSINESS_DOMAIN_RELS);
        String nodeId = architecturePrivilegesConfigAccessor.readSkillConfigTrimmedString(skillConfig,
            skillConfigCategoryRelsKey);
        if (StringUtils.isAnyBlank(domain, nodeId)) {
            log.error("skillConfig 缺少 {} 或 {}，跳过权限树过滤, relatedLog={}", SKILL_CFG_BUSINESS_DOMAIN_RELS,
                skillConfigCategoryRelsKey, relatedLog);
            throw new IllegalArgumentException("skillConfig 缺少 domain 或 nodeId");
        }
        ArchitecturePrivilegeParam privilegeParam = new ArchitecturePrivilegeParam();
        privilegeParam.setGroupId(groupId.toString());
        privilegeParam.setDomain(domain);
        privilegeParam.setNodeId(nodeId);
        privilegeParam.setLevel(1);
        return privilegeParam;
    }

    /**
     * 返回的用户有权限的数据集（平铺开，并且筛选了只能是数据集不能是数据集分类）
     * @param userId
     * @param groupId
     * @return
     */
    private List<JSONObject> listUserDataset(Long userId, Long groupId) {
        JSONObject skillConfig = architecturePrivilegesConfigAccessor.getSkillConfigOrNull();
        if (skillConfig == null) {
            log.error("缺少 skillConfig，跳过权限树过滤");
            throw new IllegalArgumentException("缺少 skillConfig");
        }
        String domain = architecturePrivilegesConfigAccessor.readSkillConfigTrimmedString(skillConfig,
                SKILL_CFG_BUSINESS_DOMAIN_RELS);
        String nodeId = architecturePrivilegesConfigAccessor.readSkillConfigTrimmedString(skillConfig,
                SKILL_CFG_DATA_SET_PARENT_NODE_ID);
        if (StringUtils.isAnyBlank(domain, nodeId)) {
            log.error("skillConfig 缺少 {} 或 {}，跳过权限树过滤", SKILL_CFG_BUSINESS_DOMAIN_RELS,
                    SKILL_CFG_DATA_SET_PARENT_NODE_ID);
            throw new IllegalArgumentException("skillConfig 缺少 domain 或 nodeId");
        }
        ArchitecturePrivilegeParam privilegeParam = new ArchitecturePrivilegeParam();
        privilegeParam.setGroupId(groupId.toString());
        privilegeParam.setDomain(domain);
        privilegeParam.setNodeId(nodeId);
        privilegeParam.setLevel(1);
        privilegeParam.setNodeType("privilege");
        return listFirstLevelChildrenByNodeIdWithApiKey(userId, privilegeParam);
    }

    @Override
    public List<JSONObject> listUserDatasetWithCache(Long userId, Long groupId, String conversationId) {
        if (StringUtils.isBlank(conversationId)) {
            return listUserDataset(userId, groupId);
        }
        String convSeg = conversationId.trim().replace(':', '_');
        String cacheKey = RedisConstants.getArchitectureUserDatasetListCacheKey(userId, groupId, convSeg);
        List<JSONObject> cached = redisCache.getCacheObject(cacheKey);
        if (cached != null) {
            log.info("listUserDatasetWithCache() 从缓存中获取用户有权限的数据集，userId={}, groupId={}, conversationId={}", userId, groupId, conversationId);
            return cached;
        }
        List<JSONObject> fresh = listUserDataset(userId, groupId);
        redisCache.setCacheObject(cacheKey, fresh, RedisExpireConstants.ARCHITECTURE_USER_DATASET_LIST_CACHE_TTL_SECONDS,
            TimeUnit.SECONDS);
        return fresh;
    }

    @Override
    public List<String> listUserDatasetCodesWithCache(Long userId, Long groupId, String conversationId) {
        log.info("listUserDatasetCodesWithCache() userId={}, groupId={}, conversationId={}", userId, groupId, conversationId);
        List<JSONObject> datasetList = listUserDatasetWithCache(userId, groupId, conversationId);
        if (CollectionUtils.isEmpty(datasetList)) {
            log.warn("listUserDatasetCodesWithCache() 未查询到用户有权限的数据集，userId={}, groupId={}, conversationId={}", userId, groupId, conversationId);
            return List.of();
        }
        return datasetList.stream()
            .map(item -> item.getString("privilege_code"))
            .distinct()
            .collect(Collectors.toList());
    }

    @Override
    public List<JSONObject> treeUserDataset(Long userId, Long groupId) {
        return treeUserDataset(userId, groupId, false, null, null, null);
    }

    @Override
    public List<JSONObject> treeUserDataset(Long userId, Long groupId, Boolean checkMockData, String cookieHeader,
        Long enterpriseId, Integer datasetFetchMode) {
        if (userId == null) {
            log.error("缺少 userId，跳过数据集权限树");
            throw new IllegalArgumentException("缺少 userId");
        }
        if (groupId == null) {
            log.error("缺少 groupId，跳过数据集权限树");
            throw new IllegalArgumentException("缺少 groupId");
        }
        JSONObject skillConfig = architecturePrivilegesConfigAccessor.getSkillConfigOrNull();
        if (skillConfig == null) {
            log.error("treeUserDataset() 缺少 skillConfig，跳过权限树过滤");
            throw new IllegalArgumentException("缺少 skillConfig");
        }
        // 1. 按取数方式选择 Apollo parent 节点：1/未传 → datasetParentNodeId；2 → newDatasetParentNodeId
        String parentNodeKey = DatasetFetchModeEnum.resolve(datasetFetchMode) == DatasetFetchModeEnum.DATAHUB
            ? SKILL_CFG_NEW_DATA_SET_PARENT_NODE_ID
            : SKILL_CFG_DATA_SET_PARENT_NODE_ID;
        String domain = architecturePrivilegesConfigAccessor.readSkillConfigTrimmedString(skillConfig,
            SKILL_CFG_BUSINESS_DOMAIN_RELS);
        String nodeId = architecturePrivilegesConfigAccessor.readSkillConfigTrimmedString(skillConfig, parentNodeKey);
        if (StringUtils.isAnyBlank(domain, nodeId)) {
            log.error("treeUserDataset() skillConfig 缺少 {} 或 {}，datasetFetchMode={}，跳过权限树过滤",
                SKILL_CFG_BUSINESS_DOMAIN_RELS, parentNodeKey, datasetFetchMode);
            throw new IllegalArgumentException("skillConfig 缺少 domain 或 nodeId");
        }
        // 2. 拉一级子树；可选 mock 回填
        ArchitecturePrivilegeParam privilegeParam = new ArchitecturePrivilegeParam();
        privilegeParam.setGroupId(groupId.toString());
        privilegeParam.setDomain(domain);
        privilegeParam.setNodeId(nodeId);
        privilegeParam.setLevel(1);
        List<JSONObject> tree = listFirstLevelChildrenByNodeIdWithApiKey(userId, privilegeParam);
        if (Boolean.TRUE.equals(checkMockData)) {
            enrichDatasetOptionsTreeWithMockData(tree, userId, cookieHeader, groupId, enterpriseId);
        }
        return tree;
    }

    @Override
    public List<JSONObject> treeUserDatasetOfFlatten(Long userId, Long groupId) {
        List<JSONObject> jsonObjects = treeUserDataset(userId, groupId);
        return flattenHomeDatasetOptionsTree(jsonObjects);
    }

    /**
     * 读取 Apollo 中 skillConfig，校验并写入两串关联关系。
     *
     * @param domainAndCategoryRelsOut 长度至少为 2；成功时 {@code [0]}=businessDomainRels，{@code [1]}=分类关联串（键名由 {@code categoryRelsSkillConfigKey} 指定）
     * @param categoryRelsSkillConfigKey skillConfig 下分类节点配置键，如 {@code functionCategoryRels} 或 {@code humanCategoryRels}
     * @return 校验通过为 {@link Optional#empty()}；否则为包含失败提示文案的 {@link Optional}
     */
    private Optional<String> resolveSkillDomainAndCategoryRels(String[] domainAndCategoryRelsOut,
        String categoryRelsSkillConfigKey) {
        if (domainAndCategoryRelsOut == null || domainAndCategoryRelsOut.length < 2) {
            throw new IllegalArgumentException("domainAndCategoryRelsOut length must be >= 2");
        }
        if (StringUtils.isBlank(categoryRelsSkillConfigKey)) {
            throw new IllegalArgumentException("categoryRelsSkillConfigKey must not be blank");
        }
        JSONObject skillConfig = architecturePrivilegesConfigAccessor.getSkillConfigOrNull();
        if (skillConfig == null) {
            return Optional.of(ArchitecturePrivilegesConfigAccessor.skillConfigMissingUserHint());
        }
        String domainRels = architecturePrivilegesConfigAccessor.readSkillConfigTrimmedString(skillConfig,
            SKILL_CFG_BUSINESS_DOMAIN_RELS);
        String categoryRels = architecturePrivilegesConfigAccessor.readSkillConfigTrimmedString(skillConfig,
            categoryRelsSkillConfigKey);
        if (StringUtils.isAnyBlank(domainRels, categoryRels)) {
            return Optional.of("请在 Apollo 配置项 " + ArchitecturePrivilegesConfigAccessor.APOLLO_PRIVILEGES_CONFIG_KEY
                + " 的 JSON 中，于 skillConfig 下填写 businessDomainRels 与 " + categoryRelsSkillConfigKey);
        }
        domainAndCategoryRelsOut[0] = domainRels;
        domainAndCategoryRelsOut[1] = categoryRels;
        return Optional.empty();
    }

    /**
     * 若 payload 含 {@code exp}（秒级时间戳），则结合配置的时钟偏差判断是否过期；无 {@code exp} 时不拦截。
     */
    private boolean isJwtExpiredByExpClaim(JwtPayloadSnapshot snapshot) {
        Object expObj = snapshot.getClaim(JWT_CLAIM_EXP);
        if (expObj == null) {
            return false;
        }
        long expEpochSeconds;
        if (expObj instanceof Number number) {
            expEpochSeconds = number.longValue();
        } else {
            try {
                expEpochSeconds = Long.parseLong(expObj.toString().trim());
            } catch (NumberFormatException e) {
                log.warn("[architecture-register] JWT exp 非数字，跳过过期判断");
                return false;
            }
        }
        long skew = jwtExternalProperties.getClockSkewSeconds();
        long now = Instant.now().getEpochSecond();
        return now > expEpochSeconds + skew;
    }

    /**
     * 解析 {@link #registerFunctionForManage} 经 {@code JSON.parse(raw)} 得到的注册响应体（与下游 HTTP 体一致）。
     * <ul>
     *   <li>成功：{@code success == true}，从 {@code data.id} 取 UniSphere 功能主键；</li>
     *   <li>失败：{@code success == false}，读取 {@code error_message} 作为对用户/调用方的说明。</li>
     * </ul>
     *
     * @param registerContextId 技能或数字人主键，仅用于日志
     * @param errorMessageOut 长度至少为 1；方法入口会置 {@code [0]=null}；失败时写入失败文案并返回 {@code null}
     * @return 解析成功时返回非空 externalId
     */
    @Nullable
    private String parseUniSphereRegisterManageResponseToExternalId(Long registerContextId, Object responseBody,
        String[] errorMessageOut) {
        if (errorMessageOut == null || errorMessageOut.length < 1) {
            throw new IllegalArgumentException("errorMessageOut length must be >= 1");
        }
        errorMessageOut[0] = null;
        if (responseBody == null) {
            errorMessageOut[0] = "UniSphere 返回数据为空";
            return null;
        }
        JSONObject response = responseBody instanceof JSONObject jsonObject
            ? jsonObject
            : JSONObject.parseObject(JSON.toJSONString(responseBody));
        if (response == null) {
            errorMessageOut[0] = "UniSphere 返回无法解析为 JSON";
            return null;
        }
        if (!Boolean.TRUE.equals(response.getBoolean("success"))) {
            String errorMessage = StringUtils.trimToEmpty(response.getString("error_message"));
            String logPreview = StringUtils.abbreviate(response.toJSONString(), 500);
            log.warn(
                "uniSphereRegister UniSphere 返回失败, registerContextId={}, error_message={}, responsePreview={}",
                registerContextId, StringUtils.abbreviate(errorMessage, 500), logPreview);
            errorMessageOut[0] = StringUtils.isNotBlank(errorMessage)
                ? errorMessage
                : "UniSphere 注册失败（success=false 且未返回 error_message）";
            return null;
        }
        JSONObject data = response.getJSONObject("data");
        if (data == null) {
            String logPreview = StringUtils.abbreviate(response.toJSONString(), 500);
            log.warn("uniSphereRegister UniSphere 返回缺少 data, registerContextId={}, responsePreview={}",
                registerContextId, logPreview);
            errorMessageOut[0] = "UniSphere 返回缺少 data 或格式异常，无法解析功能主键";
            return null;
        }
        String externalId = data.getString("id");
        if (StringUtils.isBlank(externalId)) {
            String raw = StringUtils.abbreviate(response.toJSONString(), 500);
            log.warn("uniSphereRegister 无法从 UniSphere 响应解析功能 id, registerContextId={}, rawPreview={}",
                registerContextId, raw);
            errorMessageOut[0] = "UniSphere 返回无法解析功能主键，请根据日志核对下游响应格式";
            return null;
        }
        return externalId;
    }

    private static UniSphereFunctionRegisterParam buildUniSphereRegisterParamForSkill(FunctionDetail detail,
        String businessDomainRels, String functionCategoryRels) {
        UniSphereFunctionRegisterParam p = new UniSphereFunctionRegisterParam();
        p.setName(detail.getName());
        p.setAlias(detail.getName() + "(bms技能)");
        p.setCode("skill_" + detail.getCode());
        p.setBusinessDomainRels(businessDomainRels);
        p.setFunctionCategoryRels(functionCategoryRels);
        p.setOperationItems(RegisterOperationItemParam.defaultUniSphereCrudOperationItems());
        return p;
    }

    private static UniSphereFunctionRegisterParam buildUniSphereRegisterParamForHuman(DigitalHuman human,
        String businessDomainRels, String humanCategoryRelsForPayload) {
        UniSphereFunctionRegisterParam p = new UniSphereFunctionRegisterParam();
        p.setName(human.getName());
        p.setAlias(human.getName() + "(bms数字人)");
        p.setCode("human_" + human.getCode());
        p.setBusinessDomainRels(businessDomainRels);
        p.setFunctionCategoryRels(humanCategoryRelsForPayload);
        p.setOperationItems(RegisterOperationItemParam.defaultUniSphereCrudOperationItems());
        return p;
    }

    /**
     * 首页数据集下拉：仅输出 {@code node_type=privilege} 作为叶子；若存在 {@code category} 祖先则只保留
     * 根级目录一层，中间目录去掉，其下 privilege 全部挂到该根级目录的 {@code children}。
     */
    private static List<JSONObject> flattenHomeDatasetOptionsTree(List<JSONObject> roots) {
        if (roots == null || roots.isEmpty()) {
            return Collections.emptyList();
        }
        List<JSONObject> result = new ArrayList<>();
        for (JSONObject node : roots) {
            if (node == null) {
                continue;
            }
            String nodeType = node.getString(ConstantsSystem.ARCHITECTURE_TREE_JSON_NODE_TYPE);
            if (ConstantsSystem.ARCHITECTURE_TREE_NODE_TYPE_PRIVILEGE.equals(nodeType)) {
                result.add(copyPrivilegeNodeShallowTree(node));
                continue;
            }
            if (!ConstantsSystem.ARCHITECTURE_TREE_NODE_TYPE_CATEGORY.equals(nodeType)) {
                continue;
            }
            List<JSONObject> privileges = new ArrayList<>();
            collectPrivilegeDescendantsExcludingNestedCategories(privileges, node);
            if (privileges.isEmpty()) {
                continue;
            }
            JSONObject topCategory = JSONObject.parseObject(node.toJSONString());
            topCategory.put(ConstantsSystem.ARCHITECTURE_TREE_JSON_CHILDREN, new JSONArray(privileges));
            result.add(topCategory);
        }
        return result;
    }

    private static void collectPrivilegeDescendantsExcludingNestedCategories(List<JSONObject> sink, JSONObject node) {
        JSONArray children = node.getJSONArray(ConstantsSystem.ARCHITECTURE_TREE_JSON_CHILDREN);
        if (children == null || children.isEmpty()) {
            return;
        }
        for (int i = 0; i < children.size(); i++) {
            JSONObject child = children.getJSONObject(i);
            if (child == null) {
                continue;
            }
            String childType = child.getString(ConstantsSystem.ARCHITECTURE_TREE_JSON_NODE_TYPE);
            if (ConstantsSystem.ARCHITECTURE_TREE_NODE_TYPE_PRIVILEGE.equals(childType)) {
                sink.add(copyPrivilegeNodeShallowTree(child));
            } else if (ConstantsSystem.ARCHITECTURE_TREE_NODE_TYPE_CATEGORY.equals(childType)) {
                collectPrivilegeDescendantsExcludingNestedCategories(sink, child);
            }
        }
    }

    private static JSONObject copyPrivilegeNodeShallowTree(JSONObject privilege) {
        JSONObject copy = JSONObject.parseObject(privilege.toJSONString());
        copy.put(ConstantsSystem.ARCHITECTURE_TREE_JSON_CHILDREN, new JSONArray());
        return copy;
    }

    @Override
    public boolean canRegisterToolForManage(String cookieHeader) {
        JSONObject toolConfig = architecturePrivilegesConfigAccessor.getToolConfigOrNull();
        if (toolConfig == null) {
            return false;
        }
        String groupId = StringUtils.defaultString(
            architecturePrivilegesConfigAccessor.readToolConfigTrimmedString(toolConfig, "defaultGroupId"));
        if (StringUtils.isBlank(groupId)) {
            return false;
        }
        return hasRegisterToolPermission(cookieHeader, UniSphereCrudPositionalBit.CREATE, Long.valueOf(groupId), null);
    }

    @Override
    public SysResult<?> registerToolForManage(Long boId, String cookieHeader, UniSphereFunctionRegisterParam param) {
        if (boId == null) {
            return SysResult.fail("用户未登录");
        }
        if (StringUtils.isBlank(cookieHeader)) {
            return SysResult.fail("Cookie 不能为空");
        }
        if (param == null || StringUtils.isBlank(param.getName())) {
            return SysResult.fail("功能名称 name 不能为空");
        }
        JSONObject toolConfig = architecturePrivilegesConfigAccessor.getToolConfigOrNull();
        if (toolConfig == null) {
            return SysResult.fail(ArchitecturePrivilegesConfigAccessor.toolConfigMissingUserHint());
        }
        String menuId = StringUtils.defaultString(
            architecturePrivilegesConfigAccessor.readToolConfigTrimmedString(toolConfig,
                TOOL_CFG_REGISTER_TOOL_FUNCTION_ID));
        String groupId = StringUtils.defaultString(
            architecturePrivilegesConfigAccessor.readToolConfigTrimmedString(toolConfig, "defaultGroupId"));
        if (StringUtils.isAnyBlank(menuId, groupId)) {
            return SysResult.fail("请在 Apollo 配置项 " + ArchitecturePrivilegesConfigAccessor.APOLLO_PRIVILEGES_CONFIG_KEY
                + " 的 JSON 中，于 toolConfig 下填写 registerToolFunctionId 与 defaultGroupId（架构 PDPI 菜单与集团）");
        }
        if (!hasRegisterToolPermission(cookieHeader, UniSphereCrudPositionalBit.CREATE, Long.valueOf(groupId), null)) {
            log.warn("对不起，您没有注册工具权限, boId={}", boId);
            return SysResult.fail("您没有权限注册工具");
        }
        ArchitecturePdpiToken pdpiToken = fetchPdpiTokenByToolConfigFunctionId(cookieHeader,
            TOOL_CFG_REGISTER_TOOL_FUNCTION_ID, Long.valueOf(groupId), null);
        if (pdpiToken == null) {
            return SysResult.fail("未获取到架构访问令牌，请确认已登录门户且具备对应菜单/集团权限（Cookie 有效）");
        }
        log.info("architecture tool register, boId={}, name={}", boId, param.getName());
        String authorization = pdpiToken.authorizationValue();
        String raw = architecturePrivilegesClient.registerFunction(param, authorization);
        if (raw == null) {
            return SysResult.fail("UniSphere 调用失败");
        }
        return SysResult.success(JSON.parse(raw));
    }

    @Override
    public SysResult<?> invokeUniSphereRegisterAndPersistToolBinding(SkillDetail detail, Long toolId,
        Long operatorBoId, String cookieHeader) {
        String[] domainAndCategoryRels = new String[2];
        Optional<String> configFail = resolveToolDomainAndCategoryRels(domainAndCategoryRels);
        if (configFail.isPresent()) {
            return SysResult.fail(configFail.get());
        }
        UniSphereFunctionRegisterParam registerParam = buildUniSphereRegisterParamForTool(detail,
            domainAndCategoryRels[0], domainAndCategoryRels[1]);
        SysResult<?> sysResult = registerToolForManage(operatorBoId, cookieHeader, registerParam);
        if (!sysResult.isSuccess()) {
            return sysResult;
        }
        Object responseBody = sysResult.getData();
        String[] singleParseError = new String[1];
        String externalId = parseUniSphereRegisterManageResponseToExternalId(toolId, responseBody, singleParseError);
        if (singleParseError[0] != null) {
            return SysResult.fail(singleParseError[0]);
        }
        ToolExternalBinding row = new ToolExternalBinding();
        row.setToolId(toolId);
        row.setBindingType(ConstantsSystem.FUNCTION_EXTERNAL_BINDING_TYPE_UNISPHERE);
        row.setExternalId(externalId);
        row.setSort(1);
        row.setRemark("UniSphere tool-register");
        row.setStatus(ConstantsSystem.FUNCTION_EXTERNAL_BINDING_STATUS_NORMAL);
        row.setCreateBy(operatorBoId);
        row.setUpdateBy(operatorBoId);
        toolExternalBindingDao.insertSelective(row);
        if (row.getId() == null) {
            log.error("registerToolToUniSphere insert 未回填主键, toolId={}", toolId);
            return SysResult.fail("本地绑定写入异常");
        }
        toolExternalBindingService.evictActiveBindingCacheForExternalId(
            ConstantsSystem.FUNCTION_EXTERNAL_BINDING_TYPE_UNISPHERE, externalId);
        JSONObject result = new JSONObject();
        result.put("bindingId", row.getId());
        result.put("uniSphereExternalId", externalId);
        return SysResult.success(result);
    }

    @Override
    public List<JSONObject> treeUserTool(Long userId, Long groupId) {
        if (userId == null) {
            log.error("缺少 userId，跳过工具权限树");
            throw new IllegalArgumentException("缺少 userId");
        }
        if (groupId == null) {
            log.error("缺少 groupId，跳过工具权限树");
            throw new IllegalArgumentException("缺少 groupId");
        }
        JSONObject toolConfig = architecturePrivilegesConfigAccessor.getToolConfigOrNull();
        if (toolConfig == null) {
            log.error("treeUserTool() 缺少 toolConfig，跳过权限树过滤");
            throw new IllegalArgumentException("缺少 toolConfig");
        }
        String domain = architecturePrivilegesConfigAccessor.readToolConfigTrimmedString(toolConfig,
            TOOL_CFG_BUSINESS_DOMAIN_RELS);
        String nodeId = architecturePrivilegesConfigAccessor.readToolConfigTrimmedString(toolConfig,
            TOOL_CFG_TOOL_CATEGORY_RELS);
        if (StringUtils.isAnyBlank(domain, nodeId)) {
            log.error("treeUserTool() toolConfig 缺少 {} 或 {}，跳过权限树过滤", TOOL_CFG_BUSINESS_DOMAIN_RELS,
                TOOL_CFG_TOOL_CATEGORY_RELS);
            throw new IllegalArgumentException("toolConfig 缺少 domain 或 nodeId");
        }
        ArchitecturePrivilegeParam privilegeParam = new ArchitecturePrivilegeParam();
        privilegeParam.setGroupId(groupId.toString());
        privilegeParam.setDomain(domain);
        privilegeParam.setNodeId(nodeId);
        privilegeParam.setLevel(1);
        List<JSONObject> tree = listFirstLevelChildrenByNodeIdWithApiKey(userId, privilegeParam);
        return enrichToolOptionsTreeWithToolId(tree);
    }

    /**
     * 批量反查 {@code tool_external_binding}（联查仅已启用的 {@code skill_detail}），
     * 再递归挂载 {@code toolId} 并剪枝：无 {@code toolId} 的 privilege 不返回，空 category 一并移除。
     */
    private List<JSONObject> enrichToolOptionsTreeWithToolId(List<JSONObject> roots) {
        if (CollectionUtils.isEmpty(roots)) {
            return Collections.emptyList();
        }
        Set<String> externalIds = new HashSet<>();
        for (JSONObject root : roots) {
            collectPrivilegeExternalIdsFromArchitectureTree(root, externalIds);
        }
        if (externalIds.isEmpty()) {
            return Collections.emptyList();
        }
        // 绑定查询已 INNER JOIN skill_detail.status=1，无需再二次查库过滤
        Map<String, Long> externalToToolId = toolExternalBindingService.loadActiveToolIdByExternalIds(externalIds);
        if (externalToToolId.isEmpty()) {
            return Collections.emptyList();
        }
        return pruneAndAttachToolIdOnNodes(roots, externalToToolId);
    }

    private static void collectPrivilegeExternalIdsFromArchitectureTree(JSONObject node, Set<String> sink) {
        if (node == null || sink == null) {
            return;
        }
        String nodeType = architectureTreeNodeType(node);
        if (ConstantsSystem.ARCHITECTURE_TREE_NODE_TYPE_PRIVILEGE.equalsIgnoreCase(nodeType)) {
            String externalId = architectureTreeNodeIdString(node);
            if (StringUtils.isNotBlank(externalId)) {
                sink.add(externalId);
            }
        }
        JSONArray children = node.getJSONArray(ConstantsSystem.ARCHITECTURE_TREE_JSON_CHILDREN);
        if (children == null || children.isEmpty()) {
            return;
        }
        for (int i = 0; i < children.size(); i++) {
            JSONObject child = children.getJSONObject(i);
            if (child != null) {
                collectPrivilegeExternalIdsFromArchitectureTree(child, sink);
            }
        }
    }

    /**
     * 递归挂载 {@code toolId} 并剪枝：privilege 无绑定则丢弃；category 子树全空则丢弃。
     */
    private static List<JSONObject> pruneAndAttachToolIdOnNodes(List<JSONObject> nodes,
            Map<String, Long> externalToToolId) {
        if (CollectionUtils.isEmpty(nodes) || externalToToolId == null || externalToToolId.isEmpty()) {
            return Collections.emptyList();
        }
        List<JSONObject> result = new ArrayList<>();
        for (JSONObject node : nodes) {
            if (node == null) {
                continue;
            }
            String nodeType = architectureTreeNodeType(node);
            if (ConstantsSystem.ARCHITECTURE_TREE_NODE_TYPE_PRIVILEGE.equalsIgnoreCase(nodeType)) {
                String externalId = architectureTreeNodeIdString(node);
                if (StringUtils.isNotBlank(externalId)) {
                    Long toolId = externalToToolId.get(externalId);
                    if (toolId != null) {
                        node.put(ConstantsSystem.ARCHITECTURE_TREE_JSON_TOOL_ID, toolId);
                        result.add(node);
                    }
                }
                continue;
            }
            if (ConstantsSystem.ARCHITECTURE_TREE_NODE_TYPE_CATEGORY.equalsIgnoreCase(nodeType)) {
                JSONArray children = node.getJSONArray(ConstantsSystem.ARCHITECTURE_TREE_JSON_CHILDREN);
                if (children == null || children.isEmpty()) {
                    continue;
                }
                List<JSONObject> childList = new ArrayList<>(children.size());
                for (int i = 0; i < children.size(); i++) {
                    JSONObject child = children.getJSONObject(i);
                    if (child != null) {
                        childList.add(child);
                    }
                }
                List<JSONObject> prunedChildren = pruneAndAttachToolIdOnNodes(childList, externalToToolId);
                if (!prunedChildren.isEmpty()) {
                    JSONObject copy = JSONObject.parseObject(node.toJSONString());
                    copy.put(ConstantsSystem.ARCHITECTURE_TREE_JSON_CHILDREN, new JSONArray(prunedChildren));
                    result.add(copy);
                }
            }
        }
        return result;
    }

    /**
     * 对数据集 options-tree 中 {@code node_type=privilege} 叶子按 {@code privilege_code} 批量查询 mock 并回填 {@code has_mock_data}。
     * <p>换票或 ApiSet 查询失败时不修改树节点（不写入 {@code has_mock_data}），不影响原有数据集展示。</p>
     */
    private void enrichDatasetOptionsTreeWithMockData(List<JSONObject> roots, Long userId, String cookieHeader,
        Long groupId, Long enterpriseId) {
        if (CollectionUtils.isEmpty(roots)) {
            return;
        }
        try {
            String authorization = resolveDatasetPdpiAuthorization(userId, cookieHeader, groupId, enterpriseId);
            if (StringUtils.isBlank(authorization)) {
                log.warn("[ai-brain-dataset-options-tree] checkMockData=true 但未能换取 PDPI token，跳过 mock 检查");
                return;
            }
            Set<String> privilegeCodes = new HashSet<>();
            for (JSONObject root : roots) {
                collectDatasetPrivilegeCodesFromTree(root, privilegeCodes);
            }
            if (privilegeCodes.isEmpty()) {
                return;
            }
            Optional<List<String>> mockDatasetIds = apiSetClient.checkMockData(authorization,
                new ArrayList<>(privilegeCodes));
            if (mockDatasetIds.isEmpty()) {
                log.warn("[ai-brain-dataset-options-tree] ApiSet mock 检查未成功，跳过 has_mock_data 回填");
                return;
            }
            applyMockDataFlagOnDatasetTree(roots, new HashSet<>(mockDatasetIds.get()));
        } catch (RuntimeException e) {
            log.warn("[ai-brain-dataset-options-tree] mock 检查异常，跳过 has_mock_data 回填，不影响数据集树", e);
        }
    }

    /**
     * 凭门户 Cookie 换取数据集 ApiSet 调用所需的 PDPI {@code Authorization}；命中 Redis 短缓存则跳过换票。
     */
    @Nullable
    private String resolveDatasetPdpiAuthorization(Long userId, String cookieHeader, Long groupId, Long enterpriseId) {
        if (userId == null) {
            log.warn("[ai-brain-dataset-options-tree] checkMockData=true 但 userId 为空，跳过 mock 检查");
            return null;
        }
        String menuId = scheduleDatasetTokenProperties.resolveConfiguredMenuId();
        if (StringUtils.isBlank(menuId)) {
            log.warn("[ai-brain-dataset-options-tree] checkMockData=true 但 chatbot.schedule.dataset-token.menu-id 未配置，跳过 mock 检查");
            return null;
        }
        String cacheKey = RedisConstants.getPortalDatasetPdpiAuthorizationCacheKey(userId, enterpriseId, groupId,
            menuId);
        String cachedAuthorization = redisCache.getCacheObject(cacheKey);
        if (StringUtils.isNotBlank(cachedAuthorization)) {
            return cachedAuthorization;
        }
        ArchitecturePdpiToken pdpiToken = architecturePrivilegesClient.fetchPdpiAccessToken(cookieHeader, menuId,
            groupId, enterpriseId);
        if (pdpiToken == null) {
            return null;
        }
        String authorization = pdpiToken.authorizationValue();
        if (StringUtils.isNotBlank(authorization)) {
            redisCache.setCacheObject(cacheKey, authorization,
                RedisExpireConstants.PORTAL_DATASET_PDPI_AUTHORIZATION_CACHE_TTL_MINUTES, TimeUnit.MINUTES);
        }
        return authorization;
    }

    private static void collectDatasetPrivilegeCodesFromTree(JSONObject node, Set<String> sink) {
        if (node == null || sink == null) {
            return;
        }
        String nodeType = architectureTreeNodeType(node);
        if (ConstantsSystem.ARCHITECTURE_TREE_NODE_TYPE_PRIVILEGE.equalsIgnoreCase(nodeType)) {
            String privilegeCode = StringUtils.trimToNull(
                node.getString(ConstantsSystem.ARCHITECTURE_TREE_JSON_PRIVILEGE_CODE));
            if (privilegeCode != null) {
                sink.add(privilegeCode);
            }
            return;
        }
        JSONArray children = node.getJSONArray(ConstantsSystem.ARCHITECTURE_TREE_JSON_CHILDREN);
        if (children == null || children.isEmpty()) {
            return;
        }
        for (int i = 0; i < children.size(); i++) {
            JSONObject child = children.getJSONObject(i);
            if (child != null) {
                collectDatasetPrivilegeCodesFromTree(child, sink);
            }
        }
    }

    private static void applyMockDataFlagOnDatasetTree(List<JSONObject> nodes, Set<String> mockDatasetIds) {
        if (CollectionUtils.isEmpty(nodes)) {
            return;
        }
        Set<String> mockSet = mockDatasetIds == null ? Collections.emptySet() : mockDatasetIds;
        for (JSONObject node : nodes) {
            if (node == null) {
                continue;
            }
            applyMockDataFlagOnDatasetNode(node, mockSet);
        }
    }

    private static void applyMockDataFlagOnDatasetNode(JSONObject node, Set<String> mockDatasetIds) {
        String nodeType = architectureTreeNodeType(node);
        if (ConstantsSystem.ARCHITECTURE_TREE_NODE_TYPE_PRIVILEGE.equalsIgnoreCase(nodeType)) {
            String privilegeCode = StringUtils.trimToNull(
                node.getString(ConstantsSystem.ARCHITECTURE_TREE_JSON_PRIVILEGE_CODE));
            boolean hasMock = privilegeCode != null && mockDatasetIds.contains(privilegeCode);
            node.put(ConstantsSystem.ARCHITECTURE_TREE_JSON_HAS_MOCK_DATA, hasMock);
            return;
        }
        JSONArray children = node.getJSONArray(ConstantsSystem.ARCHITECTURE_TREE_JSON_CHILDREN);
        if (children == null || children.isEmpty()) {
            return;
        }
        for (int i = 0; i < children.size(); i++) {
            JSONObject child = children.getJSONObject(i);
            if (child != null) {
                applyMockDataFlagOnDatasetNode(child, mockDatasetIds);
            }
        }
    }

    @Nullable
    private static String architectureTreeNodeIdString(JSONObject node) {
        if (node == null) {
            return null;
        }
        Object id = node.get(ConstantsSystem.ARCHITECTURE_TREE_JSON_ID);
        return id == null ? null : String.valueOf(id);
    }

    @Nullable
    private static String architectureTreeNodeType(JSONObject node) {
        if (node == null) {
            return null;
        }
        String nodeType = node.getString(ConstantsSystem.ARCHITECTURE_TREE_JSON_NODE_TYPE);
        if (StringUtils.isNotBlank(nodeType)) {
            return nodeType.trim();
        }
        return StringUtils.trimToNull(node.getString(ConstantsSystem.ARCHITECTURE_TREE_JSON_NODE_TYPE_CAMEL));
    }

    private boolean hasRegisterToolPermission(String cookieHeader, UniSphereCrudPositionalBit requiredBit,
        Long groupId, Long enterpriseId) {
        if (useLocalAIBrainSkills()) {
            return true;
        }
        return hasToolFunctionPermission(cookieHeader, TOOL_CFG_REGISTER_TOOL_FUNCTION_ID, requiredBit, groupId,
            enterpriseId);
    }

    private boolean hasToolFunctionPermission(String cookieHeader, String toolConfigFunctionIdKey,
        UniSphereCrudPositionalBit requiredBit, Long groupId, Long enterpriseId) {
        if (StringUtils.isBlank(cookieHeader) || StringUtils.isBlank(toolConfigFunctionIdKey) || requiredBit == null) {
            return false;
        }
        ArchitecturePdpiToken pdpiToken = fetchPdpiTokenByToolConfigFunctionId(cookieHeader, toolConfigFunctionIdKey,
            groupId, enterpriseId);
        if (pdpiToken == null) {
            return false;
        }
        JwtPayloadSnapshot jwtSnapshot = architecturePrivilegesClient.parseJwtBasicInfo(pdpiToken.token());
        if (jwtSnapshot == null || isJwtExpiredByExpClaim(jwtSnapshot)) {
            return false;
        }
        Object permissions = jwtSnapshot.getClaim("permissions");
        if (permissions == null) {
            return false;
        }
        int permission = Integer.parseInt(permissions.toString());
        return (permission & requiredBit.getPositionalValue()) > 0;
    }

    @Nullable
    private ArchitecturePdpiToken fetchPdpiTokenByToolConfigFunctionId(String cookieHeader,
        String toolConfigFunctionIdKey, Long groupId, Long enterpriseId) {
        if (StringUtils.isBlank(cookieHeader) || StringUtils.isBlank(toolConfigFunctionIdKey)) {
            return null;
        }
        if (null == groupId) {
            log.warn("fetchPdpiTokenByToolConfigFunctionId() groupId is null");
            return null;
        }
        JSONObject toolConfig = architecturePrivilegesConfigAccessor.getToolConfigOrNull();
        if (toolConfig == null) {
            log.warn("fetchPdpiTokenByToolConfigFunctionId() 未获取到 toolConfig 配置");
            return null;
        }
        String menuId = StringUtils.defaultString(
            architecturePrivilegesConfigAccessor.readToolConfigTrimmedString(toolConfig, toolConfigFunctionIdKey));
        if (StringUtils.isBlank(menuId)) {
            log.warn("fetchPdpiTokenByToolConfigFunctionId() 未获取到 menuId 配置");
            return null;
        }
        return architecturePrivilegesClient.fetchPdpiAccessToken(cookieHeader, menuId, groupId, enterpriseId);
    }

    private Optional<String> resolveToolDomainAndCategoryRels(String[] domainAndCategoryRelsOut) {
        if (domainAndCategoryRelsOut == null || domainAndCategoryRelsOut.length < 2) {
            throw new IllegalArgumentException("domainAndCategoryRelsOut length must be >= 2");
        }
        JSONObject toolConfig = architecturePrivilegesConfigAccessor.getToolConfigOrNull();
        if (toolConfig == null) {
            return Optional.of(ArchitecturePrivilegesConfigAccessor.toolConfigMissingUserHint());
        }
        String domainRels = architecturePrivilegesConfigAccessor.readToolConfigTrimmedString(toolConfig,
            TOOL_CFG_BUSINESS_DOMAIN_RELS);
        String categoryRels = architecturePrivilegesConfigAccessor.readToolConfigTrimmedString(toolConfig,
            TOOL_CFG_TOOL_CATEGORY_RELS);
        if (StringUtils.isAnyBlank(domainRels, categoryRels)) {
            return Optional.of("请在 Apollo 配置项 " + ArchitecturePrivilegesConfigAccessor.APOLLO_PRIVILEGES_CONFIG_KEY
                + " 的 JSON 中，于 toolConfig 下填写 businessDomainRels 与 " + TOOL_CFG_TOOL_CATEGORY_RELS);
        }
        domainAndCategoryRelsOut[0] = domainRels;
        domainAndCategoryRelsOut[1] = categoryRels;
        return Optional.empty();
    }

    private static UniSphereFunctionRegisterParam buildUniSphereRegisterParamForTool(SkillDetail detail,
        String businessDomainRels, String toolCategoryRels) {
        UniSphereFunctionRegisterParam p = new UniSphereFunctionRegisterParam();
        String displayName = StringUtils.isNotBlank(detail.getSummary()) ? detail.getSummary() : detail.getDescription();
        p.setName(displayName);
        p.setAlias(displayName + "(bms工具)");
        p.setCode("tool_" + detail.getName());
        p.setBusinessDomainRels(businessDomainRels);
        p.setFunctionCategoryRels(toolCategoryRels);
        p.setOperationItems(RegisterOperationItemParam.defaultUniSphereCrudOperationItems());
        return p;
    }

}
