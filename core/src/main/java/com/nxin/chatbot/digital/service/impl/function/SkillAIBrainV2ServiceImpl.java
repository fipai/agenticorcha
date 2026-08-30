package com.nxin.chatbot.digital.service.impl.function;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.client.ArchitecturePrivilegesClient;
import com.nxin.chatbot.common.config.ArchitecturePrivilegesConfigAccessor;
import com.nxin.chatbot.common.constants.ConstantsSystem;
import com.nxin.chatbot.common.utils.ArchitectureEnterpriseTreeUtils;
import com.nxin.chatbot.digital.dao.FunctionDetailDao;
import com.nxin.chatbot.digital.domain.function.FunctionAIBrainParam;
import com.nxin.chatbot.digital.domain.function.FunctionDetail;
import com.nxin.chatbot.digital.domain.function.FunctionExternalBinding;
import com.nxin.chatbot.digital.domain.param.SkillSubscribeQueryParam;
import com.nxin.chatbot.digital.enums.FunctionDetailStateEnum;
import com.nxin.chatbot.digital.service.function.SkillAIBrainV2Service;
import com.nxin.chatbot.digital.service.function.FunctionExternalBindingService;
import com.nxin.chatbot.digital.service.function.FunctionPortalCreateService;
import com.nxin.chatbot.digital.service.function.HomepageFunctionService;
import com.nxin.chatbot.digital.service.function.SkillSubscribeService;
import com.nxin.chatbot.digital.vo.FunctionDetailVo;
import com.nxin.chatbot.digital.vo.FunctionExternalBindingActiveVo;
import com.nxin.chatbot.digital.vo.FunctionSimpleDetailVo;
import com.nxin.chatbot.digital.vo.HomepageFunctionDetailVo;
import com.nxin.chatbot.digital.vo.SkillSubscribeCountVo;
import com.nxin.chatbot.digital.vo.SkillSubscribeStatusVo;
import com.nxin.common.utils.CommonUtils;
import jakarta.annotation.Resource;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

/**
 * AI 大脑门户 v2 技能列表实现。
 */
@Service
@Slf4j
public class SkillAIBrainV2ServiceImpl implements SkillAIBrainV2Service {

    private static final String SKILL_CFG_BUSINESS_DOMAIN_RELS = "businessDomainRels";

    private static final String SKILL_CFG_FUNCTION_CATEGORY_RELS = "functionCategoryRels";
    private static final String MY_CREATED_TAG = "我创建的";
    private static final String JSON_SKILL_ID = "skillId";
    private static final List<Integer> RECOMMENDED_STATE_LIST = List.of(1);

    @Resource
    private FunctionDetailDao functionDetailDao;
    @Resource
    private FunctionPortalCreateService functionPortalCreateService;
    @Resource
    private ArchitecturePrivilegesClient architecturePrivilegesClient;
    @Resource
    private ArchitecturePrivilegesConfigAccessor architecturePrivilegesConfigAccessor;
    @Resource
    private FunctionExternalBindingService functionExternalBindingService;
    @Resource
    private SkillSubscribeService skillSubscribeService;
    @Resource
    private HomepageFunctionService homepageFunctionService;

    @Override
    public JSONObject pageMyCreatedFunctionOptions(FunctionAIBrainParam param, Long userId) {
        JSONObject result = emptyPageResult();
        if (param == null || userId == null) {
            return result;
        }
        // 1）用户级 + 系统级自建，按 code 去重保留靠前项
        List<FunctionSimpleDetailVo> merged = listMyCreatedFunctionsOnly(param, userId);
        // 2）名称/描述搜索（分页前过滤）
        merged = filterMyCreatedBySearch(merged, param.getSearch());
        result.put("total", merged.size());
        // 3）内存分页
        result.put("list", CommonUtils.paginate(merged, param));
        return result;
    }

    @Override
    public List<JSONObject> listEnterpriseFunctionCategories(FunctionAIBrainParam param, Integer filterVersionType) {
        if (param == null || param.getGroupId() == null || param.getEnterpriseId() == null) {
            return new ArrayList<>();
        }
        List<JSONObject> flattened =
            loadFlattenedEnterpriseCategories(param.getGroupId(), param.getEnterpriseId(), null);
        flattened = filterFlattenedCategoriesByBoundSkills(flattened, filterVersionType);
        String searchKeyword = resolveEnterpriseSearch(param);
        if (searchKeyword != null) {
            flattened = filterFlattenedCategoriesBySkillSearch(flattened, searchKeyword, filterVersionType);
        }
        return extractEnterpriseCategories(flattened);
    }

    @Override
    public JSONObject pageEnterpriseFunctionList(FunctionAIBrainParam param, Long userId, Integer filterVersionType) {
        JSONObject result = emptyPageResult();
        if (param == null || userId == null) {
            return result;
        }
        String searchKeyword = resolveEnterpriseSearch(param);
        String categoryId = StringUtils.trimToNull(param.getCategoryId());
        // 1）拉企业功能树并展平
        List<JSONObject> flattenedCategories = loadFlattenedEnterpriseCategories(param.getGroupId(), param.getEnterpriseId(), categoryId);
        if (CollectionUtils.isEmpty(flattenedCategories)) {
            return result;
        }
        // 2）外部 id → 本地 function_id（绑定联查已带 state / version_type，内存过滤）
        Set<String> extIds = new HashSet<>();
        for (JSONObject category : flattenedCategories) {
            collectPrivilegeExternalIdsDeep(category, extIds);
        }
        Map<String, Long> externalToFunction = loadExternalToFunctionMap(extIds, filterVersionType);
        // 3）组装平铺技能项
        List<JSONObject> allItems = buildEnterpriseSkillItems(flattenedCategories, externalToFunction);
        if (categoryId != null) {
            allItems = allItems.stream()
                .filter(item -> categoryId.equals(String.valueOf(item.get("category_id"))))
                .collect(Collectors.toList());
        }
        // 4）名称/描述搜索（分页前过滤）
        if (searchKeyword != null) {
            allItems = filterEnterpriseItemsBySearch(allItems, searchKeyword);
        }
        // 5）订阅态筛选（分页前过滤，保证 total 与分页结果一致）
        Boolean subscribedFilter = param.getSubscribed();
        if (subscribedFilter != null) {
            allItems = filterEnterpriseItemsBySubscribed(allItems, subscribedFilter, userId, param.getEnterpriseId(),
                param.getGroupId());
        }
        result.put("total", allItems.size());
        List<JSONObject> pageItems = CommonUtils.paginate(allItems, param);
        // 6）当前页批量补本地技能字段（与 getMyFunctionOptions 的 FunctionSimpleDetailVo 对齐）
        enrichFunctionDetailOnEnterpriseItems(pageItems, userId);
        // 7）当前页批量查订阅态与订阅数（仅当前页 skillId，汇总表一次 IN 查询）
        enrichSubscribeInfoOnEnterpriseItems(pageItems, userId, param.getEnterpriseId(), param.getGroupId());
        result.put("list", pageItems);
        return result;
    }

    /**
     * 拉取企业功能树并展平为一级 category + privilege 叶子；无有效参数或配置时返回空列表。
     */
    private List<JSONObject> loadFlattenedEnterpriseCategories(Long groupId, Long enterpriseId, String categoryId) {
        if (null  == groupId || null == enterpriseId) {
            log.warn("loadFlattenedEnterpriseCategories() groupId and enterpriseId can't be null");
            return Collections.emptyList();
        }
        String businessDomainId = resolveBusinessDomainId();
        if (businessDomainId == null) {
            log.warn("[ai-brain-v2] loadFlattenedEnterpriseCategories businessDomainId 未配置");
            return Collections.emptyList();
        }
        // categoryId 未传时默认取 Apollo skillConfig.functionCategoryRels
        String resolvedCategoryId = StringUtils.trimToNull(categoryId);
        if (resolvedCategoryId == null) {
            resolvedCategoryId = resolveFunctionCategoryId();
        }
        List<JSONObject> treeRoots = architecturePrivilegesClient.listEnterpriseFunctionsTreeWithApiKey(
            String.valueOf(groupId),
            businessDomainId,
            String.valueOf(enterpriseId),
            resolvedCategoryId,
            null);
        if (CollectionUtils.isEmpty(treeRoots)) {
            return Collections.emptyList();
        }
        // 挂载根（functionCategoryRels）场景：剥掉 API 返回的包装根，与 options-tree / 权限中心一层子节点对齐
        String mountRootId = resolveFunctionCategoryId();
        if (mountRootId != null && mountRootId.equals(resolvedCategoryId)) {
            treeRoots = ArchitectureEnterpriseTreeUtils.removeConfiguredCategoryRoot(treeRoots, mountRootId);
        }
        return flattenEnterpriseFunctionsTree(treeRoots);
    }

    @Override
    public JSONObject pageRecommendedSkillBriefs(FunctionAIBrainParam param) {
        JSONObject result = emptyPageResult();
        int offset = param == null ? 0 : safeOffset(param);
        int pageSize = param == null ? 10 : safePageSize(param);
        // 1）总数
        int total = functionDetailDao.countRecommendedSkillBriefs(
            RECOMMENDED_STATE_LIST,
            ConstantsSystem.FUNCTION_OWNER_TYPE_SYSTEM,
            true);
        result.put("total", total);
        if (total <= 0) {
            return result;
        }
        // 2）分页列表（与 v1 推荐条件一致：系统级 + 权限中心绑定）
        List<FunctionDetailVo> rows = functionDetailDao.selectRecommendedSkillBriefsPage(
            RECOMMENDED_STATE_LIST,
            ConstantsSystem.FUNCTION_OWNER_TYPE_SYSTEM,
            true,
            offset,
            pageSize);
        result.put("list", CollectionUtils.isEmpty(rows) ? new ArrayList<>() : rows);
        return result;
    }

    /**
     * 「我创建的」搜索：匹配中文名称或描述；{@code search} 为空时不限制。
     */
    private static List<FunctionSimpleDetailVo> filterMyCreatedBySearch(List<FunctionSimpleDetailVo> items,
        String search) {
        String keyword = StringUtils.trimToNull(search);
        if (keyword == null || CollectionUtils.isEmpty(items)) {
            return items;
        }
        return items.stream().filter(item -> matchesMyCreatedSearch(item, keyword)).collect(Collectors.toList());
    }

    private static boolean matchesMyCreatedSearch(FunctionSimpleDetailVo item, String keyword) {
        if (item == null) {
            return false;
        }
        if (StringUtils.containsIgnoreCase(StringUtils.defaultString(item.getFunctionName()), keyword)) {
            return true;
        }
        return StringUtils.containsIgnoreCase(StringUtils.defaultString(item.getFunctionDescription()), keyword);
    }

    private List<FunctionSimpleDetailVo> listMyCreatedFunctionsOnly(FunctionAIBrainParam param, Long userId) {
        Boolean isFarmFunction = Boolean.TRUE.equals(param.getIsFarm()) ? Boolean.TRUE : Boolean.FALSE;
        Integer excludeDeleted = FunctionDetailStateEnum.DELETED.getCode();
        String ownerId = String.valueOf(userId);
        List<FunctionSimpleDetailVo> result = new ArrayList<>();
        Set<String> seenCodes = new HashSet<>();
        // 1）用户级 ownerType=2
        appendMyCreatedByOwnerType(result, seenCodes, ConstantsSystem.FUNCTION_OWNER_TYPE_USER, ownerId, null,
            isFarmFunction, excludeDeleted, param.getVersionType());
        // 2）系统级 ownerType=1 且 create_bo_id=当前用户
        appendMyCreatedByOwnerType(result, seenCodes, ConstantsSystem.FUNCTION_OWNER_TYPE_SYSTEM, null, userId,
            isFarmFunction, excludeDeleted, param.getVersionType());
        functionPortalCreateService.enrichPortalDeleteAllowed(result, userId);
        for (FunctionSimpleDetailVo item : result) {
            item.setFunctionTypeName(MY_CREATED_TAG);
        }
        return result;
    }

    private void appendMyCreatedByOwnerType(List<FunctionSimpleDetailVo> result, Set<String> seenCodes,
        int ownerType, String ownerId, Long createBoId, Boolean isFarmFunction, Integer excludeDeleted,
        Integer versionType) {
        List<FunctionSimpleDetailVo> rows = functionDetailDao.selectFunctionsByOwnerTypeForPortal(
            ownerType, ownerId, createBoId, null, excludeDeleted, isFarmFunction, versionType);
        if (CollectionUtils.isEmpty(rows)) {
            return;
        }
        for (FunctionSimpleDetailVo item : rows) {
            String code = StringUtils.trimToNull(item.getFunctionCode());
            if (code != null && seenCodes.contains(code)) {
                continue;
            }
            result.add(item);
            if (code != null) {
                seenCodes.add(code);
            }
        }
    }

    private String resolveBusinessDomainId() {
        return architecturePrivilegesConfigAccessor.readSkillConfigTrimmedString(SKILL_CFG_BUSINESS_DOMAIN_RELS);
    }

    private String resolveFunctionCategoryId() {
        return architecturePrivilegesConfigAccessor.readSkillConfigTrimmedString(SKILL_CFG_FUNCTION_CATEGORY_RELS);
    }

    private static String resolveEnterpriseSearch(FunctionAIBrainParam param) {
        if (param == null) {
            return null;
        }
        String search = StringUtils.trimToNull(param.getSearch());
        if (search != null) {
            return search;
        }
        String name = StringUtils.trimToNull(param.getName());
        if (name != null) {
            return name;
        }
        return StringUtils.trimToNull(param.getKeywords());
    }

    /**
     * 企业功能树展平：保留顶层 category，子树中 privilege 叶子直接挂到该 category 下（跳过中间 category）。
     */
    private static List<JSONObject> flattenEnterpriseFunctionsTree(List<JSONObject> roots) {
        if (CollectionUtils.isEmpty(roots)) {
            return Collections.emptyList();
        }
        List<JSONObject> result = new ArrayList<>();
        for (JSONObject node : roots) {
            if (node == null) {
                continue;
            }
            String nodeType = architectureNodeType(node);
            if (ConstantsSystem.ARCHITECTURE_TREE_NODE_TYPE_PRIVILEGE.equalsIgnoreCase(nodeType)) {
                continue;
            }
            if (!ConstantsSystem.ARCHITECTURE_TREE_NODE_TYPE_CATEGORY.equalsIgnoreCase(nodeType)) {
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

    private static List<JSONObject> extractEnterpriseCategories(List<JSONObject> flattenedCategories) {
        if (CollectionUtils.isEmpty(flattenedCategories)) {
            return new ArrayList<>();
        }
        List<JSONObject> categories = new ArrayList<>(flattenedCategories.size());
        for (JSONObject category : flattenedCategories) {
            JSONObject cat = new JSONObject();
            cat.put(ConstantsSystem.ARCHITECTURE_TREE_JSON_ID, category.get(ConstantsSystem.ARCHITECTURE_TREE_JSON_ID));
            cat.put("name", category.get("name"));
            cat.put("full_name", category.get("full_name"));
            cat.put(ConstantsSystem.ARCHITECTURE_TREE_JSON_NODE_TYPE,
                ConstantsSystem.ARCHITECTURE_TREE_NODE_TYPE_CATEGORY);
            categories.add(cat);
        }
        return categories;
    }

    /**
     * 企业分类 Tab：仅保留其下至少有一个已发布且符合 {@code filterVersionType} 的本地绑定技能。
     */
    private List<JSONObject> filterFlattenedCategoriesByBoundSkills(List<JSONObject> flattenedCategories,
        Integer filterVersionType) {
        if (filterVersionType == null || CollectionUtils.isEmpty(flattenedCategories)) {
            return flattenedCategories;
        }
        Set<String> extIds = new HashSet<>();
        for (JSONObject category : flattenedCategories) {
            collectPrivilegeExternalIdsDeep(category, extIds);
        }
        Map<String, Long> externalToFunction = loadExternalToFunctionMap(extIds, filterVersionType);
        return flattenedCategories.stream()
            .filter(category -> categoryHasBoundPrivilege(category, externalToFunction))
            .collect(Collectors.toList());
    }

    private static boolean categoryHasBoundPrivilege(JSONObject category, Map<String, Long> externalToFunction) {
        JSONArray children = category.getJSONArray(ConstantsSystem.ARCHITECTURE_TREE_JSON_CHILDREN);
        if (children == null || children.isEmpty() || externalToFunction == null || externalToFunction.isEmpty()) {
            return false;
        }
        for (int i = 0; i < children.size(); i++) {
            JSONObject privilege = children.getJSONObject(i);
            if (privilege == null) {
                continue;
            }
            String extId = architectureNodeIdString(privilege);
            if (extId != null && externalToFunction.containsKey(extId)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 企业分类 Tab 搜索：仅保留其下至少有一个技能（名称/描述）匹配的 category。
     */
    private List<JSONObject> filterFlattenedCategoriesBySkillSearch(List<JSONObject> flattenedCategories,
        String search, Integer filterVersionType) {
        String keyword = StringUtils.trimToNull(search);
        if (keyword == null || CollectionUtils.isEmpty(flattenedCategories)) {
            return flattenedCategories;
        }
        Set<String> extIds = new HashSet<>();
        for (JSONObject category : flattenedCategories) {
            collectPrivilegeExternalIdsDeep(category, extIds);
        }
        Map<String, Long> externalToFunction = loadExternalToFunctionMap(extIds, filterVersionType);
        List<Long> skillIds = externalToFunction.values().stream().filter(Objects::nonNull).distinct().toList();
        Map<Long, FunctionSimpleDetailVo> detailBySkillId = loadFunctionSimpleMap(skillIds);
        return flattenedCategories.stream()
            .filter(category -> categoryContainsMatchingSkill(category, keyword, externalToFunction, detailBySkillId))
            .collect(Collectors.toList());
    }

    private static boolean categoryContainsMatchingSkill(JSONObject category, String keyword,
        Map<String, Long> externalToFunction, Map<Long, FunctionSimpleDetailVo> detailBySkillId) {
        JSONArray children = category.getJSONArray(ConstantsSystem.ARCHITECTURE_TREE_JSON_CHILDREN);
        if (children == null || children.isEmpty()) {
            return false;
        }
        for (int i = 0; i < children.size(); i++) {
            JSONObject privilege = children.getJSONObject(i);
            if (privilege == null) {
                continue;
            }
            String extId = architectureNodeIdString(privilege);
            Long functionId = extId == null ? null : externalToFunction.get(extId);
            // 仅已发布本地技能参与分类搜索命中（下线/未绑定不撑起 Tab）
            if (functionId == null) {
                continue;
            }
            JSONObject probe = copyPrivilegeNodeShallow(privilege);
            probe.put(JSON_SKILL_ID, functionId);
            if (matchesEnterpriseItemSearch(probe, keyword, detailBySkillId)) {
                return true;
            }
        }
        return false;
    }

    private Map<String, Long> loadExternalToFunctionMap(Set<String> extIds, Integer filterVersionType) {
        if (CollectionUtils.isEmpty(extIds)) {
            return Collections.emptyMap();
        }
        Map<Long, FunctionExternalBindingActiveVo> bindingByFunctionId =
            functionExternalBindingService.loadActiveMapByExternalIdsFromCacheOrDb(extIds,
                ConstantsSystem.FUNCTION_EXTERNAL_BINDING_TYPE_UNISPHERE);
        Map<String, Long> externalToFunction = new HashMap<>();
        for (FunctionExternalBindingActiveVo wrap : bindingByFunctionId.values()) {
            FunctionExternalBinding row = wrap == null ? null : wrap.getBinding();
            if (row == null || row.getExternalId() == null || row.getFunctionId() == null) {
                continue;
            }
            // 仅已发布：用绑定联查已带的 state / version_type 内存过滤，不再二次查库
            if (!FunctionDetailStateEnum.PUBLISHED.matches(wrap.getState())) {
                log.info(
                    "[ai-brain-v2-enterprise] 企业树有绑定但技能非已发布，结果不可见 functionId={} externalId={} state={}",
                    row.getFunctionId(), row.getExternalId(), wrap.getState());
                continue;
            }
            if (!matchesFilterVersionType(wrap.getVersionType(), filterVersionType)) {
                continue;
            }
            externalToFunction.put(row.getExternalId(), row.getFunctionId());
        }
        return externalToFunction;
    }

    private static boolean matchesFilterVersionType(Integer actualVersionType, Integer filterVersionType) {
        return filterVersionType == null || Objects.equals(actualVersionType, filterVersionType);
    }

    private static List<JSONObject> buildEnterpriseSkillItems(List<JSONObject> flattenedCategories,
        Map<String, Long> externalToFunction) {
        List<JSONObject> items = new ArrayList<>();
        for (JSONObject category : flattenedCategories) {
            String categoryId = architectureNodeIdString(category);
            String categoryName = architectureCategoryDisplayName(category);
            JSONArray children = category.getJSONArray(ConstantsSystem.ARCHITECTURE_TREE_JSON_CHILDREN);
            if (children == null || children.isEmpty()) {
                continue;
            }
            for (int i = 0; i < children.size(); i++) {
                JSONObject privilege = children.getJSONObject(i);
                if (privilege == null) {
                    continue;
                }
                String extId = architectureNodeIdString(privilege);
                Long functionId = extId == null ? null : externalToFunction.get(extId);
                // 无已发布本地技能（未绑定或已下线）不进入列表；下线场景已在 loadExternalToFunctionMap 打日志
                if (functionId == null) {
                    continue;
                }
                JSONObject item = copyPrivilegeNodeShallow(privilege);
                item.put(JSON_SKILL_ID, functionId);
                item.put("category_id", categoryId);
                item.put("category_name", categoryName);
                item.put("subscribed", false);
                item.put("subscribeCount", 0);
                items.add(item);
            }
        }
        return items;
    }

    /**
     * 企业技能搜索：权限树节点名称/全称，或本地 {@code function_detail.name}/{@code description}；{@code search} 为空时不限制。
     */
    private List<JSONObject> filterEnterpriseItemsBySearch(List<JSONObject> items, String search) {
        String keyword = StringUtils.trimToNull(search);
        if (keyword == null || CollectionUtils.isEmpty(items)) {
            return items;
        }
        List<Long> skillIds = items.stream()
            .map(item -> item.getLong(JSON_SKILL_ID))
            .filter(Objects::nonNull)
            .distinct()
            .collect(Collectors.toList());
        Map<Long, FunctionSimpleDetailVo> detailBySkillId = loadFunctionSimpleMap(skillIds);
        return items.stream()
            .filter(item -> matchesEnterpriseItemSearch(item, keyword, detailBySkillId))
            .collect(Collectors.toList());
    }

    private static boolean matchesEnterpriseItemSearch(JSONObject item, String keyword,
        Map<Long, FunctionSimpleDetailVo> detailBySkillId) {
        if (item == null) {
            return false;
        }
        if (StringUtils.containsIgnoreCase(StringUtils.defaultString(item.getString("name")), keyword)) {
            return true;
        }
        String fullName = StringUtils.trimToNull(item.getString("full_name"));
        if (fullName != null && StringUtils.containsIgnoreCase(fullName, keyword)) {
            return true;
        }
        Long skillId = item.getLong(JSON_SKILL_ID);
        if (skillId == null || detailBySkillId == null) {
            return false;
        }
        FunctionSimpleDetailVo detail = detailBySkillId.get(skillId);
        if (detail == null) {
            return false;
        }
        if (StringUtils.containsIgnoreCase(StringUtils.defaultString(detail.getFunctionName()), keyword)) {
            return true;
        }
        return StringUtils.containsIgnoreCase(StringUtils.defaultString(detail.getFunctionDescription()), keyword);
    }

    /**
     * 按当前用户订阅态过滤企业技能项；无 {@code skillId} 视为未订阅。
     */
    private List<JSONObject> filterEnterpriseItemsBySubscribed(List<JSONObject> items, Boolean subscribedFilter,
        Long userId, Long enterpriseId, Long groupId) {
        if (CollectionUtils.isEmpty(items) || subscribedFilter == null) {
            return items;
        }
        List<Long> skillIds = items.stream()
            .map(item -> item.getLong(JSON_SKILL_ID))
            .filter(Objects::nonNull)
            .distinct()
            .collect(Collectors.toList());
        Map<Long, Boolean> subscribedMap = loadSubscribedMap(skillIds, userId, enterpriseId, groupId);
        return items.stream()
            .filter(item -> subscribedFilter.equals(isEnterpriseItemSubscribed(item, subscribedMap)))
            .collect(Collectors.toList());
    }

    private static boolean isEnterpriseItemSubscribed(JSONObject item, Map<Long, Boolean> subscribedMap) {
        Long skillId = item.getLong(JSON_SKILL_ID);
        if (skillId == null) {
            return false;
        }
        return Boolean.TRUE.equals(subscribedMap.get(skillId));
    }

    /**
     * 当前页批量补本地技能字段：与 {@code getMyFunctionOptions} 返回的 {@link FunctionSimpleDetailVo} 对齐。
     */
    private void enrichFunctionDetailOnEnterpriseItems(List<JSONObject> pageItems, Long userId) {
        if (CollectionUtils.isEmpty(pageItems)) {
            return;
        }
        List<Long> skillIds = pageItems.stream()
            .map(item -> item.getLong(JSON_SKILL_ID))
            .filter(Objects::nonNull)
            .distinct()
            .collect(Collectors.toList());
        if (skillIds.isEmpty()) {
            return;
        }
        Map<Long, FunctionSimpleDetailVo> detailBySkillId = loadFunctionSimpleMap(skillIds);
        if (detailBySkillId.isEmpty()) {
            return;
        }
        Map<Long, HomepageFunctionDetailVo> homepageByFunctionId =
            homepageFunctionService.getFunctionHomepageFunctionMap(skillIds);
        List<FunctionSimpleDetailVo> enrichTargets = new ArrayList<>();
        for (JSONObject item : pageItems) {
            Long skillId = item.getLong(JSON_SKILL_ID);
            if (skillId == null) {
                continue;
            }
            FunctionSimpleDetailVo detail = detailBySkillId.get(skillId);
            if (detail == null) {
                continue;
            }
            HomepageFunctionDetailVo homepage = homepageByFunctionId.get(skillId);
            if (homepage != null) {
                detail.setFunctionTypeName(homepage.getName());
                detail.setHomepageFunctionOrder(homepage.getOrder());
                detail.setHomepageFunctionUpdateTime(homepage.getUpdateTime());
            }
            enrichTargets.add(detail);
        }
        functionPortalCreateService.enrichPortalDeleteAllowed(enrichTargets, userId);
        for (JSONObject item : pageItems) {
            Long skillId = item.getLong(JSON_SKILL_ID);
            if (skillId == null) {
                continue;
            }
            FunctionSimpleDetailVo detail = detailBySkillId.get(skillId);
            if (detail != null) {
                mergeFunctionSimpleDetailIntoEnterpriseItem(item, detail);
            }
        }
    }

    private Map<Long, FunctionSimpleDetailVo> loadFunctionSimpleMap(List<Long> skillIds) {
        Map<Long, FunctionSimpleDetailVo> detailMap = new HashMap<>();
        for (List<Long> chunk : partitionSkillIds(skillIds)) {
            List<FunctionDetail> rows = functionDetailDao.selectBatchOfId(chunk);
            if (CollectionUtils.isEmpty(rows)) {
                continue;
            }
            for (FunctionDetail row : rows) {
                if (row != null && row.getId() != null) {
                    detailMap.put(row.getId(), toFunctionSimpleDetailVo(row));
                }
            }
        }
        return detailMap;
    }

    private static FunctionSimpleDetailVo toFunctionSimpleDetailVo(FunctionDetail detail) {
        if (detail == null) {
            return null;
        }
        FunctionSimpleDetailVo simple = new FunctionSimpleDetailVo();
        simple.setId(detail.getId());
        simple.setFunctionCode(detail.getCode());
        simple.setFunctionName(detail.getName());
        simple.setFunctionIcon(detail.getIcon());
        simple.setFunctionDescription(detail.getDescription());
        simple.setFunctionHumanId(detail.getHumanId());
        simple.setIsFarmFunction(detail.getIsFarmFunction());
        simple.setOwnerType(detail.getOwnerType());
        simple.setOwnerId(detail.getOwnerId());
        simple.setState(detail.getState());
        simple.setVersionType(detail.getVersionType());
        simple.setOrder(detail.getOrder());
        simple.setUpdateTime(detail.getUpdateTime());
        simple.setCreateBoId(detail.getCreateBoId());
        return simple;
    }

    private static void mergeFunctionSimpleDetailIntoEnterpriseItem(JSONObject item, FunctionSimpleDetailVo detail) {
        item.put("functionCode", detail.getFunctionCode());
        item.put("functionName", detail.getFunctionName());
        item.put("functionIcon", detail.getFunctionIcon());
        item.put("functionDescription", detail.getFunctionDescription());
        item.put("functionHumanId", detail.getFunctionHumanId());
        item.put("functionTypeName", detail.getFunctionTypeName());
        item.put("isFarmFunction", detail.getIsFarmFunction());
        item.put("ownerType", detail.getOwnerType());
        item.put("ownerId", detail.getOwnerId());
        item.put("state", detail.getState());
        item.put("versionType", detail.getVersionType());
        item.put("order", detail.getOrder());
        item.put("updateTime", detail.getUpdateTime());
        item.put("createBoId", detail.getCreateBoId());
        item.put("homepageFunctionOrder", detail.getHomepageFunctionOrder());
        item.put("homepageFunctionUpdateTime", detail.getHomepageFunctionUpdateTime());
        item.put("allowDelete", detail.getAllowDelete());
    }

    /**
     * 当前页批量补订阅态与订阅数：先分页再查库，每页最多一次 status 批量 + 一次 stat 批量（超 100 条分片）。
     */
    private void enrichSubscribeInfoOnEnterpriseItems(List<JSONObject> pageItems, Long userId, Long enterpriseId,
        Long groupId) {
        if (CollectionUtils.isEmpty(pageItems)) {
            return;
        }
        List<Long> skillIds = pageItems.stream()
            .map(item -> item.getLong(JSON_SKILL_ID))
            .filter(Objects::nonNull)
            .distinct()
            .collect(Collectors.toList());
        if (skillIds.isEmpty()) {
            return;
        }
        Map<Long, Boolean> subscribedMap = loadSubscribedMap(skillIds, userId, enterpriseId, groupId);
        Map<Long, Integer> subscribeCountMap = loadSubscribeCountMap(skillIds);
        for (JSONObject item : pageItems) {
            Long skillId = item.getLong(JSON_SKILL_ID);
            if (skillId == null) {
                continue;
            }
            item.put("subscribed", subscribedMap.getOrDefault(skillId, false));
            item.put("subscribeCount", subscribeCountMap.getOrDefault(skillId, 0));
        }
    }

    private Map<Long, Boolean> loadSubscribedMap(List<Long> skillIds, Long userId, Long enterpriseId, Long groupId) {
        if (userId == null || CollectionUtils.isEmpty(skillIds)) {
            return Collections.emptyMap();
        }
        Map<Long, Boolean> subscribedMap = new HashMap<>();
        for (List<Long> chunk : partitionSkillIds(skillIds)) {
            SkillSubscribeQueryParam queryParam = new SkillSubscribeQueryParam();
            queryParam.setSkillIds(chunk);
            queryParam.setEnterpriseId(enterpriseId);
            queryParam.setGroupId(groupId);
            List<SkillSubscribeStatusVo> statusList = skillSubscribeService.batchSubscribeStatus(userId, queryParam);
            if (CollectionUtils.isEmpty(statusList)) {
                continue;
            }
            for (SkillSubscribeStatusVo status : statusList) {
                if (status != null && status.getSkillId() != null) {
                    subscribedMap.put(status.getSkillId(), Boolean.TRUE.equals(status.getSubscribed()));
                }
            }
        }
        return subscribedMap;
    }

    private Map<Long, Integer> loadSubscribeCountMap(List<Long> skillIds) {
        if (CollectionUtils.isEmpty(skillIds)) {
            return Collections.emptyMap();
        }
        Map<Long, Integer> countMap = new HashMap<>();
        for (List<Long> chunk : partitionSkillIds(skillIds)) {
            List<SkillSubscribeCountVo> countList = skillSubscribeService.batchSubscribeCount(chunk);
            if (CollectionUtils.isEmpty(countList)) {
                continue;
            }
            for (SkillSubscribeCountVo countVo : countList) {
                if (countVo == null || countVo.getSkillId() == null) {
                    continue;
                }
                countMap.put(countVo.getSkillId(), defaultZero(countVo.getUserDedupCount()));
            }
        }
        return countMap;
    }

    private static List<List<Long>> partitionSkillIds(List<Long> skillIds) {
        int batchMax = ConstantsSystem.FUNCTION_SUBSCRIBE_BATCH_MAX_SIZE;
        List<List<Long>> partitions = new ArrayList<>();
        for (int i = 0; i < skillIds.size(); i += batchMax) {
            partitions.add(skillIds.subList(i, Math.min(i + batchMax, skillIds.size())));
        }
        return partitions;
    }

    private static int defaultZero(Integer value) {
        return value == null ? 0 : value;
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
            String childType = architectureNodeType(child);
            if (ConstantsSystem.ARCHITECTURE_TREE_NODE_TYPE_PRIVILEGE.equalsIgnoreCase(childType)) {
                sink.add(copyPrivilegeNodeShallow(child));
            } else if (ConstantsSystem.ARCHITECTURE_TREE_NODE_TYPE_CATEGORY.equalsIgnoreCase(childType)) {
                collectPrivilegeDescendantsExcludingNestedCategories(sink, child);
            }
        }
    }

    private static void collectPrivilegeExternalIdsDeep(JSONObject node, Set<String> out) {
        if (node == null || out == null) {
            return;
        }
        if (ConstantsSystem.ARCHITECTURE_TREE_NODE_TYPE_PRIVILEGE.equalsIgnoreCase(architectureNodeType(node))) {
            String id = architectureNodeIdString(node);
            if (StringUtils.isNotBlank(id)) {
                out.add(id);
            }
        }
        JSONArray children = node.getJSONArray(ConstantsSystem.ARCHITECTURE_TREE_JSON_CHILDREN);
        if (children == null || children.isEmpty()) {
            return;
        }
        for (int i = 0; i < children.size(); i++) {
            collectPrivilegeExternalIdsDeep(children.getJSONObject(i), out);
        }
    }

    private static JSONObject copyPrivilegeNodeShallow(JSONObject privilege) {
        JSONObject copy = JSONObject.parseObject(privilege.toJSONString());
        copy.put(ConstantsSystem.ARCHITECTURE_TREE_JSON_CHILDREN, new JSONArray());
        return copy;
    }

    private static String architectureNodeIdString(JSONObject node) {
        if (node == null) {
            return null;
        }
        Object id = node.get(ConstantsSystem.ARCHITECTURE_TREE_JSON_ID);
        return id == null ? null : String.valueOf(id);
    }

    private static String architectureNodeType(JSONObject node) {
        if (node == null) {
            return null;
        }
        String nt = node.getString(ConstantsSystem.ARCHITECTURE_TREE_JSON_NODE_TYPE);
        if (StringUtils.isNotBlank(nt)) {
            return nt.trim();
        }
        return StringUtils.trimToNull(node.getString(ConstantsSystem.ARCHITECTURE_TREE_JSON_NODE_TYPE_CAMEL));
    }

    private static String architectureCategoryDisplayName(JSONObject categoryNode) {
        if (categoryNode == null) {
            return "";
        }
        String fullName = StringUtils.trimToNull(categoryNode.getString("full_name"));
        if (fullName != null) {
            return fullName;
        }
        String name = StringUtils.trimToNull(categoryNode.getString("name"));
        if (name != null) {
            return name;
        }
        return StringUtils.defaultString(architectureNodeIdString(categoryNode));
    }

    private static JSONObject emptyPageResult() {
        JSONObject result = new JSONObject();
        result.put("total", 0);
        result.put("list", new ArrayList<>());
        return result;
    }

    private static int safeOffset(FunctionAIBrainParam param) {
        Integer off = param.getPageNum();
        return off == null || off < 0 ? 0 : off;
    }

    private static int safePageSize(FunctionAIBrainParam param) {
        Integer ps = param.getPageSize();
        return ps == null || ps <= 0 ? 10 : ps;
    }
}
