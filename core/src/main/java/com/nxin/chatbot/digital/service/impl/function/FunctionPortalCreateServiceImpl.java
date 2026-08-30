package com.nxin.chatbot.digital.service.impl.function;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.client.ApiSetClient;
import com.nxin.chatbot.common.client.ProcessDescGenerateClient;
import com.nxin.chatbot.common.constants.ConstantsSystem;
import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.common.utils.business.FunctionEnglishNameUtils;
import com.nxin.chatbot.digital.support.FunctionEnglishNameGenerateComponent;
import com.nxin.chatbot.digital.dao.DigitalFunctionDao;
import com.nxin.chatbot.digital.dao.FunctionDetailDao;
import com.nxin.chatbot.digital.dao.FunctionExternalBindingDao;
import com.nxin.chatbot.digital.dao.FunctionRelationDao;
import com.nxin.chatbot.digital.dao.FunctionSkillDao;
import com.nxin.chatbot.digital.domain.function.DigitalFunction;
import com.nxin.chatbot.digital.domain.function.FunctionDetail;
import com.nxin.chatbot.digital.domain.function.FunctionExternalBinding;
import com.nxin.chatbot.digital.domain.function.FunctionRelation;
import com.nxin.chatbot.digital.domain.function.FunctionSkill;
import com.nxin.chatbot.digital.domain.function.SkillSaveRequest;
import com.nxin.chatbot.digital.domain.param.FunctionDetailParam;
import com.nxin.chatbot.digital.domain.param.FunctionPropertyParam;
import com.nxin.chatbot.digital.domain.param.FunctionRelationParam;
import com.nxin.chatbot.digital.event.FunctionChangedEventPublisher;
import com.nxin.chatbot.digital.enums.FunctionCreateModeEnum;
import com.nxin.chatbot.digital.enums.FunctionCategoryEnum;
import com.nxin.chatbot.digital.enums.FunctionDetailCreateStateEnum;
import com.nxin.chatbot.digital.enums.FunctionDetailStateEnum;
import com.nxin.chatbot.digital.enums.FunctionVersionTypeEnum;
import com.nxin.chatbot.digital.enums.DatasetFetchModeEnum;
import com.nxin.chatbot.digital.enums.ResourceBindTypeEnum;
import com.nxin.chatbot.digital.enums.UniSphereCrudPositionalBit;
import com.nxin.chatbot.digital.service.AssociateHumanService;
import com.nxin.chatbot.digital.service.CacheManageService;
import com.nxin.chatbot.digital.service.SkillDetailService;
import com.nxin.chatbot.digital.service.architecture.ArchitecturePrivilegesService;
import com.nxin.chatbot.digital.service.function.FunctionCategoryService;
import com.nxin.chatbot.digital.service.function.FunctionPortalCreateService;
import com.nxin.chatbot.digital.service.function.FunctionPropertyService;
import com.nxin.chatbot.digital.service.function.FunctionExternalBindingService;
import com.nxin.chatbot.digital.service.function.FunctionRelationService;
import com.nxin.chatbot.digital.support.SkillMdDescriptionSupport;
import com.nxin.chatbot.digital.vo.FunctionSimpleDetailVo;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import org.apache.commons.lang3.StringUtils;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.*;
import java.util.stream.Collectors;

import static com.nxin.common.constants.Constants.HOMEPAGE_FUNCTION_RELATION_TYPE;

@Service
public class FunctionPortalCreateServiceImpl implements FunctionPortalCreateService {

    private static final Logger logger = LoggerFactory.getLogger(FunctionPortalCreateServiceImpl.class);

    @Resource
    private FunctionDetailDao functionDetailDao;

    @Resource
    private FunctionSkillDao functionSkillDao;

    @Resource
    private FunctionExternalBindingDao functionExternalBindingDao;

    @Resource
    private FunctionPropertyService functionPropertyService;

    @Resource
    private FunctionRelationService functionRelationService;

    @Resource
    private FunctionCategoryService functionCategoryService;

    @Resource
    private FunctionRelationDao functionRelationDao;

    @Resource
    private ProcessDescGenerateClient processDescGenerateClient;

    @Resource
    private CacheManageService cacheManageService;


    @Resource
    private ArchitecturePrivilegesService architecturePrivilegesService;
    @Value("${create.skill.skill.id:}")
    private String createSkillSkillId;
    @Value("${create.skill.datahub.skill.id:}")
    private String createSkillDatahubSkillId;
    @Value("${create.skill.execute.bot.id:}")
    private String createSkillExecuteBotId;
    @Resource
    private FunctionEnglishNameGenerateComponent functionEnglishNameGenerateComponent;
    @Resource
    private ApiSetClient apiSetClient;
    @Resource
    private SkillDetailService skillDetailService;

    @Resource
    private FunctionChangedEventPublisher functionChangedEventPublisher;

    @Resource
    private DigitalFunctionDao digitalFunctionDao;

    @Resource
    private AssociateHumanService associateHumanService;

    @Resource
    private RedisCache redisCache;

    @Resource
    private FunctionExternalBindingService functionExternalBindingService;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysResult saveOrUpdate(SkillSaveRequest request, Long boId, String cookieHeader) {
        boolean isNew = StringUtils.isBlank(request.getCode());
        // 个人级：同名且已逻辑删 → 自动转 update 复活，保留 english_name
        if (isNew && StringUtils.isNotBlank(request.getName())) {
            isNew = !tryReviveDeletedPersonalSkillByName(request, boId);
        }
        logger.info("[portal-save] start boId={}, isNew={}, code={}, name={}",
            boId, isNew, request.getCode(), request.getName());
        Optional<String> fetchModeErr = DatasetFetchModeEnum.validateForSave(request.getDatasetFetchMode());
        if (fetchModeErr.isPresent()) {
            return SysResult.fail(fetchModeErr.get());
        }
        if (request.getResourceBindType() == null) {
            request.setResourceBindType(ResourceBindTypeEnum.DATASET_ONLY.getCode());
        }
        Integer resourceBindType = request.getResourceBindType();
        List<String> datasetIds = request.getDatasetIds();
        List<Long> toolIds = request.getToolIds();
        // 1）入参校验
        if (CollectionUtils.isEmpty(datasetIds) && CollectionUtils.isEmpty(toolIds)) {
            logger.warn("saveAndUpdate() 传入的 datasetIds 为空 toolIds 为空, code={}", request.getCode());
            return SysResult.fail("数据集或工具不能为空");
        }
        if (ResourceBindTypeEnum.DATASET_ONLY.getCode() == resourceBindType && CollectionUtils.isEmpty(datasetIds)) {
            logger.warn("saveAndUpdate() 传入的 datasetIds 为空, code={},resourceBindType={}", request.getCode(), resourceBindType);
            return SysResult.fail("数据集不能为空");
        } else  if (ResourceBindTypeEnum.TOOL_ONLY.getCode() == resourceBindType && CollectionUtils.isEmpty(toolIds)) {
            logger.warn("saveAndUpdate() 传入的 toolIds 为空, code={},resourceBindType={}", request.getCode(), resourceBindType);
            return SysResult.fail("工具不能为空");
        }
        if (StringUtils.isBlank(request.getDatasetToken())) {
            logger.warn("[portal-save] datasetToken blank, code={}", request.getCode());
            return SysResult.fail("数据集token不能为空");
        }
        String datasetToken = request.getDatasetToken();

        if (StringUtils.isBlank(request.getIcon())) {
            request.setIcon("https://nfs.nxin.com/ef38a9a0-77c0-4451-8a34-64ddb9c42e0a");
        }

        FunctionDetail detail = buildDetail(request);

        // 仅新建且只绑工具、无数据集时：取数方式强制为原接口(1)；编辑创建后不可改，不得在校验前改写入参
        if (isNew && !CollectionUtils.isEmpty(toolIds) && CollectionUtils.isEmpty(datasetIds)) {
            request.setDatasetFetchMode(DatasetFetchModeEnum.LEGACY.getCode());
        }

        // 2）新建时先解析取数方式，LLM 生成英文名须按最终名（含 -datahub）查重
        int datasetFetchModeForNew = isNew
            ? DatasetFetchModeEnum.resolveCode(request.getDatasetFetchMode()) : 0;

        // 3）新建/编辑：解析归属、英文名、code 等身份上下文
        ResolvedPortalSave resolved = resolvePortalSaveContext(
            isNew, request, boId, cookieHeader, detail, datasetFetchModeForNew);
        if (resolved.error().isPresent()) {
            return SysResult.fail(resolved.error().get());
        }
        PortalSaveContext ctx = resolved.context();
        if (ctx == null) {
            return SysResult.fail("保存技能失败");
        }
        ctx.applyTo(detail);

        // 4）DataHub 取数方式：新建可设；编辑沿用库中值（创建后不可改）
        FunctionDetail existingDetail = ctx.existing();
        int datasetFetchMode = isNew
            ? datasetFetchModeForNew
            : DatasetFetchModeEnum.resolveForPortalSave(
                false, request.getDatasetFetchMode(),
                existingDetail != null ? existingDetail.getDatasetFetchMode() : null);
        // 先追加 -datahub 后缀，再按最终英文名查重
        String englishName = FunctionEnglishNameUtils.applyEnglishNameSuffixForFetchMode(
            ctx.englishName(), datasetFetchMode);
        Optional<String> englishNameValidateErr = FunctionEnglishNameUtils.validate(englishName);
        if (englishNameValidateErr.isPresent()) {
            return SysResult.fail(englishNameValidateErr.get());
        }
        detail.setEnglishName(englishName);

        // 5）归属内查重：英文名按最终名（含 -datahub）；中文名同取数方式内唯一
        FunctionDetail dupEnglishName = functionDetailDao.selectByEnglishNameAndOwner(
            englishName, ctx.ownerType(), ctx.ownerId(), ctx.excludeId());
        if (dupEnglishName != null) {
            logger.warn("[portal-save] englishName duplicate, englishName={}, ownerType={}, ownerId={}",
                englishName, ctx.ownerType(), ctx.ownerId());
            return SysResult.fail("英文名称不能重复");
        }
        FunctionDetail dupName = functionDetailDao.selectByNameAndOwner(
            request.getName(), ctx.ownerType(), ctx.ownerId(), ctx.excludeId(), datasetFetchMode);
        if (dupName != null) {
            logger.warn("[portal-save] name duplicate, name={}, ownerType={}, ownerId={}",
                request.getName(), ctx.ownerType(), ctx.ownerId());
            return SysResult.fail("名称不能重复");
        }

        // 5）写通道
        JSONObject reqContent = buildReqContent(request, boId, detail, ctx.ownerType(), englishName,
            datasetIds, datasetToken, toolIds, ctx.code(), datasetFetchMode);
        if (!processDescGenerateClient.writeSkillMetaJson(boId, englishName, reqContent.toJSONString())) {
            logger.warn("[portal-save] writeSkillMetaJson failed, boId={}, englishName={}",
                boId, englishName);
            return SysResult.fail("写入通道失败, 请稍后重试");
        }

        // 5）落库主档
        applyDatasetFetchModeForPortalPersist(isNew, detail, request);
        Long functionId = persistPortalFunctionDetail(isNew, detail, ctx.existing(), boId);

        // 6）保存关联数据并清缓存
        saveTools(functionId, request.getToolIds(), detail.getResourceBindType(), boId);
        saveDatasets(functionId, request.getDatasetIds(), detail.getResourceBindType(), boId);
        saveProperty(functionId, request, boId);
        ensureAiBrainCategory(functionId, boId);
        clearCaches(functionId);

        // 7）返回结果
        FunctionDetail saved = functionDetailDao.selectByPrimaryKey(functionId);
        JSONObject result = new JSONObject();
        result.put("code", saved.getCode());
        result.put("state", saved.getState());
        result.put("createState", saved.getCreateState());
        if (FunctionDetailCreateStateEnum.CREATING.matches(saved.getCreateState())) {
            result.put("createSkillSkillId", resolveCreateSkillSkillId(saved.getDatasetFetchMode()));
        }
        result.put("englishName", saved.getEnglishName());
        result.put("createMode", saved.getCreateMode());
        logger.info("[portal-save] done, boId={}, functionId={}, code={}, state={}, createState={}",
            boId, functionId, saved.getCode(), saved.getState(), saved.getCreateState());
        functionChangedEventPublisher.publishChanged(functionId);
        return SysResult.success(result);
    }

    /**
     * 新建/编辑分支：解析归属、英文名、code，并补全 detail 差异字段。
     */
    private ResolvedPortalSave resolvePortalSaveContext(boolean isNew, SkillSaveRequest request, Long boId,
                                                        String cookieHeader, FunctionDetail detail,
                                                        int datasetFetchModeForNew) {
        if (isNew) {
            int ownerType = resolveOwnerType(request.getOwnerType());
            String ownerId = resolveOwnerId(ownerType, boId);
            assertOwnerCreateAllowed(cookieHeader, ownerType, request.getGroupId(), request.getEnterpriseId());
            String englishName = getEnglishNameByLLMWithRetry(
                request, null, boId, ownerType, ownerId, datasetFetchModeForNew);
            // 固定非场级功能
            detail.setIsFarmFunction(false);
            resolveAndValidateVersionTypeForInsert(detail, FunctionVersionTypeEnum.STANDARD.getCode());
            detail.setChannelId(resolveCreateSkillExecuteBotId());
            return ResolvedPortalSave.ok(new PortalSaveContext(
                null, null, englishName, ownerType, ownerId, generateCode()));
        }
        FunctionDetail existing = functionDetailDao.selectByCode(StringUtils.trim(request.getCode()));
        if (existing == null) {
            logger.warn("function code {} not exist", request.getCode());
            return ResolvedPortalSave.fail("技能不存在");
        }
        Optional<String> fetchModeImmutableErr = DatasetFetchModeEnum.validateImmutableOnUpdate(
            request.getDatasetFetchMode(), existing.getDatasetFetchMode());
        if (fetchModeImmutableErr.isPresent()) {
            return ResolvedPortalSave.fail(fetchModeImmutableErr.get());
        }
        int ownerType = existing.getOwnerType() != null
            ? existing.getOwnerType() : ConstantsSystem.FUNCTION_OWNER_TYPE_SYSTEM;
        String ownerId = existing.getOwnerId() != null ? existing.getOwnerId() : "0";
        if (request.getIsFarmFunction() != null) {
            detail.setIsFarmFunction(request.getIsFarmFunction());
        }
        validateVersionTypeOnUpdate(request, existing);
        if ((existing.getHumanId() == null || existing.getHumanId() == 0L)
            && (existing.getChannelId() == null || existing.getChannelId() == 0L)) {
            detail.setChannelId(resolveCreateSkillExecuteBotId());
        }
        return ResolvedPortalSave.ok(new PortalSaveContext(
            existing, existing.getId(), existing.getEnglishName(), ownerType, ownerId, existing.getCode()));
    }

    /** 新建 insert / 编辑 update 主档落库。 */
    private Long persistPortalFunctionDetail(boolean isNew, FunctionDetail detail, FunctionDetail existing, Long boId) {
        if (isNew) {
            detail.setCreateBoId(boId);
            detail.setUpdateBoId(boId);
            Date now = new Date();
            detail.setCreateTime(now);
            detail.setUpdateTime(now);
            detail.setState(FunctionDetailStateEnum.CREATING.getCode());
            detail.setCreateState(FunctionDetailCreateStateEnum.CREATING.getCode());
            detail.setCreateMode(FunctionCreateModeEnum.IDEA_GENERATE.getCode());
            functionDetailDao.insertSelective(detail);
            logger.info("[portal-save] create code={}", detail.getCode());
            return detail.getId();
        }
        Long functionId = existing.getId();
        detail.setId(functionId);
        detail.setUpdateBoId(boId);
        detail.setUpdateTime(new Date());
        // 编辑：重置 createState 进入生成流程；已发布技能保留 lifecycle state
        detail.setCreateState(FunctionDetailCreateStateEnum.CREATING.getCode());
        if (FunctionDetailStateEnum.PUBLISHED.matches(existing.getState())) {
            detail.setState(null);
        } else {
            detail.setState(FunctionDetailStateEnum.CREATING.getCode());
        }
        functionDetailDao.updateByPrimaryKeySelective(detail);
        logger.info("[portal-save] update code={}", existing.getCode());
        return functionId;
    }

    /** 门户保存身份上下文（新建/编辑分支合并结果）。 */
    private record PortalSaveContext(
        FunctionDetail existing,
        Long excludeId,
        String englishName,
        int ownerType,
        String ownerId,
        String code
    ) {
        void applyTo(FunctionDetail detail) {
            detail.setEnglishName(englishName);
            detail.setOwnerType(ownerType);
            detail.setOwnerId(ownerId);
            detail.setCode(code);
        }
    }

    /** resolvePortalSaveContext 结果：error 非空时须 fail 返回。 */
    private record ResolvedPortalSave(Optional<String> error, PortalSaveContext context) {
        static ResolvedPortalSave ok(PortalSaveContext context) {
            return new ResolvedPortalSave(Optional.empty(), context);
        }

        static ResolvedPortalSave fail(String message) {
            return new ResolvedPortalSave(Optional.of(message), null);
        }
    }

    /** LLM 生成英文名：先追加 -datahub 后缀，再归属内查重；失败或重复时最多重试 3 次。 */
    @NotNull
    private String getEnglishNameByLLMWithRetry(SkillSaveRequest request, Long excludeId, Long boId,
                                                int ownerType, String ownerId, int datasetFetchMode) {
        boolean duplicateFailure = false;
        for (int attempt = 0; attempt < 3; attempt++) {
            Optional<String> englishNameOptional =
                functionEnglishNameGenerateComponent.suggest(request.getName(), request.getDescription());
            if (englishNameOptional.isEmpty()) {
                logger.warn("saveAndUpdate() 生成英文名称失败，第{}次尝试, name={}, description={}",
                    attempt + 1, request.getName(), request.getDescription());
                continue;
            }
            String candidate = FunctionEnglishNameUtils.applyEnglishNameSuffixForFetchMode(
                englishNameOptional.get(), datasetFetchMode);
            Optional<String> validateErr = FunctionEnglishNameUtils.validate(candidate);
            if (validateErr.isPresent()) {
                logger.warn("saveAndUpdate() 英文名称格式无效，第{}次尝试, englishName={}, msg={}",
                    attempt + 1, candidate, validateErr.get());
                continue;
            }
            if (functionDetailDao.selectByEnglishNameAndOwner(candidate, ownerType, ownerId, excludeId) != null) {
                duplicateFailure = true;
                logger.warn("saveAndUpdate() 英文名称重复，第{}次尝试重新生成, englishName={}, ownerType={}, ownerId={}",
                    attempt + 1, candidate, ownerType, ownerId);
                continue;
            }
            logger.info("[portal-save] englishName generated, name={}, englishName={}, attempt={}",
                request.getName(), candidate, attempt + 1);
            return candidate;
        }
        if (duplicateFailure) {
            logger.warn("saveAndUpdate() 英文名称重复，已重试3次, name={}, ownerType={}, ownerId={}",
                request.getName(), ownerType, ownerId);
            throw new RuntimeException("英文名称不能重复");
        }
        logger.warn("saveAndUpdate() 生成英文名称失败，已重试3次, name={}, description={}",
            request.getName(), request.getDescription());
        throw new RuntimeException("生成英文名称失败，请重试");
    }

    @NotNull
    private JSONObject buildReqContent(SkillSaveRequest request, Long boId, FunctionDetail detail, int ownerType,
                                       String englishName, List<String> datasetIds, String datasetToken,
                                       List<Long> toolIds, String code, int datasetFetchMode) {
        JSONObject reqContent = new JSONObject();
        reqContent.put("code", code);
        reqContent.put("description", detail.getDescription());
        reqContent.put("ownerType", ownerType);
        reqContent.put("name", englishName);
        reqContent.put("name_cn", detail.getName());
        reqContent.put("userId", boId);
        reqContent.put("instruction", request.getInstruction());
        reqContent.put("dataset_fetch_mode", datasetFetchMode);
        reqContent.put("dataset_meta_list", new ArrayList<>());
        reqContent.put("skill_meta_list", new ArrayList<>());
        if (!CollectionUtils.isEmpty(datasetIds)) {
            // 写 skill-meta 前失效片段缓存，避免 Apollo/转换规则变更后仍命中旧 in_parameters
            apiSetClient.deleteDatasetMetabaseItemCacheForIds(datasetIds);
            JSONArray datasetMetaList = apiSetClient.getDatasetMetaListForSkillMetabase(datasetIds, datasetToken);
            reqContent.put("dataset_meta_list", datasetMetaList);
        }
        if (!CollectionUtils.isEmpty(toolIds)) {
            // 创建技能写入 skill-meta：url 用 Proxy 覆盖，后续工具调用走鉴权代发
            Map<Long, JSONObject> skillJsonMap =
                    skillDetailService.getSkillDetailInnerJsonMapByIds(toolIds, true);
            reqContent.put("skill_meta_list", new ArrayList<>(skillJsonMap.values()));
        }
        return reqContent;
    }

    @Override
    public Long resolveCreateSkillSkillId() {
        return resolveCreateSkillSkillId(null);
    }

    @Override
    public Long resolveCreateSkillSkillId(Integer datasetFetchMode) {
        int mode = DatasetFetchModeEnum.resolveCode(datasetFetchMode);
        boolean datahub = DatasetFetchModeEnum.DATAHUB.getCode() == mode;
        String configuredId = datahub ? createSkillDatahubSkillId : createSkillSkillId;
        if (StringUtils.isBlank(configuredId)) {
            logger.error("createSkillSkillId is blank, datasetFetchMode={}", mode);
            throw new RuntimeException(datahub ? "请配置 DataHub 创建技能" : "请配置创建技能");
        }
        return Long.parseLong(configuredId.trim());
    }

    private Long resolveCreateSkillExecuteBotId() {
        if (StringUtils.isBlank(createSkillExecuteBotId)) {
            logger.error("createSkillExecuteBotId is blank");
            throw new RuntimeException("请配置创建技能执行通道");
        }
        return Long.parseLong(createSkillExecuteBotId);
    }

    @Override
    public SkillSaveRequest getDetailByCode(String code) {
        if (StringUtils.isBlank(code)) {
            return null;
        }
        FunctionDetail detail = functionDetailDao.selectByCode(StringUtils.trim(code));
        if (detail == null || FunctionDetailStateEnum.DELETED.matches(detail.getState())) {
            return null;
        }
        Long functionId = detail.getId();

        // 1. 主档字段
        SkillSaveRequest vo = new SkillSaveRequest();
        vo.setFunctionId(functionId);
        vo.setIsFarmFunction(detail.getIsFarmFunction());
        vo.setCode(detail.getCode());
        vo.setName(detail.getName());
        vo.setEnglishName(detail.getEnglishName());
        vo.setOwnerType(detail.getOwnerType());
        vo.setDescription(detail.getDescription());
        vo.setIcon(detail.getIcon());
        vo.setPrompt(detail.getPrompt());
        vo.setRoleDefinition(detail.getRoleDefinition());
        vo.setInstruction(detail.getInstruction());
        vo.setResourceBindType(detail.getResourceBindType());
        vo.setDatasetFetchMode(DatasetFetchModeEnum.resolveCode(detail.getDatasetFetchMode()));
        vo.setVersionType(detail.getVersionType());
        vo.setState(detail.getState());
        vo.setCreateState(detail.getCreateState());
        vo.setCreateMode(detail.getCreateMode());
        vo.setShowUpdate(FunctionDetailCreateStateEnum.CREATION_COMPLETE.matches(detail.getCreateState()));
        vo.setShowPublish(FunctionDetailCreateStateEnum.CREATION_COMPLETE.matches(detail.getCreateState())
            && (FunctionDetailStateEnum.CREATING.matches(detail.getState())
                || FunctionDetailStateEnum.PUBLISHED.matches(detail.getState())));
        vo.setShowTest(FunctionDetailCreateStateEnum.PRELIMINARY_CREATED.matches(detail.getCreateState())
            || FunctionDetailCreateStateEnum.CREATION_COMPLETE.matches(detail.getCreateState())
            || FunctionDetailCreateStateEnum.PUBLISHED.matches(detail.getCreateState()));
        // 暂时与 showTest 保持一致
        vo.setShowMockOption(vo.isShowTest());
        vo.setHiddenPromptArea(FunctionDetailStateEnum.PUBLISHED.matches(detail.getState()));

        // 2. 首页分类 function_relation
        List<FunctionRelation> relations =
            functionRelationDao.selectByFunctionIdAndRelationType(functionId, HOMEPAGE_FUNCTION_RELATION_TYPE);
        if (CollectionUtils.isEmpty(relations)) {
            vo.setHomepageFunctionRelationIdList(Collections.emptyList());
        } else {
            vo.setHomepageFunctionRelationIdList(
                relations.stream().map(FunctionRelation::getRelationId).collect(Collectors.toList()));
        }

        // 3. 工具 function_skill
        List<Long> toolIds = functionSkillDao.selectFunctionSkillIdList(functionId);
        vo.setToolIds(CollectionUtils.isEmpty(toolIds) ? Collections.emptyList() : toolIds);

        // 4. 数据集 function_external_binding
        List<FunctionExternalBinding> datasets = functionExternalBindingDao.selectActiveListByFunctionIdAndBindingType(
            functionId, ConstantsSystem.FUNCTION_EXTERNAL_BINDING_TYPE_DATASET);
        if (CollectionUtils.isEmpty(datasets)) {
            vo.setDatasetIds(Collections.emptyList());
        } else {
            vo.setDatasetIds(datasets.stream().map(FunctionExternalBinding::getExternalId).collect(Collectors.toList()));
        }

        // 5. 扩展属性 function_property
        FunctionPropertyParam propertyParam = functionPropertyService.selectPropertyParam(functionId);
        if (propertyParam != null) {
            vo.setIntroduce(propertyParam.getIntroduce());
            vo.setBusinessTypeCode(propertyParam.getBusinessTypeCode());
            vo.setGreeting(propertyParam.getGreeting());
            vo.setSkillExecuteType(propertyParam.getSkillExecuteType());
            if (StringUtils.isNotBlank(propertyParam.getFrequentQuestions())) {
                vo.setFrequentQuestions(Arrays.asList(propertyParam.getFrequentQuestions().split(";")));
            }
            vo.setProcessDescEmpty(StringUtils.isBlank(propertyParam.getProcessDesc()));
            SkillMdDescriptionSupport.extractProcessSummary(
                propertyParam.getProcessDesc(), functionId, detail.getCode())
                .ifPresent(vo::setProcessSummary);
        } else {
            vo.setProcessDescEmpty(true);
        }
        return vo;
    }

    /** 新建技能须按归属类型校验 UniSphere 新增权限（与 register-permissions、归属下拉一致）。 */
    private void assertOwnerCreateAllowed(String cookieHeader, int ownerType, Long groupId, Long enterpriseId) {
        if (ConstantsSystem.isFunctionOwnerSystem(ownerType)) {
            if (!architecturePrivilegesService.hasRegisterFunctionPermission(
                cookieHeader, UniSphereCrudPositionalBit.CREATE, groupId, enterpriseId)) {
                throw new RuntimeException("您没有权限创建系统级技能");
            }
            return;
        }
        if (!architecturePrivilegesService.hasRegisterPersonSkillPermission(
            cookieHeader, UniSphereCrudPositionalBit.CREATE, groupId, enterpriseId)) {
            throw new RuntimeException("您没有权限创建个人级技能");
        }
    }

    private int resolveOwnerType(Integer requestOwnerType) {
        int ownerType = requestOwnerType != null
            ? requestOwnerType : ConstantsSystem.FUNCTION_OWNER_TYPE_SYSTEM;
        if (!ConstantsSystem.isManageOrPortalOwnerType(ownerType)) {
            throw new RuntimeException("数据归属类型无效");
        }
        return ownerType;
    }

    private String resolveOwnerId(int ownerType, Long boId) {
        if (ConstantsSystem.isFunctionOwnerSystem(ownerType)) {
            return "0";
        }
        if (boId == null) {
            throw new RuntimeException("用户未登录");
        }
        return String.valueOf(boId);
    }

    private String resolveEnglishName(SkillSaveRequest request, int ownerType, String ownerId, Long excludeId,
                                    boolean isNew, String existingEnglishName) {
        if (StringUtils.isBlank(request.getEnglishName())) {
            if (isNew) {
                throw new RuntimeException("英文名称不能为空");
            }
            return existingEnglishName;
        }
        String englishName = request.getEnglishName().trim();
        Optional<String> englishNameErr = FunctionEnglishNameUtils.validate(englishName);
        if (englishNameErr.isPresent()) {
            logger.warn("[portal-save] english name :{} error, msg:{}", englishName, englishNameErr.get());
            throw new RuntimeException(englishNameErr.get());
        }

        return englishName;
    }

    private FunctionDetail buildDetail(SkillSaveRequest request) {
        FunctionDetail detail = new FunctionDetail();
        detail.setName(request.getName());
        detail.setDescription(request.getDescription());
        detail.setIcon(request.getIcon());
        detail.setPrompt(request.getPrompt());
        detail.setRoleDefinition(request.getRoleDefinition());
        detail.setInstruction(request.getInstruction());
        detail.setResourceBindType(request.getResourceBindType());
        detail.setVersionType(FunctionVersionTypeEnum.STANDARD.getCode());
        return detail;
    }

    /** 新建主档写入 {@code dataset_fetch_mode}；编辑不落库该字段。 */
    private void applyDatasetFetchModeForPortalPersist(boolean isNew, FunctionDetail detail, SkillSaveRequest request) {
        if (isNew) {
            detail.setDatasetFetchMode(DatasetFetchModeEnum.resolveCode(request.getDatasetFetchMode()));
        } else {
            detail.setDatasetFetchMode(null);
        }
    }

    private void resolveAndValidateVersionTypeForInsert(FunctionDetail detail, int defaultVersionType) {
        Integer raw = detail.getVersionType();
        if (raw == null) {
            detail.setVersionType(defaultVersionType);
            raw = defaultVersionType;
        }
        if (!FunctionVersionTypeEnum.isValid(raw)) {
            throw new RuntimeException("技能版本类型无效");
        }
        FunctionVersionTypeEnum versionType = FunctionVersionTypeEnum.resolve(raw);
        if (versionType.requiresInstructionOnCreate() && StringUtils.isBlank(detail.getInstruction())) {
            throw new RuntimeException("标准版技能的操作说明(instruction)不能为空");
        }
    }

    private void validateVersionTypeOnUpdate(SkillSaveRequest request, FunctionDetail existing) {
        if (request.getVersionType() != null && !FunctionVersionTypeEnum.isValid(request.getVersionType())) {
            throw new RuntimeException("技能版本类型无效");
        }
    }

    private String generateCode() {
        for (int attempt = 0; attempt < 3; attempt++) {
            String code = UUID.randomUUID().toString().replace("-", "");
            if (functionDetailDao.selectByCode(code) == null) {
               return code;
            }
        }
        throw new RuntimeException("系统繁忙，请重试");
    }

    private void saveHomepageFunctionRelation(Long functionId, List<Long> relationIdList, Long boId) {
        FunctionRelationParam relationParam = new FunctionRelationParam();
        relationParam.setFunctionId(functionId);
        relationParam.setRelationIdList(relationIdList);
        functionRelationService.updateHomepageFunctionRelation(relationParam, boId);
    }

    /** 门户创建/更新技能默认归属 {@link FunctionCategoryEnum#AI_BRAIN}。 */
    private void ensureAiBrainCategory(Long functionId, Long boId) {
        FunctionDetailParam categoryParam = new FunctionDetailParam();
        categoryParam.setId(functionId);
        categoryParam.setCategoryList(List.of(FunctionCategoryEnum.AI_BRAIN.getCode()));
        functionCategoryService.updateCategory(categoryParam, boId);
    }

    private void saveTools(Long functionId, List<Long> toolIds, Integer resourceBindType, Long boId) {
        ResourceBindTypeEnum bindType = ResourceBindTypeEnum.resolve(resourceBindType);
        if (!bindType.allowsToolBinding()) {
            return;
        }
        functionSkillDao.deleteByFunctionId(functionId);
        if (!CollectionUtils.isEmpty(toolIds)) {
            List<FunctionSkill> skills = new ArrayList<>();
            Integer maxSort = functionSkillDao.getMaxSort(functionId);
            int sort = (maxSort != null ? maxSort : 0) + 1;
            Date now = new Date();
            for (Long skillId : toolIds) {
                FunctionSkill fs = new FunctionSkill();
                fs.setFunctionId(functionId);
                fs.setSkillId(skillId);
                fs.setSort(sort++);
                fs.setCreateBy(boId);
                fs.setUpdateBy(boId);
                fs.setCreateTime(now);
                fs.setUpdateTime(now);
                skills.add(fs);
            }
            functionSkillDao.batchInsert(skills);
        }
    }

    private void saveDatasets(Long functionId, List<String> datasetIds, Integer resourceBindType, Long boId) {
        ResourceBindTypeEnum bindType = ResourceBindTypeEnum.resolve(resourceBindType);
        if (!bindType.allowsDatasetBinding()) {
            return;
        }
        functionExternalBindingDao.deleteAllByFunctionIdAndBindingType(
            functionId, ConstantsSystem.FUNCTION_EXTERNAL_BINDING_TYPE_DATASET);
        if (!CollectionUtils.isEmpty(datasetIds)) {
            List<FunctionExternalBinding> bindings = new ArrayList<>();
            Date now = new Date();
            for (int i = 0; i < datasetIds.size(); i++) {
                FunctionExternalBinding feb = new FunctionExternalBinding();
                feb.setFunctionId(functionId);
                feb.setBindingType(ConstantsSystem.FUNCTION_EXTERNAL_BINDING_TYPE_DATASET);
                feb.setExternalId(datasetIds.get(i));
                feb.setSort(i + 1);
                feb.setStatus(ConstantsSystem.FUNCTION_EXTERNAL_BINDING_STATUS_NORMAL);
                feb.setCreateBy(boId);
                feb.setUpdateBy(boId);
                feb.setCreateTime(now);
                feb.setUpdateTime(now);
                bindings.add(feb);
            }
            functionExternalBindingDao.batchInsert(bindings);
        }
    }

    private void saveProperty(Long functionId, SkillSaveRequest request, Long boId) {
        FunctionPropertyParam propertyParam = new FunctionPropertyParam();
        propertyParam.setIntroduce(request.getIntroduce());
        propertyParam.setBusinessTypeCode(request.getBusinessTypeCode());
        propertyParam.setGreeting(request.getGreeting());
        propertyParam.setSkillExecuteType(
            request.getSkillExecuteType() != null ? request.getSkillExecuteType() : 1);
        if (!CollectionUtils.isEmpty(request.getFrequentQuestions())) {
            propertyParam.setFrequentQuestionList(request.getFrequentQuestions());
        }
        functionPropertyService.saveOrUpdateFunctionProperty(propertyParam, boId, functionId);
    }

    @Override
    public SysResult<?> publishSkill(String code, Long loginUserBoId, JSONObject param) {
        if (StringUtils.isBlank(code)) {
            return SysResult.fail("code不能为空");
        }
        FunctionDetail detail = functionDetailDao.selectByCode(StringUtils.trim(code));
        if (detail == null) {
            return SysResult.fail("技能不存在");
        }
        Long functionId = detail.getId();
        Integer state = detail.getState();
        Integer createState = detail.getCreateState();
        if (state == null || FunctionDetailStateEnum.DELETED.matches(state)) {
            return SysResult.fail("技能不存在");
        }
        if (FunctionDetailCreateStateEnum.CREATING.matches(createState)) {
            return SysResult.fail("技能生成中，请等待完成后再发布");
        }
        if (FunctionDetailCreateStateEnum.CREATION_FAILED.matches(createState)) {
            return SysResult.fail("技能创建失败，请重新保存后再发布");
        }
        if (FunctionDetailCreateStateEnum.BASIC_DATA_ONLY.matches(createState)) {
            return SysResult.fail("技能基本数据已生成但后续步骤未成功，请重新保存后再发布");
        }
        if (FunctionDetailCreateStateEnum.PUBLISHED.matches(createState)) {
            return SysResult.fail("技能已发布，请先保存修改后再发布");
        }
        if (!FunctionDetailCreateStateEnum.CREATION_COMPLETE.matches(createState)) {
            return SysResult.fail("技能尚未创建完成，无法发布");
        }
        // 1. 读取 process_desc 并写入沙箱 tar
        FunctionPropertyParam propertyParam = functionPropertyService.selectPropertyParam(functionId);
        String processDesc = propertyParam != null ? propertyParam.getProcessDesc() : null;
        Optional<String> writeErr = writeSkillProcessDescToSandbox(detail, processDesc);
        if (writeErr.isPresent()) {
            return SysResult.fail(writeErr.get());
        }
        // 2. 发布：state→1（已发布），createState→5（已发布）
        functionDetailDao.updateStateById(functionId, FunctionDetailStateEnum.PUBLISHED.getCode());
        functionDetailDao.updateCreateStateById(functionId, FunctionDetailCreateStateEnum.PUBLISHED.getCode());
        clearCaches(functionId);
        String factoryIdStr = param == null ? null : param.getString("factoryId");
        logger.info("publishSkill() code={} state {}→1 createState {}→5 factoryId={} boId={}",
            code, state, createState, factoryIdStr, loginUserBoId);
        functionChangedEventPublisher.publishChanged(functionId);
        return SysResult.success();
    }

    /**
     * 将 process_desc 写入沙箱技能 tar 包（发布时调用）。
     */
    private Optional<String> writeSkillProcessDescToSandbox(FunctionDetail detail, String processDesc) {
        if (StringUtils.isBlank(processDesc)) {
            logger.warn("[portal-publish] processDesc is blank, code={}", detail.getCode());
            return Optional.of("资源不存在");
        }
        if (StringUtils.isBlank(detail.getEnglishName())) {
            logger.warn("[portal-publish] englishName is blank, code={}", detail.getCode());
            return Optional.of("英文名称不能为空");
        }
        ProcessDescGenerateClient.WriteFileResult writeFileResult = processDescGenerateClient.writeTarFile(
            detail.getOwnerId(),
            detail.getEnglishName(),
            ConstantsSystem.isFunctionOwnerSystem(detail.getOwnerType()),
            processDesc);
        if (!writeFileResult.isOk()) {
            logger.warn("[portal-publish] write sandbox failed, code={}, result={}", detail.getCode(), writeFileResult);
            return Optional.of("写入沙箱失败");
        }
        return Optional.empty();
    }

    private void clearCaches(Long functionId) {
        FunctionDetail detail = functionDetailDao.selectByPrimaryKey(functionId);
        String code = detail != null ? detail.getCode() : null;
        cacheManageService.evictFunctionDetailWriteCaches(code, functionId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysResult<?> deleteSkill(String code, Long boId) {
        if (boId == null) {
            return SysResult.fail("用户未登录");
        }
        String trimmedCode = StringUtils.trimToNull(code);
        if (trimmedCode == null) {
            return SysResult.fail("code不能为空");
        }
        logger.info("[portal-delete] start boId={}, code={}", boId, trimmedCode);

        FunctionDetail detail = functionDetailDao.selectByCode(trimmedCode);
        if (detail == null) {
            logger.info("[portal-delete] idempotent, record not found, code={}", trimmedCode);
            return SysResult.success();
        }
        if (FunctionDetailStateEnum.DELETED.matches(detail.getState())) {
            logger.info("[portal-delete] idempotent, already deleted, code={}", trimmedCode);
            return SysResult.success();
        }

        Optional<String> validateErr = validatePortalDeleteAllowed(detail, boId);
        if (validateErr.isPresent()) {
            logger.warn("[portal-delete] rejected, code={}, reason={}", trimmedCode, validateErr.get());
            return SysResult.fail(validateErr.get());
        }

        Long functionId = detail.getId();
        Integer ownerType = detail.getOwnerType();
        if (ownerType != null && ownerType == ConstantsSystem.FUNCTION_OWNER_TYPE_SYSTEM) {
            physicalDeletePortalFunction(detail, trimmedCode, functionId);
            logger.info("[portal-delete] physical done, boId={}, code={}, functionId={}", boId, trimmedCode, functionId);
        } else {
            logicalDeletePortalFunction(detail, trimmedCode, functionId, boId);
            logger.info("[portal-delete] logical done, boId={}, code={}, functionId={}", boId, trimmedCode, functionId);
        }
        return SysResult.success();
    }

    @Override
    public boolean isPortalDeleteAllowed(FunctionDetail detail, Long operatorBoId) {
        if (detail == null || operatorBoId == null) {
            return false;
        }
        if (FunctionDetailStateEnum.DELETED.matches(detail.getState())) {
            return false;
        }
        return validatePortalDeleteAllowed(detail, operatorBoId).isEmpty();
    }

    @Override
    public void enrichPortalDeleteAllowed(List<FunctionSimpleDetailVo> items, Long operatorBoId) {
        if (CollectionUtils.isEmpty(items) || operatorBoId == null) {
            return;
        }
        String operatorBoIdStr = String.valueOf(operatorBoId);
        List<FunctionSimpleDetailVo> needDbCheck = new ArrayList<>();
        List<Long> systemFunctionIdsForUniSphere = new ArrayList<>();
        for (FunctionSimpleDetailVo item : items) {
            Boolean decided = resolvePortalDeleteAllowedWithoutDb(item, operatorBoId, operatorBoIdStr);
            if (decided != null) {
                item.setAllowDelete(decided);
                continue;
            }
            needDbCheck.add(item);
            if (isSystemOwnerType(item.getOwnerType()) && item.getId() != null) {
                systemFunctionIdsForUniSphere.add(item.getId());
            }
        }
        if (needDbCheck.isEmpty()) {
            return;
        }
        Set<Long> uniSphereBoundFunctionIds = systemFunctionIdsForUniSphere.isEmpty()
            ? Collections.emptySet()
            : functionExternalBindingService.findFunctionIdsWithActiveBinding(
                systemFunctionIdsForUniSphere, ConstantsSystem.FUNCTION_EXTERNAL_BINDING_TYPE_UNISPHERE);
        Set<String> digitalHumanBoundCodes = loadDigitalHumanBoundFunctionCodes(needDbCheck);
        for (FunctionSimpleDetailVo item : needDbCheck) {
            item.setAllowDelete(resolvePortalDeleteAllowedWithDbData(
                item, uniSphereBoundFunctionIds, digitalHumanBoundCodes));
        }
    }

    /**
     * @return 已判定则返回 true/false；需 DB 校验时返回 null
     */
    private static Boolean resolvePortalDeleteAllowedWithoutDb(
        FunctionSimpleDetailVo item, Long operatorBoId, String operatorBoIdStr) {
        if (item == null) {
            return false;
        }
        if (FunctionDetailStateEnum.DELETED.matches(item.getState())) {
            return false;
        }
        Integer versionType = item.getVersionType();
        if (versionType == null || !FunctionVersionTypeEnum.STANDARD.matches(versionType)) {
            return false;
        }
        int ownerType = normalizeOwnerType(item.getOwnerType());
        if (ownerType != ConstantsSystem.FUNCTION_OWNER_TYPE_SYSTEM
            && ownerType != ConstantsSystem.FUNCTION_OWNER_TYPE_USER) {
            return false;
        }
        if (ownerType == ConstantsSystem.FUNCTION_OWNER_TYPE_USER) {
            String ownerId = item.getOwnerId();
            if (StringUtils.isBlank(ownerId) || !ownerId.equals(operatorBoIdStr)) {
                return false;
            }
            return null;
        }
        Long createBoId = item.getCreateBoId();
        if (createBoId == null || !createBoId.equals(operatorBoId)) {
            return false;
        }
        return null;
    }

    private static boolean resolvePortalDeleteAllowedWithDbData(
        FunctionSimpleDetailVo item, Set<Long> uniSphereBoundFunctionIds, Set<String> digitalHumanBoundCodes) {
        if (isSystemOwnerType(item.getOwnerType())) {
            Long functionId = item.getId();
            if (functionId != null && uniSphereBoundFunctionIds.contains(functionId)) {
                return false;
            }
        }
        String code = StringUtils.trimToNull(item.getFunctionCode());
        return code == null || !digitalHumanBoundCodes.contains(code);
    }

    private Set<String> loadDigitalHumanBoundFunctionCodes(List<FunctionSimpleDetailVo> items) {
        List<String> codes = items.stream()
            .map(FunctionSimpleDetailVo::getFunctionCode)
            .map(StringUtils::trimToNull)
            .filter(Objects::nonNull)
            .distinct()
            .toList();
        if (codes.isEmpty()) {
            return Collections.emptySet();
        }
        List<DigitalFunction> rows = digitalFunctionDao.selectByFunctionCodeList(codes);
        if (CollectionUtils.isEmpty(rows)) {
            return Collections.emptySet();
        }
        return rows.stream()
            .map(DigitalFunction::getFunctionCode)
            .map(StringUtils::trimToNull)
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());
    }

    private static int normalizeOwnerType(Integer ownerType) {
        return ownerType == null ? ConstantsSystem.FUNCTION_OWNER_TYPE_SYSTEM : ownerType;
    }

    private static boolean isSystemOwnerType(Integer ownerType) {
        return normalizeOwnerType(ownerType) == ConstantsSystem.FUNCTION_OWNER_TYPE_SYSTEM;
    }

    /**
     * 门户删除准入校验；通过返回 empty，失败返回用户可见文案。
     */
    private Optional<String> validatePortalDeleteAllowed(FunctionDetail detail, Long operatorBoId) {
        if (detail == null) {
            return Optional.of("技能不存在");
        }
        Integer versionType = detail.getVersionType();
        if (versionType == null || !FunctionVersionTypeEnum.STANDARD.matches(versionType)) {
            return Optional.of("暂不支持删除该版本技能");
        }
        Integer ownerType = detail.getOwnerType();
        if (ownerType == null) {
            ownerType = ConstantsSystem.FUNCTION_OWNER_TYPE_SYSTEM;
        }
        if (ownerType != ConstantsSystem.FUNCTION_OWNER_TYPE_SYSTEM
            && ownerType != ConstantsSystem.FUNCTION_OWNER_TYPE_USER) {
            return Optional.of("数据归属类型无效");
        }
        if (ownerType == ConstantsSystem.FUNCTION_OWNER_TYPE_USER) {
            String ownerId = detail.getOwnerId();
            if (StringUtils.isBlank(ownerId) || !ownerId.equals(String.valueOf(operatorBoId))) {
                return Optional.of("您没有权限删除该技能");
            }
        } else {
            Long createBoId = detail.getCreateBoId();
            if (createBoId == null || !createBoId.equals(operatorBoId)) {
                return Optional.of("您没有权限删除该技能");
            }
            List<FunctionExternalBinding> uniSphereBindings = functionExternalBindingService.listActive(
                detail.getId(), ConstantsSystem.FUNCTION_EXTERNAL_BINDING_TYPE_UNISPHERE);
            if (!CollectionUtils.isEmpty(uniSphereBindings)) {
                return Optional.of("该技能已注册权限中心，无法删除");
            }
        }
        return assertNotBoundToDigitalHuman(detail.getCode());
    }

    private Optional<String> assertNotBoundToDigitalHuman(String functionCode) {
        List<DigitalFunction> digitalFunctions = digitalFunctionDao.selectByFunctionCode(functionCode);
        if (CollectionUtils.isEmpty(digitalFunctions)) {
            return Optional.empty();
        }
        String humanIdStr = digitalFunctions.stream()
            .map(item -> item.getHumanId().toString())
            .distinct()
            .collect(Collectors.joining(","));
        return Optional.of(String.format("该技能绑定了数字人:%s，请先解除绑定后再删除", humanIdStr));
    }

    private void physicalDeletePortalFunction(FunctionDetail detail, String code, Long functionId) {
        functionChangedEventPublisher.publishDeleted(detail);
        functionDetailDao.deleteByCode(code);
        functionPropertyService.deleteByFunctionId(functionId);
        associateHumanService.deleteByBusinessIdAndType(functionId, 1);
        functionRelationDao.deleteByFunctionIdAndRelationType(functionId, HOMEPAGE_FUNCTION_RELATION_TYPE);
        functionSkillDao.deleteByFunctionId(functionId);
        functionExternalBindingDao.deleteAllByFunctionIdAndBindingType(
            functionId, ConstantsSystem.FUNCTION_EXTERNAL_BINDING_TYPE_DATASET);
        functionExternalBindingDao.deleteAllByFunctionIdAndBindingType(
            functionId, ConstantsSystem.FUNCTION_EXTERNAL_BINDING_TYPE_UNISPHERE);
        functionExternalBindingService.evictActiveBindingCacheForFunctionId(functionId);
        redisCache.deleteObject(RedisConstants.MAX_ORDER_BY_TYPE + "function_detail");
        cacheManageService.evictFunctionDetailWriteCaches(code, functionId);
    }

    private void logicalDeletePortalFunction(FunctionDetail detail, String code, Long functionId, Long boId) {
        functionChangedEventPublisher.publishDeleted(detail);
        FunctionDetail patch = new FunctionDetail();
        patch.setId(functionId);
        patch.setState(FunctionDetailStateEnum.DELETED.getCode());
        patch.setUpdateBoId(boId);
        patch.setUpdateTime(new Date());
        functionDetailDao.updateByPrimaryKeySelective(patch);
        cacheManageService.evictFunctionDetailWriteCaches(code, functionId);
    }

    /**
     * 个人级同名复活：命中 state=-1 时将 request.code 设为原 code 并返回 true。
     */
    private boolean tryReviveDeletedPersonalSkillByName(SkillSaveRequest request, Long boId) {
        int ownerType = resolveOwnerType(request.getOwnerType());
        if (ownerType != ConstantsSystem.FUNCTION_OWNER_TYPE_USER) {
            return false;
        }
        String ownerId = resolveOwnerId(ownerType, boId);
        int datasetFetchMode = DatasetFetchModeEnum.resolveCode(request.getDatasetFetchMode());
        FunctionDetail deleted = functionDetailDao.selectByNameAndOwner(
            request.getName(), ownerType, ownerId, null, datasetFetchMode);
        if (deleted == null || !FunctionDetailStateEnum.DELETED.matches(deleted.getState())) {
            return false;
        }
        request.setCode(deleted.getCode());
        logger.info("[portal-save] revive deleted personal skill, boId={}, name={}, code={}",
            boId, request.getName(), deleted.getCode());
        return true;
    }
}
