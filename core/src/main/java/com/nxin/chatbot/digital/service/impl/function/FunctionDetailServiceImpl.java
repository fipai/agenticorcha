package com.nxin.chatbot.digital.service.impl.function;

import cn.hutool.core.bean.BeanUtil;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.action.enums.InParametersEnumFormatEnum;
import com.nxin.chatbot.common.client.FunctionRegisterExistsResult;
import com.nxin.chatbot.common.client.UniSphereClient;
import com.nxin.chatbot.common.constants.ConstantsSystem;
import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.common.utils.EnvironmentUtil;
import com.nxin.chatbot.common.utils.business.FunctionEnglishNameUtils;
import com.nxin.chatbot.digital.dao.*;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.domain.function.DigitalFunction;
import com.nxin.chatbot.digital.domain.function.FunctionCategory;
import com.nxin.chatbot.digital.domain.function.FunctionDetail;
import com.nxin.chatbot.digital.domain.function.FunctionExternalBinding;
import com.nxin.chatbot.digital.domain.function.FunctionRelation;
import com.nxin.chatbot.digital.domain.param.FunctionDetailParam;
import com.nxin.chatbot.digital.domain.param.FunctionPropertyParam;
import com.nxin.chatbot.digital.domain.param.FunctionRelationParam;
import com.nxin.chatbot.digital.domain.param.FunctionSquareParam;
import com.nxin.chatbot.digital.enums.DatasetFetchModeEnum;
import com.nxin.chatbot.digital.enums.FunctionCategoryEnum;
import com.nxin.chatbot.digital.event.FunctionChangedEventPublisher;
import com.nxin.chatbot.digital.enums.FunctionDetailStateEnum;
import com.nxin.chatbot.digital.enums.FunctionVersionTypeEnum;
import com.nxin.chatbot.digital.enums.ResourceBindTypeEnum;
import com.nxin.chatbot.digital.service.*;
import com.nxin.chatbot.digital.service.architecture.ArchitecturePrivilegesService;
import com.nxin.chatbot.digital.service.function.FunctionCategoryService;
import com.nxin.chatbot.digital.service.function.FunctionDetailService;
import com.nxin.chatbot.digital.service.function.FunctionExternalBindingService;
import com.nxin.chatbot.digital.service.function.FunctionPropertyService;
import com.nxin.chatbot.digital.service.function.FunctionRelationService;
import com.nxin.chatbot.digital.service.impl.TodayPigNewsFunctionDetailComponent;
import com.nxin.chatbot.digital.vo.DigitalFunctionVo;
import com.nxin.chatbot.digital.vo.FunctionCategoryDO;
import com.nxin.chatbot.digital.vo.FunctionDetailVo;
import com.nxin.chatbot.digital.vo.HomepageFunctionDetailVo;
import com.nxin.common.entity.SysResult;
import com.nxin.common.utils.HttpClientService;
import jakarta.annotation.Resource;
import org.apache.commons.lang3.StringUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * 管理：数字人functions
 *
 * @author slj
 * @date 2023/10/12 14:30
 **/
@Service
public class FunctionDetailServiceImpl implements FunctionDetailService {
    private static final Logger logger = LoggerFactory.getLogger(FunctionDetailServiceImpl.class);

    @Resource
    private FunctionDetailDao functionDetailDao;
    @Resource
    private DigitalFunctionDao digitalFunctionDao;
    @Resource
    private DigitalFunctionService digitalFunctionService;
    @Resource
    private FunctionCategoryService functionCategoryService;
    @Resource
    private RedisCache redisCache;
    @Resource
    private FunctionCategoryDao functionCategoryDao;
    @Resource
    private DigitalHumanDao digitalHumanDao;
    @Resource
    private CacheManageService cacheManageService;

    @Lazy
    @Resource
    private TodayPigNewsFunctionDetailComponent todayPigNewsFunctionDetailComponent;
    @Resource
    private FunctionPropertyService functionPropertyService;
    @Resource
    private AssociateHumanService associateHumanService;
    @Resource
    private FunctionRelationService functionRelationService;
    @Resource
    private FunctionRelationDao functionRelationDao;
    @Resource
    private HomepageFunctionDao homepageFunctionDao;
    @Resource
    private FunctionExternalBindingDao functionExternalBindingDao;
    @Lazy
    @Resource
    private FunctionExternalBindingService functionExternalBindingService;
    @Resource
    private ArchitecturePrivilegesService architecturePrivilegesService;
    @Resource
    private UniSphereClient uniSphereClient;
    @Resource
    private FunctionChangedEventPublisher functionChangedEventPublisher;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysResult<?> insertFunction(FunctionDetailParam param, Long boId) {
        if (param.getChannelId() == null || param.getChannelId() <= 0) {
            return SysResult.fail("请绑定通道！");
        }
        param.setHumanId(0L);
        Integer order = param.getOrder();
        if (null == order) {
            int nextSort = selectNextOrder();
            param.setOrder(nextSort);
        }
        // 1. 解析数据归属并写入 ownerId（忽略前端传入的 ownerId）
        Optional<String> ownerErr = applyOwnerFieldsForSave(param, boId);
        if (ownerErr.isPresent()) {
            return SysResult.fail(ownerErr.get());
        }
        // 2. 兼容旧前端：englishName 为空且 code 非空时回填 englishName
        if (StringUtils.isBlank(param.getEnglishName()) && StringUtils.isNotBlank(param.getCode())) {
            param.setEnglishName(StringUtils.trim(param.getCode()));
        }
        // 3. 校验 englishName
        Optional<String> englishNameErr = FunctionEnglishNameUtils.validate(param.getEnglishName());
        if (englishNameErr.isPresent()) {
            return SysResult.fail(englishNameErr.get());
        }
        param.setEnglishName(StringUtils.trim(param.getEnglishName()));
        param.setEnglishName(FunctionEnglishNameUtils.applyEnglishNameSuffixForFetchMode(
            param.getEnglishName(), param.getDatasetFetchMode()));
        Optional<String> englishNameAfterSuffixErr = FunctionEnglishNameUtils.validate(param.getEnglishName());
        if (englishNameAfterSuffixErr.isPresent()) {
            return SysResult.fail(englishNameAfterSuffixErr.get());
        }
        // 4. 归属内 englishName / name 查重（中文名按取数方式区分）
        int datasetFetchMode = DatasetFetchModeEnum.resolveCode(param.getDatasetFetchMode());
        FunctionDetail dupEnglishName = functionDetailDao.selectByEnglishNameAndOwner(
            param.getEnglishName(), param.getOwnerType(), param.getOwnerId(), null);
        if (dupEnglishName != null) {
            return SysResult.fail("英文名称不能重复");
        }
        FunctionDetail dupName = functionDetailDao.selectByNameAndOwner(
            param.getName(), param.getOwnerType(), param.getOwnerId(), null, datasetFetchMode);
        if (dupName != null) {
            return SysResult.fail("名称不能重复");
        }
        // 5. 系统 code 由后端生成，禁止沿用用户提交的 code
        Optional<String> genCodeErr = generateAndSetFunctionCode(param);
        if (genCodeErr.isPresent()) {
            return SysResult.fail(genCodeErr.get());
        }
        Optional<String> bindTypeInsertErr = validateResourceBindTypeForUpdate(param);
        if (bindTypeInsertErr.isPresent()) {
            return SysResult.fail(bindTypeInsertErr.get());
        }
        Optional<String> fetchModeErr = DatasetFetchModeEnum.validateForSave(param.getDatasetFetchMode());
        if (fetchModeErr.isPresent()) {
            return SysResult.fail(fetchModeErr.get());
        }
        if (param.getResourceBindType() == null) {
            param.setResourceBindType(ResourceBindTypeEnum.TOOL_ONLY.getCode());
        }
        Optional<String> versionTypeErr = validateVersionTypeForSave(param, null);
        if (versionTypeErr.isPresent()) {
            return SysResult.fail(versionTypeErr.get());
        }
        // 技能广场归属：技能介绍必填（写入主档前校验，避免无效数据落库）
        if (categoryListContainsFunctionSquare(param.getCategoryList())) {
            FunctionPropertyParam rawProp = param.getFunctionPropertyParam();
            String introduce = rawProp != null ? rawProp.getIntroduce() : null;
            if (StringUtils.isBlank(introduce)) {
                return SysResult.fail("技能归属包含技能广场时，技能介绍不能为空");
            }
        }
        // 保存基本信息
        functionDetailDao.insertSelective(param);
        // 保存分类
        functionCategoryService.updateCategory(param, boId);
        // 保存关联关系
        List<Long> relationIdList = param.getHomepageFunctionRelationIdList();
        FunctionRelationParam relationParam = new FunctionRelationParam();
        relationParam.setRelationIdList(relationIdList);
        relationParam.setFunctionId(param.getId());
        functionRelationService.updateHomepageFunctionRelation(relationParam, boId);
        // 任意分类功能均落库 function_property（无入参则占位），便于绑技能与 meta；不再仅限技能广场分类
        Long functionId = param.getId();
        FunctionPropertyParam propertyParam = param.getFunctionPropertyParam();
        if (propertyParam == null) {
            propertyParam = new FunctionPropertyParam();
        }
        functionPropertyService.saveOrUpdateFunctionProperty(propertyParam, boId, functionId);
        cacheManageService.evictFunctionDetailWriteCaches(param.getCode(), functionId);
        functionChangedEventPublisher.publishChanged(functionId);
        return SysResult.success();
    }

    @Override
    public SysResult<?> getManageFunctionDetailPageList(FunctionDetailParam functionDetailParam, Long operatorBoId,
        String cookieHeader) {
        JSONObject resultObj = new JSONObject();
        resultObj.put("total", 0);
        resultObj.put("list", new ArrayList<>());
        // 1）列表加载时校验权限中心能力，供管理端控制按钮显隐
        resultObj.put("canRegisterToUniSphere",
            architecturePrivilegesService.canRegisterFunctionForManage(cookieHeader));
        resultObj.put("canAssistEditSkill",
            architecturePrivilegesService.canAssistEditSkillForManage(cookieHeader));
        int amount = functionDetailDao.selectTotalAmount(functionDetailParam);
        if (amount < 1) {
            return SysResult.success(resultObj);
        }
        resultObj.put("total", amount);
        List<FunctionDetail> list = functionDetailDao.selectPageList(functionDetailParam);
        if (CollectionUtils.isEmpty(list)) {
            return SysResult.success(resultObj);
        }
        List<FunctionDetailVo> resultList = new ArrayList<>();
        for (FunctionDetail functionDetail : list) {
            FunctionDetailVo vo = new FunctionDetailVo();
            BeanUtil.copyProperties(functionDetail, vo);
            resultList.add(vo);
        }
        // 绑定的数字人信息
        List<DigitalFunction> digitalFunctionList = new ArrayList<>();
        Map<String, List<DigitalFunction>> digitalFunctionMap = new HashMap<>();
        List<String> functionCodeList = list.stream().map(FunctionDetail::getCode).toList();
        List<Long> functionIdList = list.stream().map(FunctionDetail::getId).toList();
        if (!CollectionUtils.isEmpty(functionCodeList)) {
            digitalFunctionList = digitalFunctionDao.selectByFunctionCodeList(functionCodeList);
            digitalFunctionMap = digitalFunctionList.stream().collect(Collectors.groupingBy(DigitalFunction::getFunctionCode));
        }
        // 数字人信息(所属的+绑定的)
        Set<Long> allHumanIdSet = Stream.concat(
                list.stream().map(FunctionDetail::getHumanId),
                digitalFunctionList.stream().map(DigitalFunction::getHumanId)
        ).collect(Collectors.toSet());
        Map<Long, DigitalHuman> humanMap;
        if (!CollectionUtils.isEmpty(allHumanIdSet)) {
            humanMap = digitalHumanDao.batchSelectHumanInfo(new ArrayList<>(allHumanIdSet));
        } else {
            humanMap = new HashMap<>();
        }
        // 分类信息
        Map<Long, FunctionCategoryDO> categoryMap = new HashMap<>();
        if (!CollectionUtils.isEmpty(functionIdList)) {
            categoryMap = functionCategoryDao.batchSelectFunctionCategoryCode(functionIdList);
        }
        Map<Long, String> functionHomepageFunctionMap = getFunctionHomepageFunctionMap(functionIdList);
        Map<Long, FunctionExternalBinding> uniSphereBindingByFunctionId = new HashMap<>();
        Set<Long> functionIdsWithDatasetBinding = new HashSet<>();
        if (!CollectionUtils.isEmpty(functionIdList)) {
            List<FunctionExternalBinding> uniRows = functionExternalBindingDao.selectActiveListByFunctionIdsAndBindingType(
                functionIdList, ConstantsSystem.FUNCTION_EXTERNAL_BINDING_TYPE_UNISPHERE);
            if (!CollectionUtils.isEmpty(uniRows)) {
                for (FunctionExternalBinding b : uniRows) {
                    uniSphereBindingByFunctionId.putIfAbsent(b.getFunctionId(), b);
                }
            }
            List<FunctionExternalBinding> datasetRows = functionExternalBindingDao.selectActiveListByFunctionIdsAndBindingType(
                functionIdList, ConstantsSystem.FUNCTION_EXTERNAL_BINDING_TYPE_DATASET);
            if (!CollectionUtils.isEmpty(datasetRows)) {
                for (FunctionExternalBinding b : datasetRows) {
                    if (b.getFunctionId() != null) {
                        functionIdsWithDatasetBinding.add(b.getFunctionId());
                    }
                }
            }
        }
        // 权限中心侧功能已删除时，清理本地 UniSphere 绑定以便二次注册；下游 exists 请求失败则不做任何处理
        reconcileStaleUniSphereBindingsOnPageList(uniSphereBindingByFunctionId, operatorBoId);
        for (FunctionDetailVo vo : resultList) {
            FunctionExternalBinding uniBind = uniSphereBindingByFunctionId.get(vo.getId());
            if (uniBind != null) {
                vo.setUniSphereBindingId(uniBind.getId());
                vo.setUniSphereExternalId(uniBind.getExternalId());
            }
            vo.setDatasetBound(functionIdsWithDatasetBinding.contains(vo.getId()));
            // 分类
            FunctionCategoryDO functionCategoryDO = categoryMap.get(vo.getId());
            if (functionCategoryDO != null) {
                String categoryStr = functionCategoryDO.getFunctionCategoryStr();
                vo.setCategoryList(Arrays.stream(categoryStr.split(",")).collect(Collectors.toList()));
                vo.setCategoryNameStr(functionCategoryDO.getFunctionCategoryNameStr());
            }
            // 所属数字人
            DigitalHuman digitalHuman = humanMap.get(vo.getHumanId());
            if (digitalHuman != null) {
                vo.setHumanName(digitalHuman.getName());
            }
            // 绑定的数字人信息
            List<DigitalFunction> digitalFunctions = digitalFunctionMap.get(vo.getCode());
            if (!CollectionUtils.isEmpty(digitalFunctions)) {
                String boundNameStr = digitalFunctions.stream()
                        // 过滤出存在对应human的记录
                        .map(df -> humanMap.get(df.getHumanId()))
                        .filter(Objects::nonNull)
                        // 提取名字
                        .map(DigitalHuman::getName)
                        // 用逗号拼接（自动处理尾缀逗号）
                        .collect(Collectors.joining(";"));

                vo.setBoundDigitalHumanNameStr(boundNameStr);
            }
            // 首页分组信息
            vo.setHomepageFunctionNameStr(functionHomepageFunctionMap.getOrDefault(vo.getId(), ""));
            vo.setCanOperate(resolveManageCanOperate(vo, operatorBoId));
        }
        resultObj.put("list", resultList);
        return SysResult.success(resultObj);
    }

    /**
     * 列表查询时：若本地 UniSphere 绑定的 {@code external_id} 在权限中心已不存在，则删除本地绑定行以便二次注册。
     * 下游 {@code /api/function-register/exists} 请求失败时不做任何处理。
     */
    private void reconcileStaleUniSphereBindingsOnPageList(Map<Long, FunctionExternalBinding> uniSphereBindingByFunctionId,
        Long operatorBoId) {
        try {
            if (CollectionUtils.isEmpty(uniSphereBindingByFunctionId)) {
                return;
            }
            Map<Long, List<FunctionExternalBinding>> bindingsByExternalIdLong = new HashMap<>();
            for (FunctionExternalBinding binding : uniSphereBindingByFunctionId.values()) {
                if (binding == null || StringUtils.isBlank(binding.getExternalId())) {
                    continue;
                }
                Long externalIdLong = parseUniSphereExternalIdAsLong(binding.getExternalId());
                if (externalIdLong == null) {
                    continue;
                }
                bindingsByExternalIdLong.computeIfAbsent(externalIdLong, k -> new ArrayList<>()).add(binding);
            }
            if (bindingsByExternalIdLong.isEmpty()) {
                return;
            }
            FunctionRegisterExistsResult existsResult = uniSphereClient.checkFunctionRegisterExists(
                new ArrayList<>(bindingsByExternalIdLong.keySet()));
            if (existsResult == null || CollectionUtils.isEmpty(existsResult.missingIds())) {
                return;
            }
            for (Long missingId : existsResult.missingIds()) {
                List<FunctionExternalBinding> staleBindings = bindingsByExternalIdLong.get(missingId);
                if (CollectionUtils.isEmpty(staleBindings)) {
                    continue;
                }
                for (FunctionExternalBinding binding : staleBindings) {
                    if (binding.getId() == null) {
                        continue;
                    }
                    logger.info(
                        "reconcileStaleUniSphereBindings 权限中心功能 id={} 已不存在，删除本地绑定 bindingId={}, functionId={}",
                        missingId, binding.getId(), binding.getFunctionId());
                    SysResult<?> deleteResult = functionExternalBindingService.deleteById(binding.getId(), operatorBoId);
                    if (deleteResult != null && deleteResult.isSuccess()) {
                        uniSphereBindingByFunctionId.remove(binding.getFunctionId());
                        // 权限中心功能已不存在：通知第三方技能 status=deleted
                        FunctionDetail detail = functionDetailDao.selectByPrimaryKey(binding.getFunctionId());
                        if (detail != null) {
                            functionChangedEventPublisher.publishPermissionBindingRemoved(detail,
                                binding.getExternalId());
                        }
                    }
                }
            }
        } catch (RuntimeException e) {
            logger.error("reconcileStaleUniSphereBindingsOnPageList 失败", e);
        }
    }

    @Nullable
    private static Long parseUniSphereExternalIdAsLong(String externalId) {
        if (StringUtils.isBlank(externalId)) {
            return null;
        }
        try {
            return Long.parseLong(externalId.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * 将本地「技能」注册到 UniSphere，并在成功后写入 {@link FunctionExternalBinding} 与清理相关缓存。
     * <p>流程概要：校验入参 → 加载功能并做业务校验 → 防重复绑定 → 由架构权限服务读取 Apollo skillConfig、调管理端注册接口 →
     * 解析下游 JSON 取外部主键 → 落库绑定行 → 删技能元数据缓存。</p>
     */
    @Override
    public SysResult<?> registerSkillToUniSphere(Long functionId, Long operatorBoId, String cookie) {
        // 1）入参：functionId 不能为空
        Optional<String> failOptional = validateFunctionIdForUniSphereRegister(functionId);
        if (failOptional.isPresent()) {
            return SysResult.fail(failOptional.get());
        }
        // 2）数据：按主键加载功能，校验存在、未逻辑删除、code 可用于下游注册（失败文案写入 singleError[0]）
        String[] singleError = new String[1];
        FunctionDetail detail = loadFunctionDetailForUniSphereRegister(functionId, singleError);
        if (singleError[0] != null) {
            return SysResult.fail(singleError[0]);
        }
        Optional<String> operateErr = assertManageOperateAllowed(detail, operatorBoId);
        if (operateErr.isPresent()) {
            return SysResult.fail(operateErr.get());
        }
        // 3）幂等：若已有 UniSphere 类型的有效绑定则直接失败，避免重复注册
        failOptional = ensureUniSphereBindingAbsent(functionId);
        if (failOptional.isPresent()) {
            return SysResult.fail(failOptional.get());
        }
        // 4）下游 + 本地：由架构权限服务读取 skillConfig、完成 UniSphere 注册、解析 externalId、写绑定表并清理技能元数据缓存
        SysResult<?> registerResult = architecturePrivilegesService.invokeUniSphereRegisterAndPersistBinding(detail,
            functionId, operatorBoId, cookie);
        if (registerResult.isSuccess()) {
            functionChangedEventPublisher.publishChanged(functionId);
        }
        return registerResult;
    }

    /**
     * functionId 非空校验。
     *
     * @return 校验通过为 {@link Optional#empty()}；否则为包含可直接用于 {@link SysResult#fail(String)} 文案的 {@link Optional}
     */
    private Optional<String> validateFunctionIdForUniSphereRegister(Long functionId) {
        if (functionId == null) {
            return Optional.of("functionId不能为空");
        }
        return Optional.empty();
    }

    /**
     * 加载 {@link FunctionDetail} 并校验可注册状态。
     *
     * @param errorMessageOut 长度至少为 1；方法入口会置 {@code [0]=null}；失败时写入失败文案并返回 {@code null}
     * @return 校验通过时返回非空 {@link FunctionDetail}
     */
    @Nullable
    private FunctionDetail loadFunctionDetailForUniSphereRegister(Long functionId, String[] errorMessageOut) {
        if (errorMessageOut == null || errorMessageOut.length < 1) {
            throw new IllegalArgumentException("errorMessageOut length must be >= 1");
        }
        errorMessageOut[0] = null;
        FunctionDetail detail = functionDetailDao.selectByPrimaryKey(functionId);
        if (detail == null) {
            errorMessageOut[0] = "功能不存在";
            return null;
        }
        Integer state = detail.getState();
        if (state != null && state == -1) {
            errorMessageOut[0] = "已删除的功能不能注册 UniSphere";
            return null;
        }
        if (FunctionDetailStateEnum.CREATING.matches(state)) {
            errorMessageOut[0] = "创建中的功能不能注册 UniSphere";
            return null;
        }
        if (ConstantsSystem.isFunctionOwnerEnterprise(detail.getOwnerType())) {
            errorMessageOut[0] = "企业技能不注册 UniSphere";
            return null;
        }
        if (StringUtils.isBlank(detail.getCode())) {
            errorMessageOut[0] = "功能 code 为空，无法注册";
            return null;
        }
        return detail;
    }

    /**
     * 若已存在 UniSphere 有效绑定则失败，避免重复注册。
     *
     * @return 校验通过为 {@link Optional#empty()}；否则为包含失败提示文案的 {@link Optional}
     */
    private Optional<String> ensureUniSphereBindingAbsent(Long functionId) {
        List<FunctionExternalBinding> existed = functionExternalBindingDao.selectActiveListByFunctionIdAndBindingType(
            functionId, ConstantsSystem.FUNCTION_EXTERNAL_BINDING_TYPE_UNISPHERE);
        if (!CollectionUtils.isEmpty(existed)) {
            FunctionExternalBinding first = existed.getFirst();
            return Optional.of("该技能已注册 UniSphere，externalId=" + first.getExternalId());
        }
        return Optional.empty();
    }

    @Override
    public SysResult<?> getPortalFunctionDetailPageListByCategory(FunctionDetailParam functionDetailParam) {
        JSONObject resultObj = new JSONObject();
        resultObj.put("total", 0);
        resultObj.put("list", new ArrayList<>());
        String categoryCode = functionDetailParam.getCategoryCode();
        if (StringUtils.isBlank(categoryCode)) {
            functionDetailParam.setCategoryCode(FunctionCategoryEnum.FUNCTION_LIST.getCode());
        }
        int amount = functionDetailDao.selectTotalAmountByCategory(functionDetailParam);
        if (amount < 1) {
            return SysResult.success(resultObj);
        }
        resultObj.put("total", amount);
        List<FunctionDetail> list = functionDetailDao.selectPageListByCategory(functionDetailParam);
        todayPigNewsFunctionDetailComponent.handleTodayPigData(list, categoryCode, functionDetailParam.getPigFarmId());
        resultObj.put("list", list);
        return SysResult.success(resultObj);
    }

    public SysResult<?> getFunctionDetailPageListWithHuman(FunctionDetailParam functionDetailParam, Long humanId) {
        JSONObject resultObj = new JSONObject();
        resultObj.put("total", 0);
        resultObj.put("list", new ArrayList<>());
        int amount = functionDetailDao.selectTotalAmount(functionDetailParam);
        if (amount < 1) {
            return SysResult.success(resultObj);
        }
        resultObj.put("total", amount);
        List<FunctionDetail> list = functionDetailDao.selectPageList(functionDetailParam);
        List<DigitalFunctionVo> functionListByHumanId = digitalFunctionService.getFunctionListByHumanId(humanId);
        List<FunctionDetailVo> resultList = new ArrayList<>();
        Map<String, DigitalFunctionVo> codeMap = functionListByHumanId.stream().collect(Collectors.toMap(DigitalFunctionVo::getFunctionCode, s -> s));
        List<Long> fuctionList = list.stream().map(FunctionDetail::getId).toList();
        Map<Long, FunctionCategoryDO> categoryMap = functionCategoryDao.batchSelectFunctionCategoryCode(fuctionList);
        // 转成vo
        for (FunctionDetail param : list) {
            FunctionDetailVo vo = new FunctionDetailVo();
            BeanUtil.copyProperties(param, vo);
            DigitalFunctionVo digitalFunctionVo = codeMap.get(param.getCode());
            FunctionCategoryDO functionCategoryDO = categoryMap.get(param.getId());
            if (functionCategoryDO != null) {
                vo.setCategoryList(Arrays.stream(functionCategoryDO.getFunctionCategoryStr().split(",")).collect(Collectors.toList()));
                vo.setCategoryNameStr(functionCategoryDO.getFunctionCategoryNameStr());
            }
            if (digitalFunctionVo != null) {
                vo.setSelected(true);
            }
            resultList.add(vo);
        }
        resultObj.put("list", resultList);
        return SysResult.success(resultObj);
    }


    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysResult<?> updateFunction(FunctionDetailParam param, Long boId) {
        if (param.getChannelId() == null || param.getChannelId() <= 0) {
            return SysResult.fail("请绑定通道！");
        }
        param.setHumanId(0L);
        FunctionDetail existing = functionDetailDao.selectByPrimaryKey(param.getId());
        if (null == existing) {
            return SysResult.fail("该function不存在！");
        }
        Optional<String> fetchModeImmutableErr = DatasetFetchModeEnum.validateImmutableOnUpdate(
            param.getDatasetFetchMode(), existing.getDatasetFetchMode());
        if (fetchModeImmutableErr.isPresent()) {
            return SysResult.fail(fetchModeImmutableErr.get());
        }
        param.setDatasetFetchMode(null);
        Optional<String> operateErr = assertManageOperateAllowed(existing, boId);
        if (operateErr.isPresent()) {
            return SysResult.fail(operateErr.get());
        }
        // 1. 技能类别（ownerType/ownerId）暂不允许管理端修改，强制沿用库中值
        param.setOwnerType(existing.getOwnerType());
        param.setOwnerId(existing.getOwnerId());
        // 2. 禁止更新系统 code；state、create_state 管理端可改
        param.setCode(null);
        // 3. 标准版不允许修改英文名称（与门户、OpenClaw pod 技能目录名一致）
        if (FunctionVersionTypeEnum.isStandard(existing.getVersionType())) {
            if (StringUtils.isNotBlank(param.getEnglishName())
                && !StringUtils.equals(param.getEnglishName(), existing.getEnglishName())) {
                return SysResult.fail("标准版技能不允许修改英文名称");
            }
        }
        // 4. englishName / name 校验与归属内查重
        if (StringUtils.isNotBlank(param.getEnglishName())) {
            param.setEnglishName(StringUtils.trim(param.getEnglishName()));
            Optional<String> englishNameErr = FunctionEnglishNameUtils.validate(param.getEnglishName());
            if (englishNameErr.isPresent()) {
                return SysResult.fail(englishNameErr.get());
            }
            FunctionDetail dupEnglishName = functionDetailDao.selectByEnglishNameAndOwner(
                param.getEnglishName(), param.getOwnerType(), param.getOwnerId(), param.getId());
            if (dupEnglishName != null) {
                return SysResult.fail("英文名称不能重复");
            }
        }
        if (StringUtils.isNotBlank(param.getName())) {
            int datasetFetchMode = DatasetFetchModeEnum.resolveCode(existing.getDatasetFetchMode());
            FunctionDetail dupName = functionDetailDao.selectByNameAndOwner(
                param.getName(), param.getOwnerType(), param.getOwnerId(), param.getId(), datasetFetchMode);
            if (dupName != null) {
                return SysResult.fail("名称不能重复");
            }
        }
        Optional<String> bindTypeErr = validateResourceBindTypeForUpdate(param);
        if (bindTypeErr.isPresent()) {
            return SysResult.fail(bindTypeErr.get());
        }
        Optional<String> fetchModeErr = DatasetFetchModeEnum.validateForSave(param.getDatasetFetchMode());
        if (fetchModeErr.isPresent()) {
            return SysResult.fail(fetchModeErr.get());
        }
        Optional<String> versionTypeErr = validateVersionTypeForSave(param, existing);
        if (versionTypeErr.isPresent()) {
            return SysResult.fail(versionTypeErr.get());
        }
        // 携带属性入参且含技能广场归属时：技能介绍不可为空
        FunctionPropertyParam incomingProperty = param.getFunctionPropertyParam();
        if (incomingProperty != null && categoryListContainsFunctionSquare(param.getCategoryList())) {
            if (StringUtils.isBlank(incomingProperty.getIntroduce())) {
                return SysResult.fail("技能归属包含技能广场时，技能介绍不能为空");
            }
        }
        param.setUpdateTime(new Date());
        functionCategoryService.updateCategory(param, boId);
        // 更新基本信息
        functionDetailDao.updateByPrimaryKeySelective(param);
        Long fid = existing.getId();
        if (param.getResourceBindType() != null
            && !Objects.equals(existing.getResourceBindType(), param.getResourceBindType())) {
            redisCache.deleteObject(RedisConstants.FUNCTION_DATASET_BINDING_LIST + fid);
        }
        // 保存关联关系
        List<Long> relationIdList = param.getHomepageFunctionRelationIdList();
        FunctionRelationParam relationParam = new FunctionRelationParam();
        relationParam.setRelationIdList(relationIdList);
        relationParam.setFunctionId(existing.getId());
        functionRelationService.updateHomepageFunctionRelation(relationParam, boId);
        // 有属性入参则保存；未携带时仅在尚无行时补占位，避免空入参覆盖技能广场等运营字段
        Long functionId = param.getId();
        FunctionPropertyParam propertyParam = param.getFunctionPropertyParam();
        if (propertyParam != null) {
            functionPropertyService.saveOrUpdateFunctionProperty(propertyParam, boId, functionId);
        } else {
            functionPropertyService.ensureFunctionPropertyPlaceholder(functionId, boId);
        }
        cacheManageService.evictFunctionDetailWriteCaches(existing.getCode(), existing.getId());
        functionChangedEventPublisher.publishChanged(existing.getId());
        return SysResult.success();
    }

    @Override
    public SysResult<?> updateFunctionSort(FunctionDetail functionDetail) {
        Long id = functionDetail.getId();
        FunctionDetail selectByPrimaryKey = functionDetailDao.selectByPrimaryKey(id);
        if (null == selectByPrimaryKey) {
            logger.warn("该function不存在，id:【{}】", id);
            return SysResult.fail("该function不存在！");
        }
        Optional<String> operateErr = assertManageOperateAllowed(selectByPrimaryKey, functionDetail.getUpdateBoId());
        if (operateErr.isPresent()) {
            return SysResult.fail(operateErr.get());
        }
        FunctionDetail updateFunction = new FunctionDetail();
        updateFunction.setId(id);
        updateFunction.setUpdateBoId(functionDetail.getUpdateBoId());
        updateFunction.setOrder(functionDetail.getOrder());
        functionDetailDao.updateByPrimaryKeySelective(updateFunction);
        cacheManageService.evictFunctionDetailWriteCaches(selectByPrimaryKey.getCode(), id);
        delNextOrder();
        return SysResult.success("更新排序成功！");
    }


    @Override
    public SysResult<?> detail(Long functionId, Long boId) {
        FunctionDetail functionDetail = functionDetailDao.selectByPrimaryKey(functionId);
        if (null == functionDetail) {
            logger.warn("没有查到功能：{}", functionId);
            return SysResult.fail("没有该功能！");
        }
        FunctionDetailVo vo = new FunctionDetailVo();
        BeanUtil.copyProperties(functionDetail, vo);
        List<FunctionCategory> categoryList = functionCategoryDao.selectFunctionCategoryCode(functionId);
        // 设置分类
        vo.setCategoryList(categoryList.stream().map(FunctionCategory::getCategoryCode).toList());
        // 查询扩展属性
        FunctionPropertyParam functionPropertyParam = functionPropertyService.selectPropertyParam(functionId);
        if (functionPropertyParam != null) {
            vo.setFunctionPropertyParam(functionPropertyParam);
        }
        // 查询爱思首页分类
        vo.setRelationType(1);
        List<FunctionRelation> functionRelations = functionRelationDao.selectByFunctionIdAndRelationType(functionId, 1);
        if (CollectionUtils.isEmpty(functionRelations)) {
            vo.setHomepageFunctionRelationIdList(Collections.emptyList());
        } else {
            vo.setHomepageFunctionRelationIdList(functionRelations.stream().map(FunctionRelation::getRelationId).toList());
        }
        return SysResult.success(vo);
    }

    @Override
    public SysResult<?> deleteFunction(String functionCode, Long boId) {
        SysResult<?> verifyResult = verify(functionCode);
        if (verifyResult != null) return verifyResult;
        FunctionDetail selectByCode = functionDetailDao.selectByCode(functionCode);
        if (null == selectByCode) {
            return SysResult.fail("该function不存在！");
        }
        Optional<String> operateErr = assertManageOperateAllowed(selectByCode, boId);
        if (operateErr.isPresent()) {
            return SysResult.fail(operateErr.get());
        }
        Long functionId = selectByCode.getId();
        functionChangedEventPublisher.publishDeleted(selectByCode);
        functionDetailDao.deleteByCode(functionCode);
        // 删除关联的属性
        functionPropertyService.deleteByFunctionId(functionId);
        // 删除数字人属性
        associateHumanService.deleteByBusinessIdAndType(functionId, 1);
        // 删除关联关系
        functionRelationDao.deleteByFunctionIdAndRelationType(functionId, 1);
        // 删除maxSortCache
        redisCache.deleteObject(RedisConstants.MAX_ORDER_BY_TYPE + "function_detail");
        cacheManageService.evictFunctionDetailWriteCaches(functionCode, functionId);
        return SysResult.success("删除成功！");
    }


    @Override
    public SysResult<?> updateFunctionStatus(FunctionDetail functionDetail, Long boId) {
        String code = functionDetail.getCode();
        if (StringUtils.isBlank(code)) {
            return SysResult.fail("code为空！");
        }
        Integer state = functionDetail.getState();
        if (null == state) {
            return SysResult.fail("状态值必填！");
        }
        FunctionDetail existing = functionDetailDao.selectByCode(code);
        if (existing == null) {
            return SysResult.fail("该function不存在！");
        }
        Optional<String> operateErr = assertManageOperateAllowed(existing, boId);
        if (operateErr.isPresent()) {
            return SysResult.fail(operateErr.get());
        }
        if (FunctionDetailStateEnum.DELETED.matches(state)
            || FunctionDetailStateEnum.INACTIVE.matches(state)) {
            SysResult<?> verifyResult = verify(code);
            if (verifyResult != null) {
                return verifyResult;
            }
        }
        if (FunctionDetailStateEnum.DELETED.matches(state)) {
            functionChangedEventPublisher.publishDeleted(existing);
            functionDetailDao.deleteByCode(code);
            delNextOrder();
        } else {
            functionDetailDao.updateStateByCode(code, state);
            functionChangedEventPublisher.publishChanged(existing.getId());
        }
        cacheManageService.evictFunctionDetailWriteCaches(code, existing.getId());
        return SysResult.success();
    }

    @Nullable
    private SysResult<?> verify(String code) {
        List<DigitalFunction> digitalFunctions = digitalFunctionDao.selectByFunctionCode(code);
        if (CollectionUtils.isEmpty(digitalFunctions)) {
            return null;
        }
        String humanIdStr = digitalFunctions.stream().map(item -> item.getHumanId().toString()).distinct().collect(Collectors.joining(","));
        return SysResult.fail(String.format("该功能绑定了数字人:%s,请先解除绑定后再废弃！", humanIdStr));
    }


    @Override
    public List<JSONObject> selectByIds(String ids) {
        String[] idArr = ids.split(",");

        List<Long> idList = new ArrayList<>();
        for (String s : idArr) {
            idList.add(Long.valueOf(s));
        }
        List<FunctionDetail> dataList = functionDetailDao.selectBatchOfId(idList);
        if (CollectionUtils.isEmpty(dataList)) {
            throw new RuntimeException("未查询到该功能信息！");
        }
        ArrayList<JSONObject> resultList = new ArrayList<>();
        dataList.forEach(item -> item.setId(null));
        for (FunctionDetail functionDetail : dataList) {
            resultList.add(JSONObject.parseObject(JSONObject.toJSONString(functionDetail)));
        }
        return resultList;

    }

    @Override
    public int getNextOrder() {
        return this.selectNextOrder();
    }

    /**
     * 获取技能详情
     *
     * @param code 技能code
     * @return 技能
     */
    @Override
    public FunctionDetail selectByCode(String code) {
        FunctionDetail functionDetail = redisCache.getCacheObject(RedisConstants.getFunctionByCodeKey(code));
        if (null == functionDetail) {
            functionDetail = functionDetailDao.selectByCode(code);
            if (null != functionDetail) {
                redisCache.setCacheObject(RedisConstants.getFunctionByCodeKey(code), functionDetail, 60, TimeUnit.MINUTES);
            }
        }
        return functionDetail;
    }

    @Override
    public FunctionDetail selectById(Long id) {
        if (id == null) {
            return null;
        }
        FunctionDetail functionDetail = redisCache.getCacheObject(RedisConstants.getFunctionByIdKey(id));
        if (null == functionDetail) {
            functionDetail = functionDetailDao.selectByPrimaryKey(id);
            if (null != functionDetail) {
                redisCache.setCacheObject(RedisConstants.getFunctionByIdKey(id), functionDetail, 60, TimeUnit.MINUTES);
            }
        }
        return functionDetail;
    }

    @Override
    public List<FunctionDetailVo> selectVoListByIds(List<Long> functionIds) {
        if (CollectionUtils.isEmpty(functionIds)) {
            return new ArrayList<>();
        }
        List<Long> distinctIds = functionIds.stream().filter(Objects::nonNull).distinct().toList();
        if (distinctIds.isEmpty()) {
            return new ArrayList<>();
        }
        List<FunctionDetailVo> result = new ArrayList<>();
        int batchMax = ConstantsSystem.FUNCTION_SUBSCRIBE_BATCH_MAX_SIZE;
        for (int i = 0; i < distinctIds.size(); i += batchMax) {
            List<Long> chunk = distinctIds.subList(i, Math.min(i + batchMax, distinctIds.size()));
            List<FunctionDetailVo> batch = functionDetailDao.selectVoListByIdList(chunk);
            if (!CollectionUtils.isEmpty(batch)) {
                result.addAll(batch);
            }
        }
        return result;
    }

    @Override
    public List<FunctionDetailVo> getHumanFunctionSquareList(Long humanId, FunctionSquareParam param) {
        // 查询关联的功能id列表
        List<Long> functionIdList = digitalFunctionDao.selectEnterpriseActivatedFunctionIdList(humanId,
                FunctionCategoryEnum.FUNCTION_SQUARE.getCode(), param.getIsFarm(), param.getEnterpriseId());
        if (CollectionUtils.isEmpty(functionIdList)) {
            logger.warn("未查询到该数字人绑定的功能详情！param:[{}]", param);
            return new ArrayList<>();
        }
        // 查询功能明细
        List<FunctionDetailVo> functionDetailList = selectVoListByIds(functionIdList);
        if (CollectionUtils.isEmpty(functionDetailList)) {
            logger.info("查询功能详情为空！functionIdList:[{}]", functionIdList);
            return new ArrayList<>();
        }
        List<FunctionDetailVo> resultList = new ArrayList<>();
        for (FunctionDetailVo vo : functionDetailList) {
            FunctionPropertyParam functionPropertyParam = vo.getFunctionPropertyParam();
            if (functionPropertyParam != null && StringUtils.isNotBlank(functionPropertyParam.getFrequentQuestions())) {
                functionPropertyParam.setFrequentQuestionList(new ArrayList<>(Arrays.asList(functionPropertyParam.getFrequentQuestions().split(";"))));
            } else if (functionPropertyParam == null){
                vo.setFunctionPropertyParam(new FunctionPropertyParam());
            }
            resultList.add(vo);
        }
        return resultList;
    }

    @Override
    public List<HomepageFunctionDetailVo> getASHomepageFunctionList(Long humanId, FunctionSquareParam param) {
        // 查询关联的功能id列表
        List<Long> functionIdList = digitalFunctionDao.selectEnterpriseActivatedFunctionIdList(humanId,
                FunctionCategoryEnum.FUNCTION_SQUARE.getCode(), param.getIsFarm(), param.getEnterpriseId());
        if (CollectionUtils.isEmpty(functionIdList)) {
            logger.warn("未查询到该数字人绑定的功能详情！param:[{}]", param);
            return new ArrayList<>();
        }
        // 查询首页功能关联关系
        List<HomepageFunctionDetailVo> resultList = getFunctionHomepageFunctionList(functionIdList);
        if (!CollectionUtils.isEmpty(resultList)) {
            // 排序：先按order排序，再按更新时间倒序排序
            resultList = resultList.stream().sorted(Comparator.comparing(HomepageFunctionDetailVo::getOrder, Comparator.nullsLast(Comparator.naturalOrder()))
                    .thenComparing(HomepageFunctionDetailVo::getUpdateTime, Comparator.nullsLast(Comparator.reverseOrder()))).collect(Collectors.toList());
        }
        return resultList;
    }

    /**
     * 获取功能对应的首页功能分类
     * @param functionIdList
     * @return
     */
    private List<HomepageFunctionDetailVo> getFunctionHomepageFunctionList(List<Long> functionIdList) {
        if (CollectionUtils.isEmpty(functionIdList)) {
            logger.warn("功能id列表为空！functionIdList:[{}]", functionIdList);
            return new ArrayList<>();
        }
        // 查询首页功能关联关系
        List<HomepageFunctionDetailVo> resultList = homepageFunctionDao.selectFunctionHomepageFunction(functionIdList);
        // 去重
        resultList = resultList.stream()
                .collect(Collectors.toMap(
                        HomepageFunctionDetailVo::getId,
                        Function.identity(),
                        (v1, v2) -> v1
                ))
                .values().stream().toList();
        return resultList;
    }


    @Override
    public List<FunctionDetailVo> getASHomepageAssociateFunctionList(Long humanId, FunctionSquareParam param) {
        // 查询关联的功能id列表
        Long homepageFunctionId = param.getHomepageFunctionId();
        if (homepageFunctionId == null) {
            throw new IllegalArgumentException("首页功能id不能为空！");
        }
        List<Long> functionIdList = digitalFunctionDao.selectAssociateFunctionIdList(humanId,
                FunctionCategoryEnum.FUNCTION_SQUARE.getCode(), param.getIsFarm(), param.getEnterpriseId(), homepageFunctionId);
        if (CollectionUtils.isEmpty(functionIdList)) {
            logger.warn("未查询到该数字人绑定的功能详情！param:[{}]", param);
            return new ArrayList<>();
        }
        // 查询功能明细
        List<FunctionDetailVo> functionDetailList = selectVoListByIds(functionIdList);
        if (CollectionUtils.isEmpty(functionDetailList)) {
            logger.info("查询功能详情为空！functionIdList:[{}]", functionIdList);
            return new ArrayList<>();
        }
        // 常用问题显示
        transformFrequentQuestionsToList(functionDetailList);
        // 排序：先按order排序，再按更新时间倒序排序
        functionDetailList = functionDetailList.stream().sorted(Comparator.comparing(FunctionDetailVo::getOrder, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(FunctionDetailVo::getUpdateTime, Comparator.nullsLast(Comparator.reverseOrder()))).collect(Collectors.toList());
        return functionDetailList;
    }


    /**
     * 处理常用问题列表
     *
     * @param functionDetailList
     */
    private static void transformFrequentQuestionsToList(List<FunctionDetailVo> functionDetailList) {
        if (CollectionUtils.isEmpty(functionDetailList)) {
            return;
        }
        // 处理常用问题列表
        for (FunctionDetailVo vo : functionDetailList) {
            FunctionPropertyParam functionPropertyParam = vo.getFunctionPropertyParam();
            if (functionPropertyParam != null && StringUtils.isNotBlank(functionPropertyParam.getFrequentQuestions())) {
                functionPropertyParam.setFrequentQuestionList(new ArrayList<>(Arrays.asList(functionPropertyParam.getFrequentQuestions().split(";"))));
            }
        }
    }


    /**
     * 查询最大的顺序
     *
     * @return
     */
    private int selectNextOrder() {
        String cacheKey = RedisConstants.MAX_ORDER_BY_TYPE + "function_detail";
        Object cacheObject = redisCache.getCacheObject(cacheKey);
        int order = 0;
        if (cacheObject != null) {
            order = Integer.parseInt(cacheObject.toString());
        } else {
            Integer maxSort = functionDetailDao.selectMaxOrder();
            if (null != maxSort) {
                order = maxSort;
            }
        }
        return order + 1;
    }

    private void delNextOrder() {
        redisCache.deleteObject(RedisConstants.MAX_ORDER_BY_TYPE + "function_detail");
    }

    private String getFunctionsApiCacheKey(Long humanId) {
        return RedisConstants.SKILLS_API + humanId;
    }

    private String getFunctionsApiMetaDataCacheKey(Long humanId) {
        return RedisConstants.SKILLS_API_META + humanId;
    }


    @NotNull
    public JSONObject handleInParametersEnumData(JSONObject next, String name) {
        JSONObject inParametersAnalysis = new JSONObject();
        // 遍历第一个JSONObject对象并将其值复制到第二个JSONObject对象
        for (String key : next.keySet()) {
            Object value = next.get(key);
            inParametersAnalysis.put(key, value);
        }
        String inputParamEnumeration = next.getString("input_param_enumeration");
        if (StringUtils.isNotBlank(inputParamEnumeration)) {
            try {
                Map<String, Object> inputParamEnumMap = new HashMap<>();
                JSONObject jsonObject = JSONObject.parseObject(inputParamEnumeration);
                String type = jsonObject.getString("type");
                int format = jsonObject.getInteger("format");
                type = type.trim();
                if ("url".equals(type)) {
                    String thisSystemParam = EnvironmentUtil.thisSystemParam;
                    logger.info("获取的环境是：【{}】", thisSystemParam);
                    String url = jsonObject.getString("url");
                    if ("dev".equals(thisSystemParam)) {
                        url = jsonObject.getString("test_url");
                    }
                    if (StringUtils.isBlank(url)) {
                        throw new RuntimeException("获取请求参数枚举值url为空!");
                    }
                    url = url.trim();
                    inputParamEnumMap = getInParametersOfUrl(url, format);
                } else if ("constant".equals(type)) {
                    JSONArray data = jsonObject.getJSONArray("data");
                    inputParamEnumMap = getInParametersOfConstant(data, format);
                } else {
                    logger.warn("请求参数类型异常， name:【{}】, type:【{}】", name, type);
                    throw new RuntimeException("请求参数类型异常！");
                }
                inParametersAnalysis.put("input_param_enumeration", inputParamEnumMap);
            } catch (RuntimeException e) {
                logger.error("入参：【{}】枚举值：【{}】类型异常", name, inputParamEnumeration, e);
                String msg = String.format("请求参数：%s,枚举值：%s类型异常（需要json）", name, inputParamEnumeration);
                throw new RuntimeException(msg);
            }
        } else {
            inParametersAnalysis.put("input_param_enumeration", new HashMap<>());
        }
        return inParametersAnalysis;
    }


    /**
     * 通过url获取枚举值
     *
     * @param url
     * @param format
     * @return
     */
    private Map<String, Object> getInParametersOfUrl(String url, int format) {
        HashMap<String, Object> resultMap = new HashMap<>();
        String s = HttpClientService.doGet(url, null);
        logger.info("获取请求参数枚举值返回的结果是：【{}】, url:【{}】", s, url);
        if (StringUtils.isNotBlank(s)) {
            JSONObject jsonObject = JSONObject.parseObject(s);
            if ((jsonObject.getInteger("code") != null && jsonObject.getInteger("code") == 0) || (jsonObject.getInteger("status") != null && jsonObject.getInteger("status") == 1)) {
                JSONArray data = jsonObject.getJSONArray("data");
                return handleData(data, format);
            } else {
                return new HashMap<>();
            }
        }
        return resultMap;
    }

    /**
     * 枚举值为常量时组装枚举值
     *
     * @param data
     * @param format
     * @return
     */
    private Map<String, Object> getInParametersOfConstant(JSONArray data, int format) {
        return handleData(data, format);
    }

    /**
     * 将枚举值转成想要的格式
     *
     * @param data
     * @param format
     * @return
     */
    private HashMap<String, Object> handleData(JSONArray data, int format) {
        HashMap<String, Object> resultData = new HashMap<>();
        if (CollectionUtils.isEmpty(data)) {
            return resultData;
        }
        for (Object item : data) {
            JSONObject itemObj = JSONObject.parseObject(item.toString());
            String name = itemObj.getString("name");
            String value = itemObj.getString("value");
            if (StringUtils.isBlank(name)) {
                continue;
            }
            // format == 2 value不能为空
            if (InParametersEnumFormatEnum.NAME_VALUE.getType() == format && StringUtils.isBlank(value)) {
                logger.warn("format等于2value为空！");
                continue;
            }
            if (InParametersEnumFormatEnum.NAME.getType() == format) {
                value = name;
            }
            name = name.replace("，", ",");
            name = name.replaceAll(",*$", "");
            value = value.replace("，", ",");
            value = value.replaceAll(",*$", "");
            resultData.put(name, value);
        }
        return resultData;
    }

    /**
     * 技能归属是否包含「技能广场」（与 {@link FunctionCategoryEnum#FUNCTION_SQUARE} 的 code 一致）。
     */
    private static boolean categoryListContainsFunctionSquare(@Nullable List<String> categoryList) {
        if (CollectionUtils.isEmpty(categoryList)) {
            return false;
        }
        return categoryList.contains(FunctionCategoryEnum.FUNCTION_SQUARE.getCode());
    }

    /**
     * 获取绑定的爱思首页功能分类名称
     * @param functionIdList
     * @return
     */
    private Map<Long, String> getFunctionHomepageFunctionMap(List<Long> functionIdList) {
        if (CollectionUtils.isEmpty(functionIdList)) {
            return new HashMap<>();
        }
        List<HomepageFunctionDetailVo> homepageFunctionDetailVos = homepageFunctionDao.selectFunctionHomepageFunction(functionIdList);
        return homepageFunctionDetailVos.stream().collect(Collectors.groupingBy(HomepageFunctionDetailVo::getFunctionId,
                Collectors.mapping(HomepageFunctionDetailVo::getName, Collectors.joining(","))));

    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String syncResourceBindTypeBeforeBinding(Long functionId, Integer resourceBindType, Long operatorBoId) {
        if (functionId == null) {
            return "functionId不能为空";
        }
        if (resourceBindType == null) {
            return null;
        }
        if (!ResourceBindTypeEnum.isResourceBindTypeAllowedForManageSave(resourceBindType)) {
            return "资源绑定类型无效，请选择仅工具、仅数据集或工具+数据集";
        }
        FunctionDetail existing = functionDetailDao.selectByPrimaryKey(functionId);
        if (existing == null) {
            return "功能不存在";
        }
        ResourceBindTypeEnum newT = ResourceBindTypeEnum.resolve(resourceBindType);
        ResourceBindTypeEnum oldT = ResourceBindTypeEnum.resolve(existing.getResourceBindType());
        if (newT == oldT) {
            return null;
        }
        FunctionDetail patch = new FunctionDetail();
        patch.setId(functionId);
        patch.setResourceBindType(newT.getCode());
        patch.setUpdateBoId(operatorBoId);
        patch.setUpdateTime(new Date());
        functionDetailDao.updateByPrimaryKeySelective(patch);
        redisCache.deleteObject(RedisConstants.FUNCTION_DATASET_BINDING_LIST + functionId);
        cacheManageService.evictFunctionDetailWriteCaches(existing.getCode(), functionId);
        return null;
    }

    /**
     * 校验主档 {@code resource_bind_type}：管理端允许写入 1/2/3。
     */
    private Optional<String> validateResourceBindTypeForUpdate(FunctionDetailParam param) {
        Integer raw = param.getResourceBindType();
        if (raw == null) {
            return Optional.empty();
        }
        if (!ResourceBindTypeEnum.isResourceBindTypeAllowedForManageSave(raw)) {
            return Optional.of("资源绑定类型无效，请选择仅工具、仅数据集或工具+数据集");
        }
        return Optional.empty();
    }

    /**
     * 管理端 / 企业端共用写操作准入：个人技能仅创建人可操作；系统级、企业级不按 boId 再限。
     * 企业端删除/启停另有 {@code assertSkillOwned}；企业级禁止走 UniSphere，见
     * {@link #loadFunctionDetailForUniSphereRegister}。
     */
    private Optional<String> assertManageOperateAllowed(FunctionDetail existing, Long operatorBoId) {
        if (existing == null) {
            return Optional.of("该function不存在！");
        }
        Integer ownerType = existing.getOwnerType();
        if (ownerType == null || ConstantsSystem.isFunctionOwnerSystem(ownerType)
            || ConstantsSystem.isFunctionOwnerEnterprise(ownerType)) {
            return Optional.empty();
        }
        if (ownerType != ConstantsSystem.FUNCTION_OWNER_TYPE_USER) {
            return Optional.of("数据归属类型无效");
        }
        if (operatorBoId == null) {
            return Optional.of("用户未登录");
        }
        String ownerId = existing.getOwnerId();
        if (StringUtils.isBlank(ownerId) || !ownerId.equals(String.valueOf(operatorBoId))) {
            return Optional.of("您没有权限操作该个人技能");
        }
        return Optional.empty();
    }

    private boolean resolveManageCanOperate(FunctionDetail detail, Long operatorBoId) {
        return assertManageOperateAllowed(detail, operatorBoId).isEmpty();
    }

    /**
     * 解析数据归属：系统级 ownerId=0；用户级强制为当前登录 boId。
     */
    private Optional<String> applyOwnerFieldsForSave(FunctionDetailParam param, Long boId) {
        Integer ownerType = param.getOwnerType();
        if (ownerType == null) {
            ownerType = ConstantsSystem.FUNCTION_OWNER_TYPE_SYSTEM;
            param.setOwnerType(ownerType);
        }
        if (!ConstantsSystem.isManageOrPortalOwnerType(ownerType)) {
            return Optional.of("数据归属类型无效");
        }
        if (ConstantsSystem.isFunctionOwnerSystem(ownerType)) {
            param.setOwnerId("0");
        } else {
            if (boId == null) {
                return Optional.of("用户未登录");
            }
            param.setOwnerId(String.valueOf(boId));
        }
        return Optional.empty();
    }

    private Optional<String> generateAndSetFunctionCode(FunctionDetailParam param) {
        for (int attempt = 0; attempt < 3; attempt++) {
            String code = UUID.randomUUID().toString().replace("-", "");
            if (functionDetailDao.selectByCode(code) == null) {
                param.setCode(code);
                return Optional.empty();
            }
        }
        return Optional.of("系统繁忙，请重试");
    }

    /**
     * 校验技能版本：1 兼容版 / 2 标准版。
     *
     * @param existing 更新时传入库中记录，新建传 null
     */
    private Optional<String> validateVersionTypeForSave(FunctionDetailParam param, FunctionDetail existing) {
        if (param.getVersionType() != null && !FunctionVersionTypeEnum.isValid(param.getVersionType())) {
            return Optional.of("技能版本类型无效");
        }
        if (existing != null) {
            return Optional.empty();
        }
        // 暂放宽：标准版新建不强制 instruction 非空（管理端 Skill 说明 Tab 为选填）
        // FunctionVersionTypeEnum resolved = FunctionVersionTypeEnum.resolve(param.getVersionType());
        // if (resolved.requiresInstructionOnCreate() && StringUtils.isBlank(param.getInstruction())) {
        //     return Optional.of("标准版技能的操作说明(instruction)不能为空");
        // }
        return Optional.empty();
    }

}
