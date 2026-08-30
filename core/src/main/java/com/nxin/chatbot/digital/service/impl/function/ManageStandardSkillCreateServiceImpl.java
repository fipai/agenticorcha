package com.nxin.chatbot.digital.service.impl.function;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.client.ProcessDescGenerateClient;
import com.nxin.chatbot.common.constants.ConstantsSystem;
import com.nxin.chatbot.common.utils.business.FunctionEnglishNameUtils;
import com.nxin.chatbot.digital.support.FunctionEnglishNameGenerateComponent;
import com.nxin.chatbot.digital.dao.FunctionDetailDao;
import com.nxin.chatbot.digital.dao.FunctionExternalBindingDao;
import com.nxin.chatbot.digital.dao.FunctionPropertyDao;
import com.nxin.chatbot.digital.dao.FunctionSkillDao;
import com.nxin.chatbot.digital.domain.function.FunctionDetail;
import com.nxin.chatbot.digital.domain.function.FunctionExternalBinding;
import com.nxin.chatbot.digital.domain.function.FunctionProperty;
import com.nxin.chatbot.digital.domain.function.FunctionSkill;
import com.nxin.chatbot.digital.domain.function.SkillSaveRequest;
import com.nxin.chatbot.digital.domain.param.FunctionDetailParam;
import com.nxin.chatbot.digital.domain.param.FunctionPropertyParam;
import com.nxin.chatbot.digital.domain.param.FunctionRelationParam;
import com.nxin.chatbot.digital.enums.DatasetFetchModeEnum;
import com.nxin.chatbot.digital.enums.FunctionCategoryEnum;
import com.nxin.chatbot.digital.enums.FunctionCreateModeEnum;
import com.nxin.chatbot.digital.enums.FunctionDetailCreateStateEnum;
import com.nxin.chatbot.digital.enums.FunctionDetailStateEnum;
import com.nxin.chatbot.digital.enums.FunctionVersionTypeEnum;
import com.nxin.chatbot.digital.enums.ResourceBindTypeEnum;
import com.nxin.chatbot.digital.event.FunctionChangedEventPublisher;
import com.nxin.chatbot.digital.service.CacheManageService;
import com.nxin.chatbot.digital.service.SkillDetailService;
import com.nxin.chatbot.digital.service.architecture.ArchitecturePrivilegesService;
import com.nxin.chatbot.digital.service.function.FunctionCategoryService;
import com.nxin.chatbot.digital.service.function.FunctionPortalCreateService;
import com.nxin.chatbot.digital.service.function.FunctionPropertyService;
import com.nxin.chatbot.digital.service.function.FunctionPropertySkillMdService;
import com.nxin.chatbot.digital.service.function.FunctionRelationService;
import com.nxin.chatbot.digital.service.function.ManageStandardSkillCreateService;
import com.nxin.chatbot.digital.support.ProcessDescTarSupport;
import com.nxin.chatbot.digital.support.SkillMdDescriptionSupport;
import com.nxin.chatbot.enterprise.support.EnterpriseBindingScopeSupport;
import com.nxin.chatbot.enterprise.support.EnterpriseOrgContext;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * 管理端标准技能保存/编辑（tar 导入 + 工具提示词创建）。
 */
@Service
public class ManageStandardSkillCreateServiceImpl implements ManageStandardSkillCreateService {

    private static final Logger logger = LoggerFactory.getLogger(ManageStandardSkillCreateServiceImpl.class);

    @Resource
    private FunctionDetailDao functionDetailDao;
    @Resource
    private FunctionSkillDao functionSkillDao;
    @Resource
    private FunctionExternalBindingDao functionExternalBindingDao;
    @Resource
    private FunctionPropertyDao functionPropertyDao;
    @Resource
    private FunctionPropertyService functionPropertyService;
    @Resource
    private FunctionPropertySkillMdService functionPropertySkillMdService;
    @Resource
    private FunctionRelationService functionRelationService;
    @Resource
    private FunctionCategoryService functionCategoryService;
    @Resource
    private ArchitecturePrivilegesService architecturePrivilegesService;
    @Resource
    private ProcessDescGenerateClient processDescGenerateClient;
    @Resource
    private FunctionEnglishNameGenerateComponent functionEnglishNameGenerateComponent;
    @Resource
    private CacheManageService cacheManageService;
    @Resource
    private FunctionChangedEventPublisher functionChangedEventPublisher;
    @Resource
    private FunctionPortalCreateService functionPortalCreateService;
    @Resource
    private SkillDetailService skillDetailService;
    @Resource
    private EnterpriseBindingScopeSupport enterpriseBindingScopeSupport;

    @Value("${chatbot.skill.manage.standard.tar-max-bytes:20971520}")
    private int tarMaxBytes;

    @Value("${create.skill.execute.bot.id:}")
    private String createSkillExecuteBotId;

    /**
     * 管理端标准技能保存/编辑：导入写 tar；工具创建写 skill-meta 走 IDEA_GENERATE。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysResult<?> saveOrUpdate(SkillSaveRequest request, Long boId, String cookieHeader) {
        return saveOrUpdateInternal(request, boId, OwnerContext.manage());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysResult<?> saveOrUpdateForEnterprise(SkillSaveRequest request, Long boId,
        Long enterpriseId, Long groupOrgId) {
        if (enterpriseId == null || enterpriseId <= 0) {
            return SysResult.fail("企业上下文无效");
        }
        if (request == null) {
            return SysResult.fail("请求不能为空");
        }
        if (!CollectionUtils.isEmpty(request.getToolIds())) {
            EnterpriseOrgContext org = new EnterpriseOrgContext(enterpriseId, groupOrgId, null, null, null);
            for (Long toolId : request.getToolIds()) {
                enterpriseBindingScopeSupport.assertToolOwned(toolId, org);
            }
        }
        request.setDatasetFetchMode(DatasetFetchModeEnum.LEGACY.getCode());
        request.setDatasetIds(null);
        request.setDatasetToken(null);
        request.setOwnerType(ConstantsSystem.FUNCTION_OWNER_TYPE_ENTERPRISE);
        return saveOrUpdateInternal(request, boId, OwnerContext.enterprise(enterpriseId, groupOrgId));
    }

    private SysResult<?> saveOrUpdateInternal(SkillSaveRequest request, Long boId, OwnerContext ownerContext) {
        boolean isNew = StringUtils.isBlank(request.getCode());
        boolean hasTar = StringUtils.isNotBlank(request.getProcessDesc());
        boolean toolCreate = isNew && !hasTar
            && !CollectionUtils.isEmpty(request.getToolIds())
            && StringUtils.isNotBlank(request.getInstruction());
        logger.info("[manage-standard-save] start boId={}, isNew={}, code={}, hasTar={}, toolCreate={}",
            boId, isNew, request.getCode(), hasTar, toolCreate);

        // 1）入参校验：主档、导入/工具路径、资源绑定
        if (StringUtils.isBlank(request.getName()) || StringUtils.isBlank(request.getDescription())) {
            return SysResult.fail("名称和描述不能为空");
        }
        if (isNew && !hasTar && !toolCreate) {
            if (CollectionUtils.isEmpty(request.getToolIds()) && StringUtils.isBlank(request.getInstruction())) {
                return SysResult.fail("请上传技能包");
            }
            return SysResult.fail("工具创建须选择工具并填写技能提示词");
        }
        if (toolCreate) {
            request.setDatasetFetchMode(DatasetFetchModeEnum.LEGACY.getCode());
            request.setDatasetIds(null);
            request.setDatasetToken(null);
        }
        if (hasTar) {
            Optional<String> tarErr = validateProcessDescTar(request.getProcessDesc());
            if (tarErr.isPresent()) {
                return SysResult.fail(tarErr.get());
            }
        }
        Optional<String> bindErr = normalizeAndValidateManageResourceBinding(request);
        if (bindErr.isPresent()) {
            return SysResult.fail(bindErr.get());
        }
        Optional<String> fetchModeErr = DatasetFetchModeEnum.validateForSave(request.getDatasetFetchMode());
        if (fetchModeErr.isPresent()) {
            return SysResult.fail(fetchModeErr.get());
        }

        // 2）编辑：校验存在且为标准版
        FunctionDetail existing = null;
        if (!isNew) {
            existing = functionDetailDao.selectByCode(StringUtils.trim(request.getCode()));
            if (existing == null || FunctionDetailStateEnum.DELETED.matches(existing.getState())) {
                return SysResult.fail("技能不存在");
            }
            if (!FunctionVersionTypeEnum.isStandard(existing.getVersionType())) {
                return SysResult.fail("仅支持标准版技能");
            }
            Optional<String> fetchModeImmutableErr = DatasetFetchModeEnum.validateImmutableOnUpdate(
                request.getDatasetFetchMode(), existing.getDatasetFetchMode());
            if (fetchModeImmutableErr.isPresent()) {
                return SysResult.fail(fetchModeImmutableErr.get());
            }
            // 编辑沿用库中取数方式，不再因「仅工具」改写入参（与门户创建后不可改一致）
        }

        // 3）解析取数方式（新建须在 LLM 生成英文名前确定，以便按最终名查重）
        int datasetFetchMode = isNew
            ? DatasetFetchModeEnum.resolveCode(request.getDatasetFetchMode())
            : DatasetFetchModeEnum.resolveCode(existing.getDatasetFetchMode());

        // 4）解析归属、英文名、code；新建校验创建权限
        int ownerType;
        String ownerId;
        String englishName;
        String code;
        int createMode;

        if (isNew) {
            if (ownerContext.enterprise()) {
                ownerType = ConstantsSystem.FUNCTION_OWNER_TYPE_ENTERPRISE;
                ownerId = ConstantsSystem.resolveEnterpriseOwnerId(ownerContext.enterpriseId());
            } else {
                ownerType = resolveOwnerType(request.getOwnerType());
                ownerId = resolveOwnerId(ownerType, boId);
                Optional<String> ownerErr = assertManageOwnerCreateAllowed(boId, ownerType);
                if (ownerErr.isPresent()) {
                    return SysResult.fail(ownerErr.get());
                }
            }
            englishName = resolveEnglishNameForNew(request, boId, ownerType, ownerId, datasetFetchMode);
            code = generateCode();
            createMode = toolCreate
                ? FunctionCreateModeEnum.IDEA_GENERATE.getCode()
                : FunctionCreateModeEnum.PACKAGE_IMPORT.getCode();
        } else {
            if (ownerContext.enterprise()
                && (!ConstantsSystem.isFunctionOwnerEnterprise(existing.getOwnerType())
                    || !Objects.equals(existing.getEnterpriseId(), ownerContext.enterpriseId()))) {
                return SysResult.fail("只能编辑本企业技能");
            }
            ownerType = existing.getOwnerType() != null
                ? existing.getOwnerType() : ConstantsSystem.FUNCTION_OWNER_TYPE_SYSTEM;
            ownerId = existing.getOwnerId() != null ? existing.getOwnerId() : "0";
            englishName = existing.getEnglishName();
            code = existing.getCode();
            createMode = existing.getCreateMode() != null
                ? existing.getCreateMode() : FunctionCreateModeEnum.IDEA_GENERATE.getCode();
        }

        // 先追加 -datahub 后缀，再按最终英文名查重
        englishName = FunctionEnglishNameUtils.applyEnglishNameSuffixForFetchMode(englishName, datasetFetchMode);
        Optional<String> englishNameValidateErr = FunctionEnglishNameUtils.validate(englishName);
        if (englishNameValidateErr.isPresent()) {
            return SysResult.fail(englishNameValidateErr.get());
        }

        // 5）归属内中/英文名称唯一
        FunctionDetail dupEnglishName = functionDetailDao.selectByEnglishNameAndOwner(
            englishName, ownerType, ownerId, isNew ? null : existing.getId());
        if (dupEnglishName != null) {
            return SysResult.fail("英文名称不能重复");
        }
        FunctionDetail dupName = functionDetailDao.selectByNameAndOwner(
            request.getName(), ownerType, ownerId, isNew ? null : existing.getId(), datasetFetchMode);
        if (dupName != null) {
            return SysResult.fail("名称不能重复");
        }

        if (StringUtils.isBlank(request.getIcon())) {
            request.setIcon("https://nfs.nxin.com/ef38a9a0-77c0-4451-8a34-64ddb9c42e0a");
        }

        // 6）落库主档、绑定、扩展属性
        Long functionId = persistFunctionDetail(isNew, existing, request, boId, ownerType, ownerId,
            englishName, code, createMode, hasTar, ownerContext);
        saveResourceBindings(functionId, request, boId);
        saveProperty(functionId, request, boId);

        // 7）导入路径：有 tar 时写 process_desc、skill-meta.json、用户空间 tar
        if (hasTar && FunctionCreateModeEnum.PACKAGE_IMPORT.matches(createMode)) {
            writePackageImportSkillMeta(boId, englishName, code);
            saveProcessDesc(functionId, request.getProcessDesc());
            functionPropertySkillMdService.syncFromProcessDescIfStandard(
                functionId, FunctionVersionTypeEnum.STANDARD.getCode(), request.getProcessDesc(), code);
            ProcessDescGenerateClient.WriteFileResult writeResult =
                processDescGenerateClient.writeSkillUserSpaceTarFile(boId, englishName, request.getProcessDesc());
            if (!writeResult.isOk()) {
                logger.warn("[manage-standard-save] write user space tar failed, code={}, result={}", code, writeResult);
                throw new RuntimeException("写入用户空间技能包失败");
            }
        }

        // 8）工具提示词路径：写完整 skill-meta（对齐门户）
        if (FunctionCreateModeEnum.IDEA_GENERATE.matches(createMode)) {
            writeIdeaGenerateSkillMeta(request, boId, ownerType, englishName, code, datasetFetchMode);
        }

        // 9）首页关系、分类
        if (!CollectionUtils.isEmpty(request.getHomepageFunctionRelationIdList())) {
            FunctionRelationParam relationParam = new FunctionRelationParam();
            relationParam.setFunctionId(functionId);
            relationParam.setRelationIdList(request.getHomepageFunctionRelationIdList());
            functionRelationService.updateHomepageFunctionRelation(relationParam, boId);
        }
        if (!CollectionUtils.isEmpty(request.getCategoryList())) {
            FunctionDetailParam categoryParam = new FunctionDetailParam();
            categoryParam.setId(functionId);
            categoryParam.setCategoryList(request.getCategoryList());
            functionCategoryService.updateCategory(categoryParam, boId);
        } else if (isNew) {
            FunctionDetailParam categoryParam = new FunctionDetailParam();
            categoryParam.setId(functionId);
            categoryParam.setCategoryList(List.of(FunctionCategoryEnum.AI_BRAIN.getCode()));
            functionCategoryService.updateCategory(categoryParam, boId);
        }

        // 10）清缓存、发布变更事件
        clearCaches(functionId);
        functionChangedEventPublisher.publishChanged(functionId);

        FunctionDetail saved = functionDetailDao.selectByPrimaryKey(functionId);
        FunctionPropertyParam propertyParam = functionPropertyService.selectPropertyParam(functionId);
        JSONObject result = buildSaveResponse(saved, propertyParam);
        logger.info("[manage-standard-save] done boId={}, functionId={}, code={}, createMode={}",
            boId, functionId, code, saved.getCreateMode());
        return SysResult.success(result);
    }

    /** 复用门户详情，补充 {@code createMode}、{@code processDesc}、{@code createSkillSkillId} 供管理端展示与试运行。 */
    @Override
    public SkillSaveRequest getDetailByCode(String code) {
        SkillSaveRequest vo = functionPortalCreateService.getDetailByCode(code);
        if (vo == null) {
            return null;
        }
        FunctionDetail detail = functionDetailDao.selectByCode(StringUtils.trim(code));
        if (detail != null) {
            vo.setCreateMode(detail.getCreateMode());
        }
        Long functionId = vo.getFunctionId();
        if (functionId != null) {
            FunctionPropertyParam propertyParam = functionPropertyService.selectPropertyParam(functionId);
            if (propertyParam != null) {
                vo.setProcessDesc(propertyParam.getProcessDesc());
            }
        }
        vo.setCreateSkillSkillId(functionPortalCreateService.resolveCreateSkillSkillId(vo.getDatasetFetchMode()));
        return vo;
    }

    /**
     * 协助编辑用户端技能：只更新 process_desc 与用户空间 tar（管理员 + 原用户），不写 skill-meta、不改归属与基本信息。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysResult<?> assistSaveOrUpdate(SkillSaveRequest request, Long boId, String cookieHeader) {
        // 1）权限中心
        if (!architecturePrivilegesService.canAssistEditSkillForManage(cookieHeader)) {
            return SysResult.fail("无协助编辑权限");
        }
        if (boId == null) {
            return SysResult.fail("用户未登录");
        }
        if (request == null || StringUtils.isBlank(request.getCode())) {
            return SysResult.fail("code不能为空");
        }
        if (StringUtils.isBlank(request.getProcessDesc())) {
            return SysResult.fail("请上传技能包");
        }
        Optional<String> tarErr = validateProcessDescTar(request.getProcessDesc());
        if (tarErr.isPresent()) {
            return SysResult.fail(tarErr.get());
        }

        // 2）准入：标准版 + 用户端创建（createMode=1）
        FunctionDetail existing = functionDetailDao.selectByCode(StringUtils.trim(request.getCode()));
        if (existing == null || FunctionDetailStateEnum.DELETED.matches(existing.getState())) {
            return SysResult.fail("技能不存在");
        }
        if (!FunctionVersionTypeEnum.isStandard(existing.getVersionType())) {
            return SysResult.fail("仅支持标准版技能");
        }
        if (!FunctionCreateModeEnum.IDEA_GENERATE.matches(existing.getCreateMode())) {
            return SysResult.fail("仅支持协助编辑用户端创建的技能");
        }
        if (StringUtils.isBlank(existing.getEnglishName())) {
            return SysResult.fail("英文名称不能为空");
        }
        Long spaceBoId = resolveSkillSpaceBoId(existing);
        if (spaceBoId == null) {
            return SysResult.fail("无法解析技能归属用户，无法同步技能包");
        }

        logger.info("[manage-assist-save] start adminBoId={}, spaceBoId={}, code={}, englishName={}",
            boId, spaceBoId, existing.getCode(), existing.getEnglishName());

        // 3）仅更新创建态 / 审计字段，不改名称归属等
        FunctionDetail patch = new FunctionDetail();
        patch.setId(existing.getId());
        patch.setUpdateBoId(boId);
        patch.setUpdateTime(new Date());
        patch.setCreateState(FunctionDetailCreateStateEnum.CREATION_COMPLETE.getCode());
        if (!FunctionDetailStateEnum.PUBLISHED.matches(existing.getState())) {
            patch.setState(FunctionDetailStateEnum.CREATING.getCode());
        }
        functionDetailDao.updateByPrimaryKeySelective(patch);

        // 4）落库 process_desc；写管理员空间 tar（试跑）+ 原用户空间 tar（不同步 meta）
        Long functionId = existing.getId();
        saveProcessDesc(functionId, request.getProcessDesc());
        functionPropertySkillMdService.syncFromProcessDescIfStandard(
            functionId, FunctionVersionTypeEnum.STANDARD.getCode(), request.getProcessDesc(), existing.getCode());

        ProcessDescGenerateClient.WriteFileResult adminWrite =
            processDescGenerateClient.writeSkillUserSpaceTarFile(boId, existing.getEnglishName(), request.getProcessDesc());
        if (!adminWrite.isOk()) {
            logger.warn("[manage-assist-save] write admin space tar failed, code={}, result={}",
                existing.getCode(), adminWrite);
            throw new RuntimeException("写入管理员空间技能包失败");
        }
        ProcessDescGenerateClient.WriteFileResult ownerWrite =
            processDescGenerateClient.writeSkillUserSpaceTarFile(
                spaceBoId, existing.getEnglishName(), request.getProcessDesc());
        if (!ownerWrite.isOk()) {
            logger.warn("[manage-assist-save] write owner space tar failed, code={}, spaceBoId={}, result={}",
                existing.getCode(), spaceBoId, ownerWrite);
            throw new RuntimeException("写入原用户空间技能包失败");
        }

        // 5）清缓存、变更事件
        clearCaches(functionId);
        functionChangedEventPublisher.publishChanged(functionId);

        FunctionDetail saved = functionDetailDao.selectByPrimaryKey(functionId);
        FunctionPropertyParam propertyParam = functionPropertyService.selectPropertyParam(functionId);
        JSONObject result = buildSaveResponse(saved, propertyParam);
        logger.info("[manage-assist-save] done adminBoId={}, functionId={}, code={}",
            boId, functionId, existing.getCode());
        return SysResult.success(result);
    }

    @Override
    public SysResult<?> getAssistDetailByCode(String code, String cookieHeader) {
        if (!architecturePrivilegesService.canAssistEditSkillForManage(cookieHeader)) {
            return SysResult.fail("无协助编辑权限");
        }
        if (StringUtils.isBlank(code)) {
            return SysResult.fail("code不能为空");
        }
        SkillSaveRequest vo = getDetailByCode(StringUtils.trim(code));
        if (vo == null) {
            return SysResult.fail("技能不存在");
        }
        if (!FunctionCreateModeEnum.IDEA_GENERATE.matches(vo.getCreateMode())) {
            return SysResult.fail("仅支持协助编辑用户端创建的技能");
        }
        if (StringUtils.isBlank(vo.getProcessDesc())) {
            return SysResult.fail("暂无标准流程，无法协助编辑");
        }
        return SysResult.success(vo);
    }

    /**
     * 原用户沙箱路径用户 id：个人级取 ownerId，系统级取 createBoId。
     */
    private Long resolveSkillSpaceBoId(FunctionDetail detail) {
        if (detail == null) {
            return null;
        }
        Integer ownerType = detail.getOwnerType();
        if (ownerType != null && ownerType == ConstantsSystem.FUNCTION_OWNER_TYPE_USER) {
            String ownerId = detail.getOwnerId();
            if (StringUtils.isBlank(ownerId)) {
                return null;
            }
            try {
                return Long.parseLong(ownerId.trim());
            } catch (NumberFormatException ex) {
                logger.warn("[manage-assist-save] invalid ownerId={}", ownerId);
                return null;
            }
        }
        return detail.getCreateBoId();
    }

    /** 新建 insert / 编辑 update 主档；导入新建 create_state=完成，工具创建 create_state=生成中。 */
    private Long persistFunctionDetail(boolean isNew, FunctionDetail existing, SkillSaveRequest request,
                                       Long boId, int ownerType, String ownerId, String englishName, String code,
                                       int createMode, boolean hasTar, OwnerContext ownerContext) {
        FunctionDetail detail = new FunctionDetail();
        detail.setName(request.getName());
        detail.setDescription(request.getDescription());
        detail.setIcon(request.getIcon());
        detail.setPrompt(request.getPrompt());
        detail.setRoleDefinition(request.getRoleDefinition());
        detail.setInstruction(request.getInstruction());
        detail.setResourceBindType(request.getResourceBindType());
        if (isNew) {
            detail.setDatasetFetchMode(DatasetFetchModeEnum.resolveCode(request.getDatasetFetchMode()));
        }
        detail.setVersionType(FunctionVersionTypeEnum.STANDARD.getCode());
        detail.setEnglishName(englishName);
        detail.setOwnerType(ownerType);
        detail.setOwnerId(ownerId);
        detail.setUpdateBoId(boId);
        detail.setUpdateTime(new Date());

        if (isNew) {
            detail.setCode(code);
            detail.setCreateBoId(boId);
            detail.setCreateTime(detail.getUpdateTime());
            detail.setIsFarmFunction(false);
            detail.setChannelId(resolveCreateSkillExecuteBotId());
            detail.setState(FunctionDetailStateEnum.CREATING.getCode());
            detail.setCreateMode(createMode);
            if (FunctionCreateModeEnum.IDEA_GENERATE.matches(createMode)) {
                detail.setCreateState(FunctionDetailCreateStateEnum.CREATING.getCode());
            } else {
                detail.setCreateState(FunctionDetailCreateStateEnum.CREATION_COMPLETE.getCode());
            }
            if (ownerContext != null && ownerContext.enterprise()) {
                detail.setEnterpriseId(ownerContext.enterpriseId());
                detail.setGroupOrgId(ownerContext.groupOrgId() != null ? ownerContext.groupOrgId() : 0L);
            }
            functionDetailDao.insertSelective(detail);
            return detail.getId();
        }

        detail.setId(existing.getId());
        if (FunctionCreateModeEnum.IDEA_GENERATE.matches(createMode)) {
            detail.setCreateState(FunctionDetailCreateStateEnum.CREATING.getCode());
            if (FunctionDetailStateEnum.PUBLISHED.matches(existing.getState())) {
                detail.setState(null);
            } else {
                detail.setState(FunctionDetailStateEnum.CREATING.getCode());
            }
        } else if (hasTar && FunctionCreateModeEnum.PACKAGE_IMPORT.matches(createMode)) {
            detail.setCreateState(FunctionDetailCreateStateEnum.CREATION_COMPLETE.getCode());
            if (FunctionDetailStateEnum.PUBLISHED.matches(existing.getState())) {
                detail.setState(null);
            } else {
                detail.setState(FunctionDetailStateEnum.CREATING.getCode());
            }
        }
        functionDetailDao.updateByPrimaryKeySelective(detail);
        return existing.getId();
    }

    /** 新建英文名：优先 tar 内 SKILL.md frontmatter name，失败则 LLM 生成。 */
    private String resolveEnglishNameForNew(SkillSaveRequest request, Long boId,
                                            int ownerType, String ownerId, int datasetFetchMode) {
        Optional<String> fromTar = SkillMdDescriptionSupport.extractEnglishName(
            request.getProcessDesc(), null, null);
        if (fromTar.isPresent()) {
            Optional<String> validateErr = FunctionEnglishNameUtils.validate(fromTar.get());
            if (validateErr.isEmpty()) {
                return fromTar.get();
            }
            logger.warn("[manage-standard-save] tar englishName invalid, fallback LLM, name={}", fromTar.get());
        }
        SkillSaveRequest llmRequest = new SkillSaveRequest();
        llmRequest.setName(request.getName());
        llmRequest.setDescription(request.getDescription());
        llmRequest.setOwnerType(ownerType);
        return generateEnglishNameByLlm(llmRequest, ownerType, ownerId, datasetFetchMode);
    }

    /** LLM 生成英文名：先追加 -datahub 后缀，再归属内查重；最多重试 3 次。 */
    private String generateEnglishNameByLlm(SkillSaveRequest request, int ownerType, String ownerId,
                                            int datasetFetchMode) {
        for (int attempt = 0; attempt < 3; attempt++) {
            Optional<String> candidateOpt =
                functionEnglishNameGenerateComponent.suggest(request.getName(), request.getDescription());
            if (candidateOpt.isEmpty()) {
                continue;
            }
            String candidate = FunctionEnglishNameUtils.applyEnglishNameSuffixForFetchMode(
                candidateOpt.get(), datasetFetchMode);
            Optional<String> validateErr = FunctionEnglishNameUtils.validate(candidate);
            if (validateErr.isPresent()) {
                continue;
            }
            if (functionDetailDao.selectByEnglishNameAndOwner(candidate, ownerType, ownerId, null) != null) {
                continue;
            }
            return candidate;
        }
        throw new RuntimeException("生成英文名称失败，请稍后重试");
    }

    /** 校验 tar：非空、合法 Base64、解码后不超过 {@link #tarMaxBytes}。 */
    private Optional<String> validateProcessDescTar(String processDesc) {
        return ProcessDescTarSupport.validateForManageImport(processDesc, tarMaxBytes);
    }

    /** 导入路径写入沙箱 skill-meta.json（目前仅含 code，与门户链路对齐）。 */
    private void writePackageImportSkillMeta(Long boId, String englishName, String code) {
        JSONObject skillMeta = new JSONObject();
        skillMeta.put("code", code);
        if (!processDescGenerateClient.writeSkillMetaJson(boId, englishName, skillMeta.toJSONString())) {
            logger.warn("[manage-standard-save] writeSkillMetaJson failed, code={}, englishName={}", code, englishName);
            throw new RuntimeException("写入技能元数据失败");
        }
    }

    /** 工具提示词路径：写入与门户一致的 skill-meta（instruction + tool 元数据）。 */
    private void writeIdeaGenerateSkillMeta(SkillSaveRequest request, Long boId, int ownerType,
                                            String englishName, String code, int datasetFetchMode) {
        List<Long> toolIds = request.getToolIds();
        JSONObject reqContent = new JSONObject();
        reqContent.put("code", code);
        reqContent.put("description", request.getDescription());
        reqContent.put("ownerType", ownerType);
        reqContent.put("name", englishName);
        reqContent.put("name_cn", request.getName());
        reqContent.put("userId", boId);
        reqContent.put("instruction", request.getInstruction());
        reqContent.put("dataset_fetch_mode", datasetFetchMode);
        reqContent.put("dataset_meta_list", new JSONArray());
        reqContent.put("skill_meta_list", new JSONArray());
        if (!CollectionUtils.isEmpty(toolIds)) {
            Map<Long, JSONObject> skillJsonMap =
                skillDetailService.getSkillDetailInnerJsonMapByIds(toolIds, true);
            reqContent.put("skill_meta_list", new ArrayList<>(skillJsonMap.values()));
        }
        if (!processDescGenerateClient.writeSkillMetaJson(boId, englishName, reqContent.toJSONString())) {
            logger.warn("[manage-standard-save] idea writeSkillMetaJson failed, code={}, englishName={}",
                code, englishName);
            throw new RuntimeException("写入通道失败, 请稍后重试");
        }
    }

    /**
     * 管理端资源绑定：工具/数据集均可为空（tar 自包含）；与门户 save 校验分离。
     * 有 datasetIds 时 datasetToken 必填；两者都空时清空工具与数据集绑定。
     */
    private Optional<String> normalizeAndValidateManageResourceBinding(SkillSaveRequest request) {
        List<String> datasetIds = request.getDatasetIds();
        List<Long> toolIds = request.getToolIds();
        boolean hasDatasets = !CollectionUtils.isEmpty(datasetIds);
        boolean hasTools = !CollectionUtils.isEmpty(toolIds);

        if (!hasDatasets && !hasTools) {
            request.setResourceBindType(ResourceBindTypeEnum.TOOL_ONLY.getCode());
            return Optional.empty();
        }
        if (hasDatasets && hasTools) {
            request.setResourceBindType(ResourceBindTypeEnum.BOTH_RESERVED.getCode());
        } else if (hasDatasets) {
            request.setResourceBindType(ResourceBindTypeEnum.DATASET_ONLY.getCode());
        } else {
            request.setResourceBindType(ResourceBindTypeEnum.TOOL_ONLY.getCode());
        }
        if (hasDatasets && StringUtils.isBlank(request.getDatasetToken())) {
            return Optional.of("绑定数据集时数据集token不能为空");
        }
        return Optional.empty();
    }

    /** 保存工具/数据集绑定；两者都空时显式清空两类绑定。 */
    private void saveResourceBindings(Long functionId, SkillSaveRequest request, Long boId) {
        boolean hasDatasets = !CollectionUtils.isEmpty(request.getDatasetIds());
        boolean hasTools = !CollectionUtils.isEmpty(request.getToolIds());
        if (!hasDatasets && !hasTools) {
            functionSkillDao.deleteByFunctionId(functionId);
            functionExternalBindingDao.deleteAllByFunctionIdAndBindingType(
                functionId, ConstantsSystem.FUNCTION_EXTERNAL_BINDING_TYPE_DATASET);
            return;
        }
        saveTools(functionId, request.getToolIds(), request.getResourceBindType(), boId);
        saveDatasets(functionId, request.getDatasetIds(), request.getResourceBindType(), boId);
    }

    /** 写入或更新 function_property.process_desc。 */
    private void saveProcessDesc(Long functionId, String processDesc) {
        FunctionProperty property = functionPropertyDao.selectByFunctionId(functionId);
        if (property == null) {
            property = new FunctionProperty();
            property.setFunctionId(functionId);
            property.setProcessDesc(processDesc);
            property.setUpdateBy(0L);
            property.setUpdateTime(new Date());
            functionPropertyDao.insertSelective(property);
            return;
        }
        FunctionProperty update = new FunctionProperty();
        update.setId(property.getId());
        update.setProcessDesc(processDesc);
        update.setUpdateTime(new Date());
        functionPropertyDao.updateByPrimaryKeySelective(update);
    }

    /** 按 resource_bind_type 重写 function_skill 绑定。 */
    private void saveTools(Long functionId, List<Long> toolIds, Integer resourceBindType, Long boId) {
        ResourceBindTypeEnum bindType = ResourceBindTypeEnum.resolve(resourceBindType);
        if (!bindType.allowsToolBinding()) {
            return;
        }
        functionSkillDao.deleteByFunctionId(functionId);
        if (CollectionUtils.isEmpty(toolIds)) {
            return;
        }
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

    /** 按 resource_bind_type 重写数据集外部绑定（binding_type=1）。 */
    private void saveDatasets(Long functionId, List<String> datasetIds, Integer resourceBindType, Long boId) {
        ResourceBindTypeEnum bindType = ResourceBindTypeEnum.resolve(resourceBindType);
        if (!bindType.allowsDatasetBinding()) {
            return;
        }
        functionExternalBindingDao.deleteAllByFunctionIdAndBindingType(
            functionId, ConstantsSystem.FUNCTION_EXTERNAL_BINDING_TYPE_DATASET);
        if (CollectionUtils.isEmpty(datasetIds)) {
            return;
        }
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

    /** 保存 function_property 扩展字段（不含 process_desc，由导入路径单独写）。 */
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

    /** 组装 save 接口响应体。 */
    private JSONObject buildSaveResponse(FunctionDetail saved, FunctionPropertyParam propertyParam) {
        JSONObject result = new JSONObject();
        result.put("code", saved.getCode());
        result.put("functionId", saved.getId());
        result.put("state", saved.getState());
        result.put("createState", saved.getCreateState());
        result.put("createMode", saved.getCreateMode());
        result.put("englishName", saved.getEnglishName());
        boolean empty = propertyParam == null || StringUtils.isBlank(propertyParam.getProcessDesc());
        result.put("processDescEmpty", empty);
        result.put("createSkillSkillId", functionPortalCreateService.resolveCreateSkillSkillId(saved.getDatasetFetchMode()));
        return result;
    }

    /** 新建时校验管理端归属权限：个人默认允许；系统看 Apollo 名单。 */
    private Optional<String> assertManageOwnerCreateAllowed(Long boId, int ownerType) {
        if (ConstantsSystem.isFunctionOwnerSystem(ownerType)) {
            if (!architecturePrivilegesService.canManageCreateSystemSkill(boId)) {
                return Optional.of("您没有权限创建系统级技能");
            }
            return Optional.empty();
        }
        return Optional.empty();
    }

    /** 解析 owner_type，默认系统级。 */
    private int resolveOwnerType(Integer requestOwnerType) {
        int ownerType = requestOwnerType != null
            ? requestOwnerType : ConstantsSystem.FUNCTION_OWNER_TYPE_SYSTEM;
        if (!ConstantsSystem.isManageOrPortalOwnerType(ownerType)) {
            throw new RuntimeException("数据归属类型无效");
        }
        return ownerType;
    }

    private record OwnerContext(boolean enterprise, Long enterpriseId, Long groupOrgId) {
        static OwnerContext manage() {
            return new OwnerContext(false, null, null);
        }

        static OwnerContext enterprise(Long enterpriseId, Long groupOrgId) {
            return new OwnerContext(true, enterpriseId, groupOrgId != null ? groupOrgId : 0L);
        }
    }

    /** 系统级 owner_id=0，个人级为当前 boId。 */
    private String resolveOwnerId(int ownerType, Long boId) {
        if (ConstantsSystem.isFunctionOwnerSystem(ownerType)) {
            return "0";
        }
        if (boId == null) {
            throw new RuntimeException("用户未登录");
        }
        return String.valueOf(boId);
    }

    /** 读取 Apollo create.skill.execute.bot.id 作为执行通道。 */
    private Long resolveCreateSkillExecuteBotId() {
        if (StringUtils.isBlank(createSkillExecuteBotId)) {
            return 0L;
        }
        try {
            return Long.parseLong(createSkillExecuteBotId.trim());
        } catch (NumberFormatException ex) {
            logger.warn("[manage-standard-save] invalid create.skill.execute.bot.id={}", createSkillExecuteBotId);
            return 0L;
        }
    }

    /** 生成全局唯一 code，冲突时最多重试 3 次。 */
    private String generateCode() {
        for (int attempt = 0; attempt < 3; attempt++) {
            String code = UUID.randomUUID().toString().replace("-", "");
            if (functionDetailDao.selectByCode(code) == null) {
                return code;
            }
        }
        throw new RuntimeException("系统繁忙，请重试");
    }

    /** 失效 function_detail 相关写缓存。 */
    private void clearCaches(Long functionId) {
        FunctionDetail detail = functionDetailDao.selectByPrimaryKey(functionId);
        String code = detail != null ? detail.getCode() : null;
        cacheManageService.evictFunctionDetailWriteCaches(code, functionId);
    }
}
