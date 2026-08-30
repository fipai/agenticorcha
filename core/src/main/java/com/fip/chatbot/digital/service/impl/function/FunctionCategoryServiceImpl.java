package com.nxin.chatbot.digital.service.impl.function;

import com.nxin.chatbot.common.constants.ConstantsSystem;
import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.constants.RedisExpireConstants;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.digital.dao.FunctionCategoryDao;
import com.nxin.chatbot.digital.dao.FunctionDetailDao;
import com.nxin.chatbot.digital.domain.function.FunctionCategory;
import com.nxin.chatbot.digital.domain.function.FunctionDetail;
import com.nxin.chatbot.digital.domain.param.FunctionDetailParam;
import com.nxin.chatbot.digital.enums.FunctionCategoryEnum;
import com.nxin.chatbot.digital.service.CacheManageService;
import com.nxin.chatbot.digital.service.function.FunctionCategoryService;
import com.nxin.chatbot.digital.service.function.HomepageFunctionService;
import com.nxin.chatbot.digital.vo.FunctionBriefWithBusinessTypeVo;
import com.nxin.chatbot.digital.vo.FunctionCategoryListAllVo;
import com.nxin.chatbot.digital.vo.FunctionCategoryListAllVo.BusinessTypeTreeNode;
import com.nxin.chatbot.digital.vo.FunctionIdBriefInfoVo;
import com.nxin.chatbot.digital.vo.HomepageFunctionDetailVo;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * @Description:
 * @Author: wenyongyuan
 * @Date: 2024/7/22
 **/
@Service
@Slf4j
public class FunctionCategoryServiceImpl implements FunctionCategoryService {

    @Resource
    private FunctionCategoryDao functionCategoryDao;
    @Resource
    private FunctionDetailDao functionDetailDao;
    @Resource
    private RedisCache redisCache;
    @Resource
    private CacheManageService cacheManageService;
    @Resource
    private HomepageFunctionService homepageFunctionService;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateCategory(FunctionDetailParam param, Long boId) {
        log.info("更新功能分类 param:[{}]", param);
        Long id = param.getId();
        if (null == id) {
            log.warn("功能id为空！");
            throw new RuntimeException("功能id为空！");
        }
        functionCategoryDao.deleteByFunctionId(id);
        List<String> categoryList = param.getCategoryList();
        if (CollectionUtils.isEmpty(categoryList)) {
            evictDigitalFunctionApiCacheByFunctionId(id);
            cacheManageService.deletePortalAIBrainSkillBriefByFunctionCategoryCache();
            return;
        }
        List<FunctionCategory> addList = new ArrayList<>();
        for (String s : categoryList) {
            FunctionCategoryEnum itemByCode = FunctionCategoryEnum.getItemByCode(s);
            if (null == itemByCode) {
                log.warn("通过code：[{}]查询的分类枚举为空", s);
                throw new RuntimeException("找不到分类");
            }
            FunctionCategory functionCategory = new FunctionCategory();
            functionCategory.setCategoryCode(s);
            functionCategory.setCategoryName(itemByCode.getName());
            functionCategory.setFunctionId(id);
            functionCategory.setCreateBy(boId);
            functionCategory.setUpdateBy(boId);
            addList.add(functionCategory);
        }
        for (FunctionCategory functionCategory : addList) {
            functionCategoryDao.insertSelective(functionCategory);
        }
        evictDigitalFunctionApiCacheByFunctionId(id);
        cacheManageService.deletePortalAIBrainSkillBriefByFunctionCategoryCache();
    }

    /** 技能分类变更会影响 {@code function:api} 缓存中的分类展示字段，按 functionId 反查 code 后失效关联数字人缓存 */
    private void evictDigitalFunctionApiCacheByFunctionId(Long functionId) {
        if (functionId == null) {
            return;
        }
        FunctionDetail detail = functionDetailDao.selectByPrimaryKey(functionId);
        if (detail == null || StringUtils.isBlank(detail.getCode())) {
            return;
        }
        cacheManageService.deleteHumanFunctionCache(detail.getCode().trim());
    }

    @Override
    public FunctionCategoryListAllVo listFunctionCategoryHomepageFunctionTreeWithCache(String categoryCode,
            Boolean isFarmFunction) {
        String code = StringUtils.trimToNull(categoryCode);
        if (code == null) {
            return new FunctionCategoryListAllVo();
        }
        // 与门户 isFarm 同义：场级 true 全量；非场 false/null 排除 is_farm_function=1（见 FunctionDetailRecord#isFarmFunction）
        boolean farmAudienceShowsAll = Boolean.TRUE.equals(isFarmFunction);
        Boolean isFarmFunctionForSql = farmAudienceShowsAll ? Boolean.TRUE : Boolean.FALSE;
        // 1. 读缓存（与场/非场视角分桶）
        String cacheKey = RedisConstants.getFunctionByCategoryCodeBusinessTypeTreeCacheKey(code, farmAudienceShowsAll);
        FunctionCategoryListAllVo cached = redisCache.getCacheObject(cacheKey);
        if (cached != null) {
            return cached;
        }
        // 2. 回源：按首页分类 homepage_function 分组为树（响应字段名仍为 businessType*）
        FunctionCategoryListAllVo out = loadFunctionCategoryHomepageFunctionTreeFromDb(code, isFarmFunctionForSql);
        redisCache.setCacheObject(cacheKey, out,
            RedisExpireConstants.FUNCTION_BY_CATEGORY_CODE_ID_CODE_NAME_CACHE_TTL_SECONDS, TimeUnit.SECONDS);
        return out;
    }

    private FunctionCategoryListAllVo loadFunctionCategoryHomepageFunctionTreeFromDb(String categoryCode,
            Boolean isFarmFunction) {
        FunctionCategoryListAllVo result = new FunctionCategoryListAllVo();
        List<FunctionIdBriefInfoVo> briefRows =
            functionDetailDao.selectIdCodeNameByCategoryCode(categoryCode, List.of(1), isFarmFunction,
                ConstantsSystem.FUNCTION_LIST_BY_CATEGORY_CODE_MAX_ROWS);
        if (CollectionUtils.isEmpty(briefRows)) {
            return result;
        }
        List<FunctionBriefWithBusinessTypeVo> rows =
            briefRows.stream().map(FunctionBriefWithBusinessTypeVo::fromIdBrief).toList();
        Map<Long, HomepageFunctionDetailVo> hfByFunctionId =
            homepageFunctionService.getFunctionHomepageFunctionMap(
                rows.stream().map(FunctionBriefWithBusinessTypeVo::getId).toList());
        for (FunctionBriefWithBusinessTypeVo row : rows) {
            applyHomepageBindingToRow(row, hfByFunctionId.get(row.getId()));
        }
        List<BusinessTypeTreeNode> tree = buildHomepageFunctionTreeNodes(groupFunctionsByHomepageCode(rows));
        tree.sort(FunctionCategoryServiceImpl::compareHomepageTreeNodes);
        clearTypeDictSortOnTree(tree);
        result.setTree(tree);
        return result;
    }

    /**
     * 将 {@link HomepageFunctionService#getFunctionHomepageFunctionMap} 的一行绑定到 function 行（仍写入 businessType* 字段）。
     */
    private static void applyHomepageBindingToRow(FunctionBriefWithBusinessTypeVo row, HomepageFunctionDetailVo hf) {
        if (hf == null) {
            markRowWithoutHomepageGroup(row);
            return;
        }
        String hpCode = StringUtils.trimToNull(hf.getCode());
        if (hpCode == null) {
            markRowWithoutHomepageGroup(row);
            return;
        }
        row.setBusinessTypeCode(hpCode);
        String hpName = StringUtils.trimToNull(hf.getName());
        row.setBusinessTypeName(hpName != null ? hpName : hpCode);
        Integer ord = hf.getOrder();
        row.setTypeDictSort(ord != null ? ord : Integer.MAX_VALUE - 1);
    }

    private static void markRowWithoutHomepageGroup(FunctionBriefWithBusinessTypeVo row) {
        row.setBusinessTypeCode(null);
        row.setBusinessTypeName(null);
        row.setTypeDictSort(Integer.MAX_VALUE);
    }

    private static Map<String, HomepageFunctionGroup> groupFunctionsByHomepageCode(
            List<FunctionBriefWithBusinessTypeVo> rows) {
        Map<String, HomepageFunctionGroup> groups = new LinkedHashMap<>();
        for (FunctionBriefWithBusinessTypeVo row : rows) {
            String raw = StringUtils.trimToNull(row.getBusinessTypeCode());
            String groupKey = raw == null ? ConstantsSystem.PORTAL_FUNCTION_BUSINESS_TYPE_UNCATEGORIZED_NODE_CODE : raw;
            groups.computeIfAbsent(groupKey, k -> new HomepageFunctionGroup()).add(row, groupKey);
        }
        return groups;
    }

    private static List<BusinessTypeTreeNode> buildHomepageFunctionTreeNodes(
            Map<String, HomepageFunctionGroup> groups) {
        List<BusinessTypeTreeNode> tree = new ArrayList<>(groups.size());
        for (Map.Entry<String, HomepageFunctionGroup> e : groups.entrySet()) {
            tree.add(e.getValue().toTreeNode(e.getKey()));
        }
        return tree;
    }

    private static int compareHomepageTreeNodes(BusinessTypeTreeNode a, BusinessTypeTreeNode b) {
        int sa = a.getDictSort() == null ? Integer.MAX_VALUE : a.getDictSort();
        int sb = b.getDictSort() == null ? Integer.MAX_VALUE : b.getDictSort();
        int c = Integer.compare(sa, sb);
        if (c != 0) {
            return c;
        }
        return StringUtils.defaultString(a.getBusinessTypeCode())
            .compareTo(StringUtils.defaultString(b.getBusinessTypeCode()));
    }

    private static void clearTypeDictSortOnTree(List<BusinessTypeTreeNode> tree) {
        for (BusinessTypeTreeNode n : tree) {
            for (FunctionBriefWithBusinessTypeVo f : n.getFunctions()) {
                f.setTypeDictSort(null);
            }
        }
    }

    /**
     * 同一首页分类 code 下一组 function 及树节点展示名（避免主流程里维护多份 Map）。
     */
    private static final class HomepageFunctionGroup {
        private final List<FunctionBriefWithBusinessTypeVo> functions = new ArrayList<>();
        private Integer dictSort;
        private String nodeDisplayName;

        void add(FunctionBriefWithBusinessTypeVo row, String groupKey) {
            functions.add(row);
            if (dictSort == null) {
                dictSort = row.getTypeDictSort();
            }
            if (nodeDisplayName == null
                && !ConstantsSystem.PORTAL_FUNCTION_BUSINESS_TYPE_UNCATEGORIZED_NODE_CODE.equals(groupKey)) {
                String nm = StringUtils.trimToNull(row.getBusinessTypeName());
                nodeDisplayName = nm != null ? nm : groupKey;
            }
        }

        BusinessTypeTreeNode toTreeNode(String groupKey) {
            BusinessTypeTreeNode node = new BusinessTypeTreeNode();
            if (ConstantsSystem.PORTAL_FUNCTION_BUSINESS_TYPE_UNCATEGORIZED_NODE_CODE.equals(groupKey)) {
                node.setBusinessTypeCode(ConstantsSystem.PORTAL_FUNCTION_BUSINESS_TYPE_UNCATEGORIZED_NODE_CODE);
                node.setBusinessTypeName(ConstantsSystem.PORTAL_FUNCTION_BUSINESS_TYPE_UNCATEGORIZED_NODE_NAME);
            } else {
                node.setBusinessTypeCode(groupKey);
                node.setBusinessTypeName(nodeDisplayName != null ? nodeDisplayName : groupKey);
            }
            node.setDictSort(dictSort);
            node.setFunctions(functions);
            return node;
        }
    }
}
