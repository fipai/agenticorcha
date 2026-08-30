package com.nxin.chatbot.digital.service.impl.function;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.digital.dao.FunctionDetailDao;
import com.nxin.chatbot.digital.dao.FunctionRelationDao;
import com.nxin.chatbot.digital.dao.HomepageFunctionBindingDao;
import com.nxin.chatbot.digital.dao.HomepageFunctionDao;
import com.nxin.chatbot.digital.domain.function.*;
import com.nxin.chatbot.digital.domain.param.FunctionDetailParam;
import com.nxin.chatbot.digital.domain.param.HomepageFunctionParam;
import com.nxin.chatbot.digital.service.CacheManageService;
import com.nxin.chatbot.digital.service.function.HomepageFunctionBindingService;
import com.nxin.chatbot.digital.service.function.HomepageFunctionService;
import com.nxin.chatbot.digital.vo.HomepageFunctionDetailVo;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

/**
 * 首页功能管理
 */
@Service
public class HomepageFunctionServiceImpl implements HomepageFunctionService {

    private static final Logger logger = LoggerFactory.getLogger(HomepageFunctionServiceImpl.class);

    private static final int MARKET_SPEC_BIND_VALUE_MAX_LEN = 64;

    private static final int MARKET_SPEC_LIST_MAX_SIZE = 50;

    private static final int CLASSIFICATION_GROUP_LIST_MAX_SIZE = 20;

    @Resource
    private HomepageFunctionDao homepageFunctionDao;
    @Resource
    private FunctionRelationDao functionRelationDao;
    @Resource
    private HomepageFunctionBindingDao homepageFunctionBindingDao;
    @Resource
    private HomepageFunctionBindingService homepageFunctionBindingService;
    @Resource
    private FunctionDetailDao functionDetailDao;
    @Resource
    private CacheManageService cacheManageService;

    @Override
    public SysResult<?> getManageHomepageFunctionPageList(HomepageFunctionParam param) {
        JSONObject resultObj = new JSONObject();
        resultObj.put("total", 0);
        resultObj.put("list", new ArrayList<>());
        int amount = homepageFunctionDao.selectTotalAmount(param);
        if (amount < 1) {
            return SysResult.success(resultObj);
        }
        resultObj.put("total", amount);
        List<HomepageFunction> list = homepageFunctionDao.selectPageList(param);
        resultObj.put("list", list);
        return SysResult.success(resultObj);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysResult<?> insertHomepageFunction(HomepageFunctionParam param, Long boId) {
        SysResult<?> validateResult = validateParam(param);
        if (validateResult != null) {
            return validateResult;
        }
        HomepageFunction selectByCode = homepageFunctionDao.selectByCode(param.getCode());
        if (selectByCode != null) {
            return SysResult.fail("code不能重复");
        }
        if (param.getClassificationType() == null) {
            param.setClassificationType(2);
        }
        HomepageFunction nameDup = homepageFunctionDao.selectByNameAndClassificationType(param.getName(),
                param.getClassificationType());
        if (nameDup != null) {
            return SysResult.fail("同一分类类型下名称不能重复");
        }
        if (Objects.equals(param.getClassificationType(), 2) && param.getMarketSpecCodeList() != null) {
            SysResult<?> specValidate = validateMarketSpecCodeList(param.getMarketSpecCodeList());
            if (specValidate != null) {
                return specValidate;
            }
        }
        if (Objects.equals(param.getClassificationType(), 2) && param.getClassificationGroupIdList() != null) {
            SysResult<?> groupValidate = validateClassificationGroupIdList(param.getClassificationGroupIdList());
            if (groupValidate != null) {
                return groupValidate;
            }
        }
        if (param.getOrder() == null) {
            param.setOrder(getNextOrder());
        }
        Date now = new Date();
        param.setCreateBoId(boId);
        param.setUpdateBoId(boId);
        param.setCreateTime(now);
        param.setUpdateTime(now);
        homepageFunctionDao.insertSelective(param);
        Long newId = param.getId();
        if (newId != null && Objects.equals(param.getClassificationType(), 2)) {
            if (param.getMarketSpecCodeList() != null) {
                List<String> normalized = normalizeMarketSpecCodeList(param.getMarketSpecCodeList());
                replaceMarketSpecBindings(newId, normalized, boId);
            }
            if (param.getClassificationGroupIdList() != null) {
                List<Long> normalizedGroupIds = normalizeClassificationGroupIdList(param.getClassificationGroupIdList());
                replaceClassificationGroupBindings(newId, normalizedGroupIds, boId);
            }
        }
        logger.info("新增首页功能成功, code:{}, boId:{}", param.getCode(), boId);
        cacheManageService.deletePortalAIBrainSkillBriefByFunctionCategoryCache();
        return SysResult.success("新增成功");
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysResult<?> updateHomepageFunction(HomepageFunctionParam param, Long boId) {
        if (param.getId() == null) {
            return SysResult.fail("id不能为空");
        }
        HomepageFunction dbData = homepageFunctionDao.selectByPrimaryKey(param.getId());
        if (dbData == null) {
            return SysResult.fail("该功能不存在");
        }
        if (StringUtils.isNotBlank(param.getCode()) && !StringUtils.equals(param.getCode(), dbData.getCode())) {
            HomepageFunction byCode = homepageFunctionDao.selectByCode(param.getCode());
            if (byCode != null) {
                return SysResult.fail("code不能重复");
            }
        }
        String effectiveName = StringUtils.isNotBlank(param.getName()) ? param.getName() : dbData.getName();
        Integer effectiveType = param.getClassificationType() != null ? param.getClassificationType()
                : dbData.getClassificationType();
        if (effectiveType == null) {
            effectiveType = 2;
        }
        HomepageFunction nameDup = homepageFunctionDao.selectByNameAndClassificationType(effectiveName, effectiveType);
        if (nameDup != null && !Objects.equals(nameDup.getId(), param.getId())) {
            return SysResult.fail("同一分类类型下名称不能重复");
        }
        if (Objects.equals(effectiveType, 2) && param.getMarketSpecCodeList() != null) {
            SysResult<?> specValidate = validateMarketSpecCodeList(param.getMarketSpecCodeList());
            if (specValidate != null) {
                return specValidate;
            }
        }
        if (Objects.equals(effectiveType, 2) && param.getClassificationGroupIdList() != null) {
            SysResult<?> groupValidate = validateClassificationGroupIdList(param.getClassificationGroupIdList());
            if (groupValidate != null) {
                return groupValidate;
            }
        }
        param.setUpdateBoId(boId);
        param.setUpdateTime(new Date());
        homepageFunctionDao.updateByPrimaryKeySelective(param);
        if (!Objects.equals(effectiveType, 2)) {
            homepageFunctionBindingDao.deleteByHomepageFunctionId(param.getId());
            homepageFunctionBindingService.evictDistinctBindValuesForAllTrackedTypes();
        } else {
            if (param.getMarketSpecCodeList() != null) {
                List<String> normalized = normalizeMarketSpecCodeList(param.getMarketSpecCodeList());
                replaceMarketSpecBindings(param.getId(), normalized, boId);
            }
            if (param.getClassificationGroupIdList() != null) {
                List<Long> normalizedGroupIds = normalizeClassificationGroupIdList(param.getClassificationGroupIdList());
                replaceClassificationGroupBindings(param.getId(), normalizedGroupIds, boId);
            }
        }
        logger.info("更新首页功能成功, id:{}, boId:{}", param.getId(), boId);
        cacheManageService.deletePortalAIBrainSkillBriefByFunctionCategoryCache();
        return SysResult.success("更新成功");
    }

    @Override
    public SysResult<?> detail(Long id) {
        if (id == null) {
            return SysResult.fail("id不能为空");
        }
        HomepageFunction homepageFunction = homepageFunctionDao.selectByPrimaryKey(id);
        if (homepageFunction == null) {
            return SysResult.fail("该功能不存在");
        }
        HomepageFunctionParam vo = new HomepageFunctionParam();
        BeanUtils.copyProperties(homepageFunction, vo);
        vo.setMarketSpecCodeList(homepageFunctionBindingDao.selectBindValuesByHomepageFunctionIdAndBindType(id,
                HomepageFunctionBindType.MARKET_SPEC));
        vo.setClassificationGroupIdList(parseClassificationGroupBindValues(
                homepageFunctionBindingDao.selectBindValuesByHomepageFunctionIdAndBindType(id,
                        HomepageFunctionBindType.CLASSIFICATION_GROUP)));
        return SysResult.success(vo);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysResult<?> deleteByCode(String code, Long boId) {
        if (StringUtils.isBlank(code)) {
            return SysResult.fail("code不能为空");
        }
        HomepageFunction selectByCode = homepageFunctionDao.selectByCode(code);
        if (selectByCode == null) {
            return SysResult.fail("该功能不存在");
        }
        Long id = selectByCode.getId();
        // 查询是否已经关联了功能
        List<FunctionRelation> functionRelations = functionRelationDao.selectByRelationIdAndRelationType(id, 1);
        if (!CollectionUtils.isEmpty(functionRelations)) {
            List<Long> functionIds = functionRelations.stream().map(FunctionRelation::getFunctionId).toList();
            return SysResult.fail("已经关联了功能: " + functionIds + ", 不能删除");
        }
        homepageFunctionBindingDao.deleteByHomepageFunctionId(id);
        homepageFunctionBindingService.evictDistinctBindValuesForAllTrackedTypes();
        homepageFunctionDao.deleteByCode(code);
        logger.info("删除首页功能成功, code:{}, boId:{}", code, boId);
        cacheManageService.deletePortalAIBrainSkillBriefByFunctionCategoryCache();
        return SysResult.success("删除成功");
    }


    /**
     * 获取功能对应的首页技能分类
     * @param functionIdList
     * @return
     */
    @Override
    public List<HomepageFunctionDetailVo> getFunctionHomepageFunctionList(List<Long> functionIdList) {
        if (CollectionUtils.isEmpty(functionIdList)) {
            logger.warn("功能id列表为空！functionIdList:[{}]", functionIdList);
            return new ArrayList<>();
        }
        // 查询首页功能关联关系
        List<HomepageFunctionDetailVo> resultList = homepageFunctionDao.selectFunctionHomepageFunction(functionIdList);
        if (CollectionUtils.isEmpty(resultList)) {
            logger.warn("查询首页功能关联关系为空！functionIdList:[{}]", functionIdList);
            return new ArrayList<>();
        }
        // 去重
        resultList = resultList.stream()
                .collect(Collectors.toMap(
                        HomepageFunctionDetailVo::getId,
                        Function.identity(),
                        (v1, v2) -> v1
                ))
                .values().stream().toList();
        if (!CollectionUtils.isEmpty(resultList)) {
            // 排序：先按order排序，再按更新时间倒序排序
            resultList = resultList.stream().sorted(Comparator.comparing(HomepageFunctionDetailVo::getOrder, Comparator.nullsLast(Comparator.naturalOrder()))
                    .thenComparing(HomepageFunctionDetailVo::getUpdateTime, Comparator.nullsLast(Comparator.reverseOrder()))).collect(Collectors.toList());
        }
        return resultList;
    }

    /**
     * 每个功能 id 对应一条首页分类：同一功能多条关联时按 {@code homepage_function.order} 升序、{@code update_time} 倒序取第一条。
     */
    @Override
    public Map<Long, HomepageFunctionDetailVo> getFunctionHomepageFunctionMap(List<Long> functionIdList) {
        if (CollectionUtils.isEmpty(functionIdList)) {
            return Collections.emptyMap();
        }
        List<HomepageFunctionDetailVo> rows = homepageFunctionDao.selectFunctionHomepageFunction(functionIdList);
        if (CollectionUtils.isEmpty(rows)) {
            return Collections.emptyMap();
        }
        Comparator<HomepageFunctionDetailVo> rowSort =
            Comparator.comparing(HomepageFunctionDetailVo::getOrder, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(HomepageFunctionDetailVo::getUpdateTime, Comparator.nullsLast(Comparator.reverseOrder()));
        Map<Long, HomepageFunctionDetailVo> out = new HashMap<>();
        Map<Long, List<HomepageFunctionDetailVo>> byFunctionId = rows.stream()
            .filter(r -> r.getFunctionId() != null)
            .collect(Collectors.groupingBy(HomepageFunctionDetailVo::getFunctionId));
        for (Map.Entry<Long, List<HomepageFunctionDetailVo>> e : byFunctionId.entrySet()) {
            List<HomepageFunctionDetailVo> chosen = e.getValue().stream()
                .collect(Collectors.toMap(HomepageFunctionDetailVo::getId, Function.identity(), (a, b) -> a))
                .values()
                .stream()
                .sorted(rowSort)
                .toList();
            if (!chosen.isEmpty()) {
                out.put(e.getKey(), chosen.getFirst());
            }
        }
        return out;
    }

    @Override
    public List<HomepageFunctionDetailVo> selectHomepageCategoryListByType(List<String> typeList) {
        FunctionDetailParam param = new FunctionDetailParam();
        param.setCategoryList(typeList);
        param.setPageNum(1);
        param.setPageSize(10000);
        param.setStateList(new ArrayList<>(List.of(1)));
        List<FunctionDetail> functionDetails = functionDetailDao.selectPageList(param);
        if (CollectionUtils.isEmpty(functionDetails)) {
            logger.warn("查询首页功能分类对应的function为空, typeList:{}", typeList);
            return new ArrayList<>();
        }
        List<Long> functionIdList = functionDetails.stream().map(FunctionDetail::getId).toList();
        return getFunctionHomepageFunctionList(functionIdList);

    }

    private SysResult<?> validateParam(HomepageFunctionParam param) {
        if (param == null) {
            return SysResult.fail("参数不能为空");
        }
        if (StringUtils.isBlank(param.getCode())) {
            return SysResult.fail("code不能为空");
        }
        if (StringUtils.isBlank(param.getName())) {
            return SysResult.fail("名称不能为空");
        }
        return null;
    }

    private SysResult<?> validateMarketSpecCodeList(List<String> rawList) {
        if (CollectionUtils.isEmpty(rawList)) {
            return null;
        }
        List<String> normalized = normalizeMarketSpecCodeList(rawList);
        if (normalized.size() > MARKET_SPEC_LIST_MAX_SIZE) {
            return SysResult.fail("应用市场规格数量不能超过" + MARKET_SPEC_LIST_MAX_SIZE);
        }
        for (String code : normalized) {
            if (code.length() > MARKET_SPEC_BIND_VALUE_MAX_LEN) {
                return SysResult.fail("应用市场规格编码长度不能超过" + MARKET_SPEC_BIND_VALUE_MAX_LEN);
            }
        }
        return null;
    }

    /**
     * trim、去空串、按首次出现顺序去重
     */
    private List<String> normalizeMarketSpecCodeList(List<String> rawList) {
        List<String> out = new ArrayList<>();
        if (CollectionUtils.isEmpty(rawList)) {
            return out;
        }
        Set<String> seen = new HashSet<>();
        for (String raw : rawList) {
            if (raw == null) {
                continue;
            }
            String t = raw.trim();
            if (t.isEmpty()) {
                continue;
            }
            if (seen.add(t)) {
                out.add(t);
            }
        }
        return out;
    }

    /**
     * 全量替换 MARKET_SPEC 类型绑定（调用前已校验列表合法性）
     */
    private void replaceMarketSpecBindings(Long homepageFunctionId, List<String> normalizedCodes, Long boId) {
        homepageFunctionBindingDao.deleteByHomepageFunctionIdAndBindType(homepageFunctionId,
                HomepageFunctionBindType.MARKET_SPEC);
        if (!CollectionUtils.isEmpty(normalizedCodes)) {
            List<HomepageFunctionBinding> batch = new ArrayList<>();
            for (int i = 0; i < normalizedCodes.size(); i++) {
                HomepageFunctionBinding row = new HomepageFunctionBinding();
                row.setHomepageFunctionId(homepageFunctionId);
                row.setBindType(HomepageFunctionBindType.MARKET_SPEC);
                row.setBindValue(normalizedCodes.get(i));
                row.setSort(i);
                row.setCreateBoId(boId);
                row.setUpdateBoId(boId);
                batch.add(row);
            }
            homepageFunctionBindingDao.insertBatch(batch);
        }
        homepageFunctionBindingService.evictDistinctBindValues(HomepageFunctionBindType.MARKET_SPEC);
    }

    private SysResult<?> validateClassificationGroupIdList(List<Long> rawList) {
        List<Long> normalized = normalizeClassificationGroupIdList(rawList);
        if (normalized.size() > CLASSIFICATION_GROUP_LIST_MAX_SIZE) {
            return SysResult.fail("所属分组数量不能超过" + CLASSIFICATION_GROUP_LIST_MAX_SIZE);
        }
        for (Long groupId : normalized) {
            HomepageFunction row = homepageFunctionDao.selectByPrimaryKey(groupId);
            if (row == null) {
                return SysResult.fail("所属分组不存在: " + groupId);
            }
            if (!Objects.equals(row.getClassificationType(), 1)) {
                return SysResult.fail("仅可选择「技能分类的分组」作为所属分组: " + groupId);
            }
        }
        return null;
    }

    /**
     * 去 null、按首次出现顺序去重
     */
    private List<Long> normalizeClassificationGroupIdList(List<Long> rawList) {
        List<Long> out = new ArrayList<>();
        if (CollectionUtils.isEmpty(rawList)) {
            return out;
        }
        Set<Long> seen = new LinkedHashSet<>();
        for (Long raw : rawList) {
            if (raw == null) {
                continue;
            }
            if (seen.add(raw)) {
                out.add(raw);
            }
        }
        return out;
    }

    private List<Long> parseClassificationGroupBindValues(List<String> bindValues) {
        List<Long> out = new ArrayList<>();
        if (CollectionUtils.isEmpty(bindValues)) {
            return out;
        }
        for (String s : bindValues) {
            if (StringUtils.isBlank(s)) {
                continue;
            }
            try {
                out.add(Long.parseLong(s.trim()));
            } catch (NumberFormatException ignored) {
                logger.warn("忽略非法所属分组 bind_value: {}", s);
            }
        }
        return out;
    }

    /**
     * 全量替换 CLASSIFICATION_GROUP 类型绑定（调用前已校验列表合法性）
     */
    private void replaceClassificationGroupBindings(Long homepageFunctionId, List<Long> normalizedIds, Long boId) {
        homepageFunctionBindingDao.deleteByHomepageFunctionIdAndBindType(homepageFunctionId,
                HomepageFunctionBindType.CLASSIFICATION_GROUP);
        if (!CollectionUtils.isEmpty(normalizedIds)) {
            List<HomepageFunctionBinding> batch = new ArrayList<>();
            for (int i = 0; i < normalizedIds.size(); i++) {
                HomepageFunctionBinding row = new HomepageFunctionBinding();
                row.setHomepageFunctionId(homepageFunctionId);
                row.setBindType(HomepageFunctionBindType.CLASSIFICATION_GROUP);
                row.setBindValue(String.valueOf(normalizedIds.get(i)));
                row.setSort(i);
                row.setCreateBoId(boId);
                row.setUpdateBoId(boId);
                batch.add(row);
            }
            homepageFunctionBindingDao.insertBatch(batch);
        }
    }

    private int getNextOrder() {
        Integer maxOrder = homepageFunctionDao.selectMaxOrder();
        if (maxOrder == null) {
            return 1;
        }
        return maxOrder + 1;
    }
}
