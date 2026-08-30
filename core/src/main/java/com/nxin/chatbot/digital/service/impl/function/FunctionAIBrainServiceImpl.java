package com.nxin.chatbot.digital.service.impl.function;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.ctrip.framework.apollo.ConfigService;
import com.nxin.chatbot.common.client.ArchitecturePrivilegesClient;
import com.nxin.chatbot.common.config.ArchitecturePrivilegesConfigAccessor;
import com.nxin.chatbot.common.constants.ConstantsSystem;
import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.constants.RedisExpireConstants;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.common.redis.RedisLock;
import com.nxin.chatbot.common.redis.RedisService;
import com.nxin.chatbot.common.utils.ArchitectureEnterpriseTreeUtils;
import com.nxin.chatbot.digital.dao.*;
import com.nxin.chatbot.digital.domain.function.FunctionAIBrainParam;
import com.nxin.chatbot.digital.domain.function.FunctionExternalBinding;
import com.nxin.chatbot.digital.domain.param.FunctionPropertyParam;
import com.nxin.chatbot.digital.dto.FunctionDetailRecord;
import com.nxin.chatbot.digital.enums.DatasetFetchModeEnum;
import com.nxin.chatbot.digital.enums.FunctionCategoryEnum;
import com.nxin.chatbot.digital.enums.FunctionDetailStateEnum;
import com.nxin.chatbot.digital.service.DigitalFunctionService;
import com.nxin.chatbot.digital.service.architecture.ArchitecturePrivilegesService;
import com.nxin.chatbot.digital.service.function.FunctionAIBrainService;
import com.nxin.chatbot.digital.service.function.FunctionDetailService;
import com.nxin.chatbot.digital.service.function.ProcessDescCallbackService;
import com.nxin.chatbot.digital.service.function.FunctionExternalBindingService;
import com.nxin.chatbot.digital.service.function.FunctionPortalCreateService;
import com.nxin.chatbot.digital.service.function.HomepageFunctionService;
import com.nxin.chatbot.digital.service.function.SkillSubscribeService;
import com.nxin.chatbot.digital.vo.AIBrainPortalFunctionDetailVo;
import com.nxin.chatbot.digital.vo.DigitalFunctionVo;
import com.nxin.chatbot.digital.vo.FunctionBriefWithBusinessTypeVo;
import com.nxin.chatbot.digital.vo.FunctionCategoryListAllVo;
import com.nxin.chatbot.digital.vo.FunctionCategoryListAllVo.BusinessTypeTreeNode;
import com.nxin.chatbot.digital.vo.FunctionDetailVo;
import com.nxin.chatbot.digital.vo.FunctionIdBriefInfoVo;
import com.nxin.chatbot.digital.vo.FunctionExternalBindingActiveVo;
import com.nxin.chatbot.digital.vo.FunctionSimpleDetailVo;
import com.nxin.chatbot.digital.vo.HomeFunctionOptionGroupVo;
import com.nxin.chatbot.digital.vo.HomepageFunctionDetailVo;
import com.nxin.chatbot.system.domain.SysDictData;
import com.nxin.common.utils.CommonUtils;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * @Description: ai 大脑
 * @Author: wenyongyuan
 * @Date: 2025/11/10
 **/
@Service
@Slf4j
public class FunctionAIBrainServiceImpl implements FunctionAIBrainService {


    /**
     * 全量拉取时的分页起始索引（与 {@link FunctionDetailRecord#startIndex()} 一致）
     */
    private static final int AI_BRAIN_FULL_QUERY_START_INDEX = 0;
    /**
     * 全量拉取时的最大条数（内存或后续过滤前上限）
     */
    private static final int AI_BRAIN_FULL_QUERY_PAGE_SIZE = 10000;

    /**
     * 「全量推荐技能」接口单次查询上限（与分类全量列表同量级，防止异常数据撑爆内存）
     */
    private static final int RECOMMENDED_SKILL_BRIEF_MAX_ROWS = 10000;
    /**
     * 查询包含的状态：功能、技能（与 function_detail 等业务状态约定一致）
     */
    private static final List<Integer> AI_BRAIN_DETAIL_STATE_LIST = List.of(1, 2);
    /**
     * 已发布的状态列表
     */
    private static final List<Integer> AI_BRAIN_PUBLISH_STATE_LIST = List.of(1);
    /**
     * 门户已授权技能列表：{@code function_detail.order} 升序（null 在后），{@code updateTime} 降序（新的在前，null 在后）。
     */
    private static final Comparator<FunctionDetailVo> MY_AUTHORIZED_AI_BRAIN_SORT =
        Comparator.comparing(FunctionDetailVo::getOrder, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(FunctionDetailVo::getUpdateTime, Comparator.nullsLast(Comparator.reverseOrder()));

    /**
     * 权限树剪枝结果：树 + 允许展示的 function_id 集合，供外层复用。
     */
    private record PrunedPermissionTree(List<JSONObject> tree, Set<Long> allowedFunctionIds) {}

    private static final String SKILL_CFG_BUSINESS_DOMAIN_RELS = "businessDomainRels";
    private static final String SKILL_CFG_FUNCTION_CATEGORY_RELS = "functionCategoryRels";

    /**
     * 权限树绑定解析结果：外部 id 映射、图标、英文名（options-tree 叶子 {@code code}）及候选 function_id。
     */
    private record ArchitectureTreeBindingContext(Map<String, Long> externalToFunction,
        Map<Long, String> functionIdToIcon, Map<Long, String> functionIdToEnglishName, Set<Long> candidateFunctionIds) {}

    @Resource
    private FunctionDetailDao functionDetailDao;

    @Resource
    private FunctionDetailService functionDetailService;

    @Resource
    private ProcessDescCallbackService asyncProcessDescService;

    @Resource
    private RedisCache redisCache;
    @Resource
    private RedisService redisService;

    @Resource
    private HomepageFunctionService homepageFunctionService;
    @Resource
    private ArchitecturePrivilegesService architecturePrivilegesService;
    @Resource
    private FunctionExternalBindingService functionExternalBindingService;
    @Resource
    private DigitalFunctionService digitalFunctionService;
    @Resource
    private FunctionPortalCreateService functionPortalCreateService;
    @Resource
    private ArchitecturePrivilegesClient architecturePrivilegesClient;
    @Resource
    private ArchitecturePrivilegesConfigAccessor architecturePrivilegesConfigAccessor;
    @Resource
    private SkillSubscribeService skillSubscribeService;

    /**
     * Apollo {@code env=dev} 且 {@code ai.brain.home.options-tree.use-local-ai-brain-skills=true} 时，
     * {@link #getHomeFunctionOptionsTree} 跳过权限中心，直接按 AI 大脑技能 + 首页功能分类组树。
     */
    @Value("${env:dev}")
    private String env;

    @Value("${ai.brain.home.options-tree.use-local-ai-brain-skills:false}")
    private boolean homeOptionsTreeUseLocalAIBrainSkills;

    /**
     * Apollo {@code ai.brain.use-enterprise-skill=true} 时，
     * {@link #getHomeFunctionOptionsTree} 改从企业功能树拉取并按订阅态剪枝（须 {@code enterpriseId}）。
     */
    @Value("${ai.brain.use-enterprise-skill:false}")
    private boolean useEnterpriseSkill;

    /**
     * 与 {@link #useEnterpriseSkill} 联用：用户无任何有效订阅时，按权限中心技能列表批量首订（高频接口走 Redis 短路 + 分布式锁）。
     */
    @Value("${ai.brain.use-enterprise-skill.auto-subscribe-from-permission:false}")
    private boolean useEnterpriseSkillAutoSubscribeFromPermission;

    private static final String SKILL_SUBSCRIBE_SEED_DONE_CACHE_VALUE = "1";

    private boolean useLocalAIBrainSkills() {
        return "dev".equals(env) && homeOptionsTreeUseLocalAIBrainSkills;
    }

    private boolean useEnterpriseFunctionsTree() {
        return useEnterpriseSkill;
    }


    @Override
    public List<SysDictData> selectAIBrainAllTypeList(FunctionAIBrainParam param) {
        String keyword = resolveSkillNameOrDescriptionSearch(param);
        if (keyword != null) {
            return selectAIBrainAllTypeListBySkillSearch(keyword);
        }
        // 首页功能分类中 type=AI 大脑的条目 → 前端下拉字典
        List<HomepageFunctionDetailVo> homepageFunctions = homepageFunctionService.selectHomepageCategoryListByType(
            Collections.singletonList(FunctionCategoryEnum.AI_BRAIN.getCode()));
        if (CollectionUtils.isEmpty(homepageFunctions)) {
            return new ArrayList<>();
        }
        return homepageFunctions.stream().map(item -> {
            SysDictData data = new SysDictData();
            data.setDictValue(item.getCode());
            data.setDictLabel(item.getName());
            data.setDictCode(item.getId());
            return data;
        }).collect(Collectors.toList());
    }

    /**
     * 按技能名称/描述过滤首页分类 Tab：仅保留至少有一条已发布 AI 大脑技能匹配的 Tab。
     */
    private List<SysDictData> selectAIBrainAllTypeListBySkillSearch(String keyword) {
        FunctionAIBrainParam queryParam = new FunctionAIBrainParam();
        queryParam.setKeywords(keyword);
        FunctionDetailRecord record = buildAIBrainHomepageQueryRecord(
            queryParam, AI_BRAIN_FULL_QUERY_START_INDEX, AI_BRAIN_FULL_QUERY_PAGE_SIZE,
            AI_BRAIN_PUBLISH_STATE_LIST, null);
        List<FunctionDetailVo> rows = functionDetailDao.selectVoPageListByCategoryAndHomepage(record);
        if (CollectionUtils.isEmpty(rows)) {
            return new ArrayList<>();
        }
        List<Long> functionIds = rows.stream()
            .map(FunctionDetailVo::getId)
            .filter(Objects::nonNull)
            .distinct()
            .toList();
        List<HomepageFunctionDetailVo> homepageFunctions =
            homepageFunctionService.getFunctionHomepageFunctionList(functionIds);
        if (CollectionUtils.isEmpty(homepageFunctions)) {
            return new ArrayList<>();
        }
        return homepageFunctions.stream().map(item -> {
            SysDictData data = new SysDictData();
            data.setDictValue(item.getCode());
            data.setDictLabel(item.getName());
            data.setDictCode(item.getId());
            return data;
        }).collect(Collectors.toList());
    }

    private static String resolveSkillNameOrDescriptionSearch(FunctionAIBrainParam param) {
        if (param == null) {
            return null;
        }
        String search = StringUtils.trimToNull(param.getSearch());
        if (search != null) {
            return search;
        }
        String keywords = StringUtils.trimToNull(param.getKeywords());
        if (keywords != null) {
            return keywords;
        }
        return StringUtils.trimToNull(param.getName());
    }

    @Override
    public JSONObject getFunctionPageInfoByHomepageCategory(FunctionAIBrainParam param) {
        JSONObject resultObj = new JSONObject();
        resultObj.put("total", 0);
        resultObj.put("list", new ArrayList<>());
        if (param == null) {
            return resultObj;
        }
        // 1. 按 AI 大脑 + 首页分类等条件构造查询
        FunctionDetailRecord functionDetailRecord =
            buildAIBrainHomepageQueryRecord(param, param.getPageNum(), param.getPageSize(),
                AI_BRAIN_DETAIL_STATE_LIST, null);
        // 2. 总数（与列表 SQL 条件一致）
        int total = functionDetailDao.selectVoCountByCategoryAndHomepage(functionDetailRecord);
        if (total <= 0) {
            return resultObj;
        }
        resultObj.put("total", total);
        // 3. 分页列表（未鉴权，门户技能广场）
        List<FunctionDetailVo> functionDetailVos =
                functionDetailDao.selectVoPageListByCategoryAndHomepage(functionDetailRecord);
        if (CollectionUtils.isEmpty(functionDetailVos)) {
            return resultObj;
        }
        resultObj.put("list", functionDetailVos);
        return resultObj;
    }

    @Override
    public JSONObject getMyFunctionPageInfoByHomepageCategory(FunctionAIBrainParam param, Long userId) {
        JSONObject resultObj = new JSONObject();
        resultObj.put("total", 0);
        resultObj.put("list", new ArrayList<>());
        if (param == null) {
            return resultObj;
        }
        // 1. AI 大脑/首页 SQL 候选 ∩ 当前用户已开通技能（+ 可选数字人绑定）
        List<FunctionDetailVo> filtered = listMyAuthorizedAIBrainFunctionDetails(param, userId);
        resultObj.put("total", filtered.size());
        // 2. 内存分页（先全量过滤再切片）
        resultObj.put("list", CommonUtils.paginate(filtered, param));
        return resultObj;
    }

    @Override
    public List<FunctionDetailVo> listSkillBriefsByFunctionCategory(FunctionAIBrainParam param) {
        if (param == null) {
            return new ArrayList<>();
        }
        String categoryCode = StringUtils.trimToNull(param.getFunctionCategory());
        if (categoryCode == null) {
            return new ArrayList<>();
        }
        boolean searchMode = StringUtils.isNotBlank(param.getName()) || StringUtils.isNotBlank(param.getKeywords());
        boolean farmAudienceShowsAll = Boolean.TRUE.equals(param.getIsFarm());
        // 非搜索：走分类维度的短 TTL 缓存（场/非场分桶，与 SQL 口径一致）
        if (!searchMode) {
            String cacheKey = skillBriefListCacheKeyByFunctionCategoryCode(categoryCode, farmAudienceShowsAll);
            List<FunctionDetailVo> cached = redisCache.getCacheObject(cacheKey);
            if (cached != null) {
                return new ArrayList<>(cached);
            }
        }
        // 按分类从库加载简报列表
        List<FunctionDetailVo> out = loadSkillBriefsByFunctionCategoryFromDb(param, categoryCode, searchMode);
        if (!searchMode) {
            String cacheKey = skillBriefListCacheKeyByFunctionCategoryCode(categoryCode, farmAudienceShowsAll);
            redisCache.setCacheObject(cacheKey, out, RedisExpireConstants.PORTAL_AI_BRAIN_SKILL_BRIEF_CACHE_TTL_SECONDS,
                TimeUnit.SECONDS);
        }
        return out;
    }

    /**
     * 按技能分类从库加载简报列表（不走 Redis）；{@code categoryCode} 为已 trim 的非空分类编码。
     */
    private List<FunctionDetailVo> loadSkillBriefsByFunctionCategoryFromDb(FunctionAIBrainParam param,
        String categoryCode, boolean searchMode) {
        String nameLike = searchMode ? StringUtils.trimToNull(param.getName()) : null;
        String keywordsLike = searchMode ? StringUtils.trimToNull(param.getKeywords()) : null;
        // 按 function_category.category_code 拉简报（state 仅技能等，见 record）
        FunctionDetailRecord record = buildFunctionCategoryQueryRecord(categoryCode, AI_BRAIN_FULL_QUERY_START_INDEX,
            AI_BRAIN_FULL_QUERY_PAGE_SIZE, nameLike, keywordsLike, portalIsFarmFunctionForRecord(param.getIsFarm()));
        List<FunctionDetailVo> rows = functionDetailDao.selectVoPageListByCategoryAndHomepage(record);
        return CollectionUtils.isEmpty(rows) ? new ArrayList<>() : new ArrayList<>(rows);
    }

    @Override
    public List<FunctionDetailVo> listArchitectureSkillBriefsByFunctionCategory(FunctionAIBrainParam param, Long userId,
        Integer filterVersionType) {
        if (param == null || userId == null) {
            return new ArrayList<>();
        }
        if (param.getGroupId() == null) {
            return new ArrayList<>();
        }
        String categoryCode = StringUtils.trimToNull(param.getFunctionCategory());
        if (categoryCode == null) {
            return new ArrayList<>();
        }
        List<FunctionDetailVo> merged;
        if (useEnterpriseFunctionsTree()) {
            if (param.getEnterpriseId() == null) {
                return new ArrayList<>();
            }
            // 1. 企业模式：functionCategory 仅接口开关；企业树候选，不查分类、不校验订阅
            List<FunctionDetailVo> mainRows =
                listEnterpriseArchitectureSkillBriefs(param, userId, filterVersionType);
            // 2. 前置用户自建技能（置顶，不按 functionCategory 过滤）
            merged = mergeArchitectureListWithMyCreatedSkillsOnTop(mainRows, param, userId, filterVersionType);
        } else {
            boolean searchMode = StringUtils.isNotBlank(param.getName()) || StringUtils.isNotBlank(param.getKeywords());
            List<FunctionDetailVo> functionDetailVos = loadSkillBriefsByFunctionCategoryFromDb(param, categoryCode, searchMode);
            // 1. 场/非场由 load 内 SQL 处理，此处做权限（+ 可选数字人绑定）过滤
            List<FunctionDetailVo> mainRows = filterToMyAuthorizedFunctionIds(functionDetailVos, param, userId);
            mainRows = retainFunctionDetailVosByVersionType(mainRows, filterVersionType);
            // 2. 前置用户自建技能（置顶，不按 functionCategory 过滤）
            merged = mergeArchitectureListWithMyCreatedSkillsOnTop(mainRows, param, userId, filterVersionType);
        }
        // 3）出口闸门：仅已发布（与 options-tree / general_skills_info 同源，防分类 SQL 或缓存口径漂移）
        return retainPublishedFunctionDetailVos(merged);
    }

    /**
     * 企业模式 architecture/list/by-function-category：企业功能树候选，不查 functionCategory、不校验订阅。
     * <p>回滚时可改回 {@link #filterToSubscribedArchitectureListByFunctionCategory} 旧逻辑。</p>
     */
    private List<FunctionDetailVo> listEnterpriseArchitectureSkillBriefs(FunctionAIBrainParam param, Long userId,
        Integer filterVersionType) {
        String logContext = "listEnterpriseArchitectureSkillBriefs";
        Set<Long> rawCandidateIds = loadEnterpriseTreeCandidateFunctionIds(param);
        restrictToBoundDigitalHumanFunctionsIfRequested(rawCandidateIds, param, userId, logContext);
        if (CollectionUtils.isEmpty(rawCandidateIds)) {
            return new ArrayList<>();
        }
        // 1. 分批加载简报（经 FunctionDetailService，便于后续统一缓存）
        List<FunctionDetailVo> rows = functionDetailService.selectVoListByIds(new ArrayList<>(rawCandidateIds));
        if (CollectionUtils.isEmpty(rows)) {
            return new ArrayList<>();
        }
        // 2. 已发布 + 可选 version_type + 可选名称/关键词
        String nameLike = StringUtils.trimToNull(param.getName());
        String keywordsLike = StringUtils.trimToNull(param.getKeywords());
        return rows.stream()
            .filter(vo -> vo.getId() != null && rawCandidateIds.contains(vo.getId()))
            .filter(vo -> FunctionDetailStateEnum.PUBLISHED.matches(vo.getState()))
            .filter(vo -> matchesFilterVersionType(vo.getVersionType(), filterVersionType))
            .filter(vo -> matchesPortalSkillBriefSearch(vo, nameLike, keywordsLike))
            .sorted(MY_AUTHORIZED_AI_BRAIN_SORT)
            .collect(Collectors.toList());
    }

    private static List<FunctionDetailVo> retainFunctionDetailVosByVersionType(List<FunctionDetailVo> rows,
        Integer filterVersionType) {
        if (filterVersionType == null) {
            return rows == null ? new ArrayList<>() : new ArrayList<>(rows);
        }
        if (CollectionUtils.isEmpty(rows)) {
            return new ArrayList<>();
        }
        return rows.stream()
            .filter(vo -> vo != null && Objects.equals(vo.getVersionType(), filterVersionType))
            .collect(Collectors.toList());
    }

    private static boolean matchesFilterVersionType(Integer actualVersionType, Integer filterVersionType) {
        return filterVersionType == null || Objects.equals(actualVersionType, filterVersionType);
    }

    private static boolean matchesPortalSkillBriefSearch(FunctionDetailVo vo, String nameLike, String keywordsLike) {
        if (nameLike != null) {
            String name = vo.getName();
            if (name == null || !StringUtils.containsIgnoreCase(name, nameLike)) {
                return false;
            }
        }
        if (keywordsLike != null) {
            String name = vo.getName();
            String desc = vo.getDescription();
            boolean hit = (name != null && StringUtils.containsIgnoreCase(name, keywordsLike))
                || (desc != null && StringUtils.containsIgnoreCase(desc, keywordsLike));
            if (!hit) {
                return false;
            }
        }
        return true;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public FunctionCategoryListAllVo listAuthorizedCategoryHomepageFunctionTreeWithCache(FunctionAIBrainParam param,
        Long userId) {
        if (param == null || userId == null || param.getGroupId() == null) {
            return new FunctionCategoryListAllVo();
        }
        String categoryCode = StringUtils.trimToNull(param.getFunctionCategory());
        if (categoryCode == null) {
            return new FunctionCategoryListAllVo();
        }
        boolean isFarm = Boolean.TRUE.equals(param.getIsFarm());
        return loadAuthorizedCategoryHomepageFunctionTreeFromDb(param, userId, categoryCode, isFarm);
    }

    /**
     * 组装授权分类树，缓存策略见 {@link #listAuthorizedCategoryHomepageFunctionTreeWithCache(FunctionAIBrainParam, Long)}。
     *
     * @param isFarm SQL 与缓存分桶共用：{@code true} 场级全量；{@code false} 非场剔场级
     */
    private FunctionCategoryListAllVo loadAuthorizedCategoryHomepageFunctionTreeFromDb(FunctionAIBrainParam param,
        Long userId, String categoryCode, boolean isFarm) {
        // 1. 技能分类 dimension：读缓存或回源 SQL，得到当前 categoryCode 下 function id/code/name
        Boolean isFarmFunctionForSql = isFarm ? Boolean.TRUE : Boolean.FALSE;
        List<FunctionIdBriefInfoVo> briefRows =
            loadCategoryFunctionBriefsWithCache(categoryCode, isFarmFunctionForSql, isFarm);
        Map<Long, FunctionIdBriefInfoVo> briefById = CollectionUtils.isEmpty(briefRows)
            ? Map.of()
            : briefRows.stream()
                .filter(row -> row.getId() != null)
                .collect(Collectors.toMap(FunctionIdBriefInfoVo::getId, row -> row, (a, b) -> a, LinkedHashMap::new));
        Set<Long> categoryFunctionIds = briefById.keySet();
        // 2. 权限中心树：不缓存，与 options-tree 同源剪枝
        List<JSONObject> prunedRoots;
        Set<Long> allowedFunctionIds;
        if (useLocalAIBrainSkills()) {
            prunedRoots = buildHomeFunctionOptionsTreeFromLocalAIBrainSkills(param, userId, null);
            allowedFunctionIds = collectSkillIdsFromOptionsTree(prunedRoots);
        } else {
            PrunedPermissionTree prunedResult = buildPrunedPermissionArchitectureTree(param, userId);
            prunedRoots = prunedResult.tree();
            allowedFunctionIds = prunedResult.allowedFunctionIds();
        }
        // 3. 权限分类节点转 list-all 字段，并与 categoryFunctionIds 求交（空分类不输出）
        FunctionCategoryListAllVo result = new FunctionCategoryListAllVo();
        result.setTree(convertArchitectureOptionsTreeToListAllTree(prunedRoots, categoryFunctionIds, briefById));
        // 4. 前置「我的」：复用权限树中已算好的 allowedFunctionIds，不再重复调用权限服务
        Set<Long> excludeForMy = buildExcludeFunctionIdsForMyCategory(allowedFunctionIds, prunedRoots);
        prependMyCreatedCategoryToListAllTree(result, param, userId, excludeForMy, categoryFunctionIds,
            isFarm);
        return result;
    }

    /**
     * 按 {@code function_category.category_code} 缓存 function 精简行（id/code/name），与 list-all 分类维度共用 key 前缀。
     */
    private List<FunctionIdBriefInfoVo> loadCategoryFunctionBriefsWithCache(String categoryCode, Boolean isFarmFunction,
        boolean farmAudienceShowsAll) {
        String cacheKey =
            RedisConstants.getFunctionByCategoryCodeIdCodeNameCacheKey(categoryCode, farmAudienceShowsAll);
        List<FunctionIdBriefInfoVo> cached = redisCache.getCacheObject(cacheKey);
        if (cached != null) {
            return new ArrayList<>(cached);
        }
        // 缓存未命中：按分类编码查库（state=已发布，可选剔场级）
        List<FunctionIdBriefInfoVo> rows =
            functionDetailDao.selectIdCodeNameByCategoryCode(categoryCode, AI_BRAIN_PUBLISH_STATE_LIST, isFarmFunction,
                ConstantsSystem.FUNCTION_LIST_BY_CATEGORY_CODE_MAX_ROWS);
        List<FunctionIdBriefInfoVo> out = CollectionUtils.isEmpty(rows) ? new ArrayList<>() : new ArrayList<>(rows);
        redisCache.setCacheObject(cacheKey, out,
            RedisExpireConstants.FUNCTION_BY_CATEGORY_CODE_ID_CODE_NAME_CACHE_TTL_SECONDS, TimeUnit.SECONDS);
        return out;
    }

    /**
     * 将自建已发布技能前置为 list-all 形态的「我的」节点；无数据或均不在当前技能分类时不插入。
     */
    private void prependMyCreatedCategoryToListAllTree(FunctionCategoryListAllVo result, FunctionAIBrainParam param,
        Long userId, Set<Long> excludeFunctionIds, Set<Long> categoryFunctionIds, boolean farmAudienceShowsAll) {
        if (userId == null || CollectionUtils.isEmpty(categoryFunctionIds)) {
            return;
        }
        List<FunctionSimpleDetailVo> myFunctions =
            listMyCreatedPublishedForOptionsTree(param, userId, excludeFunctionIds, farmAudienceShowsAll);
        if (CollectionUtils.isEmpty(myFunctions)) {
            return;
        }
        // 仅保留属于当前技能分类 function_category 的自建项
        List<FunctionBriefWithBusinessTypeVo> myBriefs = new ArrayList<>();
        for (FunctionSimpleDetailVo skill : myFunctions) {
            if (skill.getId() == null || !categoryFunctionIds.contains(skill.getId())) {
                continue;
            }
            FunctionBriefWithBusinessTypeVo brief = new FunctionBriefWithBusinessTypeVo();
            brief.setId(skill.getId());
            brief.setCode(skill.getFunctionCode());
            brief.setName(skill.getFunctionName());
            myBriefs.add(brief);
        }
        if (CollectionUtils.isEmpty(myBriefs)) {
            return;
        }
        // 与 options-tree「我的」分类 code 对齐，插到 tree 最前
        BusinessTypeTreeNode myNode = new BusinessTypeTreeNode();
        myNode.setBusinessTypeCode(ConstantsSystem.PORTAL_FUNCTION_MY_CREATED_NODE_CODE);
        myNode.setBusinessTypeName(ConstantsSystem.PORTAL_FUNCTION_MY_CREATED_NODE_NAME);
        myNode.setDictSort(0);
        myNode.setFunctions(myBriefs);
        result.getTree().addFirst(myNode);
    }

    @Override
    public List<FunctionDetailVo> listRecommendedSkillBriefs() {
        String cacheKey = RedisConstants.PORTAL_AI_BRAIN_SKILL_BRIEF_RECOMMENDED_ALL;
        List<FunctionDetailVo> cached = redisCache.getCacheObject(cacheKey);
        if (cached != null) {
            return new ArrayList<>(cached);
        }
        // 限定推荐列表：系统级，且已绑定权限中心功能 id（binding_type=2、status=1、external_id 非空）
        List<FunctionDetailVo> rows =
            functionDetailDao.selectRecommendedSkillBriefsList(List.of(1), RECOMMENDED_SKILL_BRIEF_MAX_ROWS, 1, true);
        List<FunctionDetailVo> out = CollectionUtils.isEmpty(rows) ? new ArrayList<>() : new ArrayList<>(rows);
        redisCache.setCacheObject(cacheKey, out, RedisExpireConstants.PORTAL_AI_BRAIN_SKILL_BRIEF_CACHE_TTL_SECONDS,
            TimeUnit.SECONDS);
        return out;
    }

    /**
     * Redis key：按技能分类编码（{@code function_category.category_code}）；{@code categoryCode} 须为已 trim 的非空值。
     * 场级视角与非场视角分桶（与 {@code FunctionDetailRecord#isFarmFunction} 口径一致）。
     */
    private static String skillBriefListCacheKeyByFunctionCategoryCode(String categoryCode,
        boolean farmAudienceShowsAll) {
        String base = RedisConstants.PORTAL_AI_BRAIN_SKILL_BRIEF_BY_FUNCTION_CATEGORY + categoryCode.replace(':', '_');
        if (farmAudienceShowsAll) {
            return base + ":audience:farm";
        }
        return base + ":audience:nonfarm";
    }

    /**
     * 与门户 {@code isFarm} 同义写入 {@link FunctionDetailRecord#isFarmFunction}：{@code true} 场级全量；{@code false} 非场剔场级。
     */
    private static Boolean portalIsFarmFunctionForRecord(Boolean isFarm) {
        return Boolean.TRUE.equals(isFarm) ? Boolean.TRUE : Boolean.FALSE;
    }

    @Override
    public List<HomeFunctionOptionGroupVo> getHomeFunctionOptions(FunctionAIBrainParam param, Long userId) {
        if (param == null) {
            return new ArrayList<>();
        }
        // 1. 已开通 + AI 大脑/首页条件下的扁平技能列表
        List<FunctionDetailVo> flat = listMyAuthorizedAIBrainFunctionDetails(param, userId);
        return enrichAndGroupByHomepageFunction(flat);
    }

    /**
     * {@link #getMyFunctionOptions} 技能商店段：排除已删除（state=-1），其余状态均展示。
     */
    private List<HomeFunctionOptionGroupVo> getHomeFunctionOptionsForMyOptions(FunctionAIBrainParam param, Long userId) {
        if (param == null) {
            return new ArrayList<>();
        }
        List<FunctionDetailVo> flat = listMyAuthorizedAIBrainFunctionDetailsForMyOptions(param, userId);
        return enrichAndGroupByHomepageFunction(flat);
    }

    @Override
    public List<FunctionSimpleDetailVo> getMyFunctionOptions(FunctionAIBrainParam param, Long userId) {
        if (param == null || userId == null) {
            return new ArrayList<>();
        }
        List<FunctionSimpleDetailVo> result = new ArrayList<>();
        Set<String> seenCodes = new HashSet<>();
        Boolean isFarmFunction = portalIsFarmFunctionForRecord(param.getIsFarm());
        String ownerId = String.valueOf(userId);
        // 1. 我的技能：用户个人（ownerType=2）在前，系统级（ownerType=1，且 create_bo_id=当前用户）在后，各段按更新时间倒序
        appendMyFunctionsByOwnerType(result, seenCodes, ConstantsSystem.FUNCTION_OWNER_TYPE_USER, ownerId, param,
            userId, isFarmFunction, "getMyFunctionOptions-ownerType2");
        appendMyFunctionsByOwnerType(result, seenCodes, ConstantsSystem.FUNCTION_OWNER_TYPE_SYSTEM, null, param,
            userId, isFarmFunction, "getMyFunctionOptions-ownerType1");
        // 2. 技能商店：与 getHomeFunctionOptions 同逻辑（排除已删除）；与「我的技能」按 code 去重时保留靠前的「我的技能」
        List<HomeFunctionOptionGroupVo> storeGroups = getHomeFunctionOptionsForMyOptions(param, userId);
        for (HomeFunctionOptionGroupVo group : storeGroups) {
            if (CollectionUtils.isEmpty(group.getList())) {
                continue;
            }
            for (FunctionDetailVo vo : group.getList()) {
                String code = StringUtils.trimToNull(vo.getCode());
                if (code != null && seenCodes.contains(code)) {
                    continue;
                }
                if (code != null) {
                    seenCodes.add(code);
                }
                result.add(toFunctionSimpleDetailVo(vo));
            }
        }
        functionPortalCreateService.enrichPortalDeleteAllowed(result, userId);
        return result;
    }

    /**
     * 追加「我的技能」某一归属类型段：可选数字人绑定过滤；同段及与已追加项按 {@code code} 去重。
     */
    private void appendMyFunctionsByOwnerType(List<FunctionSimpleDetailVo> result, Set<String> seenCodes,
        int ownerType, String ownerId, FunctionAIBrainParam param, Long userId, Boolean isFarmFunction,
        String logContext) {
        Long createBoId = ownerType == ConstantsSystem.FUNCTION_OWNER_TYPE_SYSTEM ? userId : null;
        List<FunctionSimpleDetailVo> rows = functionDetailDao.selectFunctionsByOwnerTypeForPortal(ownerType, ownerId,
            createBoId, null, FunctionDetailStateEnum.DELETED.getCode(), isFarmFunction, param.getVersionType());
        if (CollectionUtils.isEmpty(rows)) {
            return;
        }
        Set<Long> functionIds = rows.stream()
            .map(FunctionSimpleDetailVo::getId)
            .filter(Objects::nonNull)
            .collect(Collectors.toCollection(HashSet::new));
        restrictToBoundDigitalHumanFunctionsIfRequested(functionIds, param, userId, logContext);
        if (CollectionUtils.isEmpty(functionIds)) {
            return;
        }
        for (FunctionSimpleDetailVo item : rows) {
            if (item.getId() == null || !functionIds.contains(item.getId())) {
                continue;
            }
            String code = StringUtils.trimToNull(item.getFunctionCode());
            if (code != null && seenCodes.contains(code)) {
                continue;
            }
            item.setFunctionTypeName("我的技能");
            result.add(item);
            if (code != null) {
                seenCodes.add(code);
            }
        }
    }

    private static FunctionSimpleDetailVo toFunctionSimpleDetailVo(FunctionDetailVo vo) {
        if (vo == null) {
            return null;
        }
        FunctionSimpleDetailVo s = new FunctionSimpleDetailVo();
        s.setId(vo.getId());
        s.setFunctionCode(vo.getCode());
        s.setFunctionName(vo.getName());
        s.setFunctionIcon(vo.getIcon());
        s.setFunctionDescription(vo.getDescription());
        s.setFunctionHumanId(vo.getHumanId());
        s.setIsFarmFunction(vo.getIsFarmFunction());
        s.setOwnerType(vo.getOwnerType());
        s.setOwnerId(vo.getOwnerId());
        s.setState(vo.getState());
        s.setVersionType(vo.getVersionType());
        s.setFunctionTypeName(vo.getHomepageFunctionNameStr());
        s.setOrder(vo.getOrder());
        s.setUpdateTime(vo.getUpdateTime());
        s.setCreateBoId(vo.getCreateBoId());
        s.setHomepageFunctionOrder(vo.getHomepageFunctionOrder());
        s.setHomepageFunctionUpdateTime(vo.getHomepageFunctionUpdateTime());
        return s;
    }

    @Override
    public List<JSONObject> getHomeFunctionOptionsTree(FunctionAIBrainParam param, Long userId,
        Integer filterVersionType) {
        if (param == null || userId == null || param.getGroupId() == null) {
            return new ArrayList<>();
        }
        if (useEnterpriseFunctionsTree() && param.getEnterpriseId() == null) {
            return new ArrayList<>();
        }
        if (useLocalAIBrainSkills()) {
            List<JSONObject> roots = buildHomeFunctionOptionsTreeFromLocalAIBrainSkills(param, userId, filterVersionType);
            Set<Long> excludeFromMy = collectSkillIdsFromOptionsTree(roots);
            prependMyCreatedCategory(roots, param, userId, excludeFromMy, filterVersionType);
            return roots;
        }
        if (useEnterpriseFunctionsTree()) {
            ensureEnterpriseSkillSubscribedFromPermissionIfNeeded(param, userId);
        }
        PrunedPermissionTree prunedResult = useEnterpriseFunctionsTree()
            ? buildPrunedEnterpriseFunctionsTree(param, userId, filterVersionType)
            : buildPrunedPermissionArchitectureTree(param, userId, filterVersionType);
        List<JSONObject> pruned = prunedResult.tree();
        prependMyCreatedCategory(pruned, param, userId,
            buildExcludeFunctionIdsForMyCategory(prunedResult.allowedFunctionIds(), pruned),
            filterVersionType);
        return pruned;
    }

    /**
     * 与 {@link #getHomeFunctionOptionsTree} 同源：拉权限树、绑定本地 function_id、剪枝（不含「我的」段）。
     * 返回树与允许展示的 function_id 集合，供外层复用避免重复调用权限服务。
     */
    private PrunedPermissionTree buildPrunedPermissionArchitectureTree(FunctionAIBrainParam param, Long userId) {
        return buildPrunedPermissionArchitectureTree(param, userId, null);
    }

    private PrunedPermissionTree buildPrunedPermissionArchitectureTree(FunctionAIBrainParam param, Long userId,
        Integer filterVersionType) {
        String logContext = "buildPrunedPermissionArchitectureTree";
        if (param == null || param.getGroupId() == null || userId == null) {
            return new PrunedPermissionTree(new ArrayList<>(), new HashSet<>());
        }
        // 0. 拉架构权限技能树（结构含 category、privilege 等）
        List<JSONObject> roots;
        try {
            roots = architecturePrivilegesService.treeUserArchitectureFunctions(userId, param.getGroupId(), logContext);
        } catch (IllegalArgumentException ex) {
            log.warn("{}() 权限树配置或参数异常: {}", logContext, ex.getMessage());
            return new PrunedPermissionTree(new ArrayList<>(), new HashSet<>());
        }
        if (CollectionUtils.isEmpty(roots)) {
            return new PrunedPermissionTree(new ArrayList<>(), new HashSet<>());
        }
        ArchitectureTreeBindingContext bindingContext =
            resolveArchitectureTreeBindingContext(roots, param, filterVersionType);
        Set<Long> allowedFunctionIds = new HashSet<>(bindingContext.candidateFunctionIds());
        return pruneArchitectureTreeRoots(roots, param, userId, logContext, bindingContext, allowedFunctionIds);
    }

    /**
     * 企业功能树剪枝：从 {@code enterprise-functions/tree} 拉树，仅保留已订阅且有效绑定的 privilege 叶子。
     * <p>{@code filterVersionType} 非 null 时在绑定联查结果上内存过滤 {@code function_detail.version_type}。</p>
     */
    private PrunedPermissionTree buildPrunedEnterpriseFunctionsTree(FunctionAIBrainParam param, Long userId,
        Integer filterVersionType) {
        String logContext = "buildPrunedEnterpriseFunctionsTree";
        if (param == null || param.getGroupId() == null || param.getEnterpriseId() == null || userId == null) {
            return new PrunedPermissionTree(new ArrayList<>(), new HashSet<>());
        }
        List<JSONObject> roots = loadEnterpriseFunctionsArchitectureTree(param);
        if (CollectionUtils.isEmpty(roots)) {
            return new PrunedPermissionTree(new ArrayList<>(), new HashSet<>());
        }
        ArchitectureTreeBindingContext bindingContext =
            resolveArchitectureTreeBindingContext(roots, param, filterVersionType);
        Set<Long> allowedFunctionIds = loadSubscribedFunctionIds(userId, bindingContext.candidateFunctionIds(),
            param.getEnterpriseId(), param.getGroupId());
        return pruneArchitectureTreeRoots(roots, param, userId, logContext, bindingContext, allowedFunctionIds);
    }

    /**
     * 企业功能树模式下首订：用户无任何有效订阅时，按权限中心剪枝结果批量订阅一次。
     * 多数请求仅 Redis GET；仅首访用户加锁后拉权限树并写库。
     */
    private void ensureEnterpriseSkillSubscribedFromPermissionIfNeeded(FunctionAIBrainParam param, Long userId) {
        if (!useEnterpriseSkillAutoSubscribeFromPermission || userId == null || param == null) {
            return;
        }
        if (param.getGroupId() == null || param.getEnterpriseId() == null) {
            return;
        }
        Long enterpriseId = param.getEnterpriseId();
        Long groupId = param.getGroupId();
        if (skillSubscribeService.hasAnyActiveSubscriptionCached(userId, enterpriseId, groupId)) {
            return;
        }
        if (isSkillSubscribeSeedDoneCached(userId, enterpriseId, groupId)) {
            return;
        }
        String lockKey = RedisConstants.getPortalSkillSubscribeSeedLockKey(userId, enterpriseId, groupId);
        RedisLock lock = redisService.getRLock(lockKey);
        boolean acquired = false;
        try {
            acquired = lock.lock();
            if (!acquired) {
                return;
            }
            if (skillSubscribeService.hasAnyActiveSubscriptionCached(userId, enterpriseId, groupId)) {
                return;
            }
            if (isSkillSubscribeSeedDoneCached(userId, enterpriseId, groupId)) {
                return;
            }
            // 1. 权限中心口径取可展示技能 id
            PrunedPermissionTree permissionTree = buildPrunedPermissionArchitectureTree(param, userId);
            Set<Long> skillIds = permissionTree.allowedFunctionIds();
            int subscribed = 0;
            if (!CollectionUtils.isEmpty(skillIds)) {
                // 2. 批量首订（单事务）
                subscribed = skillSubscribeService.batchSubscribeSkills(userId, enterpriseId, groupId, skillIds);
            }
            markSkillSubscribeSeedDone(userId, enterpriseId, groupId);
            if (subscribed > 0) {
                log.info("ensureEnterpriseSkillSubscribedFromPermissionIfNeeded() 首订完成 userId={} enterpriseId={} count={}",
                    userId, enterpriseId, subscribed);
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            log.warn("ensureEnterpriseSkillSubscribedFromPermissionIfNeeded() 获取种子锁被中断 userId={}", userId);
        } finally {
            if (acquired) {
                lock.unlock();
            }
        }
    }

    private boolean isSkillSubscribeSeedDoneCached(Long userId, Long enterpriseId, Long groupId) {
        String cacheKey = RedisConstants.getPortalSkillSubscribeSeedDoneCacheKey(userId, enterpriseId, groupId);
        return SKILL_SUBSCRIBE_SEED_DONE_CACHE_VALUE.equals(redisCache.getCacheObject(cacheKey));
    }

    private void markSkillSubscribeSeedDone(Long userId, Long enterpriseId, Long groupId) {
        String cacheKey = RedisConstants.getPortalSkillSubscribeSeedDoneCacheKey(userId, enterpriseId, groupId);
        redisCache.setCacheObject(cacheKey, SKILL_SUBSCRIBE_SEED_DONE_CACHE_VALUE,
            RedisExpireConstants.PORTAL_SKILL_SUBSCRIBE_SEED_DONE_CACHE_TTL_SECONDS, TimeUnit.SECONDS);
    }

    /**
     * 按 VO 已有 {@code state} 内存过滤已发布简报（不再二次查库）。
     */
    private List<FunctionDetailVo> retainPublishedFunctionDetailVos(List<FunctionDetailVo> rows) {
        if (CollectionUtils.isEmpty(rows)) {
            return new ArrayList<>();
        }
        List<FunctionDetailVo> out = new ArrayList<>(rows.size());
        for (FunctionDetailVo vo : rows) {
            if (vo != null && FunctionDetailStateEnum.PUBLISHED.matches(vo.getState())) {
                out.add(vo);
            }
        }
        if (out.size() < rows.size()) {
            log.info("[architecture-list-by-category] filter non-published, before={}, after={}",
                rows.size(), out.size());
        }
        return out;
    }

    private List<JSONObject> loadEnterpriseFunctionsArchitectureTree(FunctionAIBrainParam param) {
        String businessDomainId =
            architecturePrivilegesConfigAccessor.readSkillConfigTrimmedString(SKILL_CFG_BUSINESS_DOMAIN_RELS);
        String categoryId =
            architecturePrivilegesConfigAccessor.readSkillConfigTrimmedString(SKILL_CFG_FUNCTION_CATEGORY_RELS);
        if (businessDomainId == null) {
            log.warn("[ai-brain-options-tree] loadEnterpriseFunctionsArchitectureTree businessDomainId 未配置");
            return Collections.emptyList();
        }
        List<JSONObject> roots = architecturePrivilegesClient.listEnterpriseFunctionsTreeWithApiKey(
            String.valueOf(param.getGroupId()),
            businessDomainId,
            String.valueOf(param.getEnterpriseId()),
            categoryId,
            null);
        return ArchitectureEnterpriseTreeUtils.removeConfiguredCategoryRoot(roots, categoryId);
    }

    /**
     * 企业功能树（{@code enterprise-functions/tree}）中有效绑定对应的本地 {@code function_id} 集合；场/非场口径与 options-tree 一致。
     * 候选集合走 Redis 短 TTL 缓存，减轻高频 HTTP + 绑定解析；缓存不按 {@code version_type} 分桶，版本过滤在详情加载后内存处理。
     */
    private Set<Long> loadEnterpriseTreeCandidateFunctionIds(FunctionAIBrainParam param) {
        if (param == null || param.getGroupId() == null || param.getEnterpriseId() == null) {
            return Collections.emptySet();
        }
        Boolean isFarm = param.getIsFarm();
        String cacheKey = RedisConstants.getPortalEnterpriseTreeCandidateIdsCacheKey(
            param.getGroupId(), param.getEnterpriseId(), isFarm);
        List<Long> cached = redisCache.getCacheObject(cacheKey);
        if (cached != null) {
            return cached.isEmpty() ? Collections.emptySet() : new HashSet<>(cached);
        }
        List<JSONObject> roots = loadEnterpriseFunctionsArchitectureTree(param);
        Set<Long> candidateIds = CollectionUtils.isEmpty(roots)
            ? Collections.emptySet()
            : new HashSet<>(resolveArchitectureTreeBindingContext(roots, param).candidateFunctionIds());
        redisCache.setCacheObject(cacheKey, new ArrayList<>(candidateIds),
            RedisExpireConstants.PORTAL_ENTERPRISE_TREE_CANDIDATE_IDS_CACHE_TTL_SECONDS, TimeUnit.SECONDS);
        return candidateIds;
    }

    /**
     * 解析权限/企业功能树中的 privilege 外部 id → 本地 function_id，并按场/非场口径得到候选 skill_id 集合。
     * <p>{@code filterVersionType} 非 null 时按联查已带出的 {@code function_detail.version_type} 内存过滤，不再二次查库。</p>
     */
    private ArchitectureTreeBindingContext resolveArchitectureTreeBindingContext(List<JSONObject> roots,
        FunctionAIBrainParam param) {
        return resolveArchitectureTreeBindingContext(roots, param, null);
    }

    private ArchitectureTreeBindingContext resolveArchitectureTreeBindingContext(List<JSONObject> roots,
        FunctionAIBrainParam param, Integer filterVersionType) {
        Set<String> extIds = new HashSet<>();
        for (JSONObject root : roots) {
            collectPrivilegeExternalIdsDeep(root, extIds);
        }
        Map<String, Long> externalToFunction = new HashMap<>();
        Map<Long, String> functionIdToIcon = new HashMap<>();
        Map<Long, String> functionIdToEnglishName = new HashMap<>();
        Set<Long> candidateFunctionIds = new HashSet<>();
        if (extIds.isEmpty()) {
            return new ArchitectureTreeBindingContext(externalToFunction, functionIdToIcon, functionIdToEnglishName,
                candidateFunctionIds);
        }
        Map<Long, FunctionExternalBindingActiveVo> bindingByFunctionId =
            functionExternalBindingService.loadActiveMapByExternalIdsFromCacheOrDb(extIds,
                ConstantsSystem.FUNCTION_EXTERNAL_BINDING_TYPE_UNISPHERE);
        for (FunctionExternalBindingActiveVo wrap : bindingByFunctionId.values()) {
            FunctionExternalBinding row = wrap.getBinding();
            if (row == null || row.getFunctionId() == null) {
                continue;
            }
            // 仅已发布：联查已带 function_detail.state / version_type，内存过滤，不再二次查库
            if (!FunctionDetailStateEnum.PUBLISHED.matches(wrap.getState())) {
                continue;
            }
            if (!matchesFilterVersionType(wrap.getVersionType(), filterVersionType)) {
                log.warn("[ai-brain-options-tree] resolveArchitectureTreeBindingContext filter version type, functionId={}, versionType={}",
                    row.getFunctionId(), wrap.getVersionType());
                continue;
            }
            candidateFunctionIds.add(row.getFunctionId());
            if (row.getExternalId() != null) {
                externalToFunction.put(row.getExternalId(), row.getFunctionId());
            }
            functionIdToIcon.put(row.getFunctionId(), wrap.getIcon());
            if (StringUtils.isNotBlank(wrap.getEnglishName())) {
                functionIdToEnglishName.put(row.getFunctionId(), wrap.getEnglishName().trim());
            }
        }
        if (!Boolean.TRUE.equals(param.getIsFarm())) {
            Set<Long> farmFunctionIds = new HashSet<>();
            for (FunctionExternalBindingActiveVo wrap : bindingByFunctionId.values()) {
                if (wrap == null || !Boolean.TRUE.equals(wrap.getIsFarmFunction()) || wrap.getBinding() == null
                    || wrap.getBinding().getFunctionId() == null
                    || !FunctionDetailStateEnum.PUBLISHED.matches(wrap.getState())) {
                    continue;
                }
                if (!matchesFilterVersionType(wrap.getVersionType(), filterVersionType)) {
                    continue;
                }
                farmFunctionIds.add(wrap.getBinding().getFunctionId());
            }
            if (!farmFunctionIds.isEmpty()) {
                candidateFunctionIds.removeAll(farmFunctionIds);
                externalToFunction.entrySet().removeIf(e -> farmFunctionIds.contains(e.getValue()));
                farmFunctionIds.forEach(functionIdToIcon::remove);
                farmFunctionIds.forEach(functionIdToEnglishName::remove);
            }
        }
        return new ArchitectureTreeBindingContext(externalToFunction, functionIdToIcon, functionIdToEnglishName,
            candidateFunctionIds);
    }

    private PrunedPermissionTree pruneArchitectureTreeRoots(List<JSONObject> roots, FunctionAIBrainParam param,
        Long userId, String logContext, ArchitectureTreeBindingContext bindingContext, Set<Long> allowedFunctionIds) {
        // 可选再限制为数字人已绑定（已发布过滤已在绑定解析时完成）
        restrictToBoundDigitalHumanFunctionsIfRequested(allowedFunctionIds, param, userId, logContext);
        List<JSONObject> pruned = new ArrayList<>();
        if (!CollectionUtils.isEmpty(allowedFunctionIds)) {
            for (JSONObject root : roots) {
                JSONObject one = pruneArchitectureOptionNode(root, allowedFunctionIds,
                    bindingContext.externalToFunction(), bindingContext.functionIdToIcon(),
                    bindingContext.functionIdToEnglishName());
                if (one != null) {
                    pruned.add(one);
                }
            }
        }
        return new PrunedPermissionTree(pruned, allowedFunctionIds);
    }

    private Set<Long> loadSubscribedFunctionIds(Long userId, Set<Long> candidateSkillIds, Long enterpriseId,
        Long groupId) {
        Set<Long> subscribed = skillSubscribeService.intersectActiveSubscribedSkillIdsCached(
            userId, enterpriseId, groupId, candidateSkillIds);
        return subscribed == null || subscribed.isEmpty() ? new HashSet<>() : new HashSet<>(subscribed);
    }

    /**
     * 将 options-tree 剪枝后的权限树转为 list-all 字段名；仅保留属于 {@code categoryFunctionIds} 的 privilege 叶子，空分类不输出。
     */
    private List<BusinessTypeTreeNode> convertArchitectureOptionsTreeToListAllTree(List<JSONObject> roots,
        Set<Long> categoryFunctionIds, Map<Long, FunctionIdBriefInfoVo> briefById) {
        if (CollectionUtils.isEmpty(roots) || CollectionUtils.isEmpty(categoryFunctionIds)) {
            return new ArrayList<>();
        }
        List<BusinessTypeTreeNode> out = new ArrayList<>();
        for (JSONObject root : roots) {
            collectListAllNodesFromArchitectureTree(root, categoryFunctionIds, briefById, out);
        }
        return out;
    }

    private void collectListAllNodesFromArchitectureTree(JSONObject node, Set<Long> categoryFunctionIds,
        Map<Long, FunctionIdBriefInfoVo> briefById, List<BusinessTypeTreeNode> out) {
        if (node == null) {
            return;
        }
        String nodeType = architectureNodeType(node);
        JSONArray children = node.getJSONArray(ConstantsSystem.ARCHITECTURE_TREE_JSON_CHILDREN);
        if (ConstantsSystem.ARCHITECTURE_TREE_NODE_TYPE_CATEGORY.equalsIgnoreCase(nodeType)) {
            String categoryCode = architectureNodeIdString(node);
            String categoryName = architectureCategoryDisplayName(node);
            List<FunctionBriefWithBusinessTypeVo> directFunctions = new ArrayList<>();
            if (children != null) {
                for (int i = 0; i < children.size(); i++) {
                    JSONObject child = children.getJSONObject(i);
                    if (child == null) {
                        continue;
                    }
                    if (ConstantsSystem.ARCHITECTURE_TREE_NODE_TYPE_PRIVILEGE.equalsIgnoreCase(architectureNodeType(child))) {
                        FunctionBriefWithBusinessTypeVo brief =
                            toListAllFunctionBriefFromPrivilegeNode(child, categoryFunctionIds, briefById, categoryCode,
                                categoryName);
                        if (brief != null) {
                            directFunctions.add(brief);
                        }
                    } else {
                        collectListAllNodesFromArchitectureTree(child, categoryFunctionIds, briefById, out);
                    }
                }
            }
            if (!directFunctions.isEmpty()) {
                BusinessTypeTreeNode treeNode = new BusinessTypeTreeNode();
                treeNode.setBusinessTypeCode(categoryCode);
                treeNode.setBusinessTypeName(categoryName);
                treeNode.setFunctions(directFunctions);
                out.add(treeNode);
            }
            return;
        }
        // 非 category 节点：递归子节点，同时将直接 privilege 子节点归入当前节点名下
        if (children == null) {
            return;
        }
        List<FunctionBriefWithBusinessTypeVo> directPrivileges = new ArrayList<>();
        for (int i = 0; i < children.size(); i++) {
            JSONObject child = children.getJSONObject(i);
            if (child == null) {
                continue;
            }
            if (ConstantsSystem.ARCHITECTURE_TREE_NODE_TYPE_PRIVILEGE.equalsIgnoreCase(architectureNodeType(child))) {
                FunctionBriefWithBusinessTypeVo brief =
                    toListAllFunctionBriefFromPrivilegeNode(child, categoryFunctionIds, briefById,
                        architectureNodeIdString(node), architectureCategoryDisplayName(node));
                if (brief != null) {
                    directPrivileges.add(brief);
                }
            } else {
                collectListAllNodesFromArchitectureTree(child, categoryFunctionIds, briefById, out);
            }
        }
        if (!directPrivileges.isEmpty()) {
            BusinessTypeTreeNode treeNode = new BusinessTypeTreeNode();
            treeNode.setBusinessTypeCode(architectureNodeIdString(node));
            treeNode.setBusinessTypeName(architectureCategoryDisplayName(node));
            treeNode.setFunctions(directPrivileges);
            out.add(treeNode);
        }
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

    private static FunctionBriefWithBusinessTypeVo toListAllFunctionBriefFromPrivilegeNode(JSONObject privilegeNode,
        Set<Long> categoryFunctionIds, Map<Long, FunctionIdBriefInfoVo> briefById, String categoryCode,
        String categoryName) {
        Long skillId = parseArchitectureSkillId(privilegeNode);
        // 须同时满足：权限树叶子有效，且属于当前 function_category 分类
        if (skillId == null || !categoryFunctionIds.contains(skillId)) {
            return null;
        }
        FunctionIdBriefInfoVo row = briefById == null ? null : briefById.get(skillId);
        FunctionBriefWithBusinessTypeVo brief = new FunctionBriefWithBusinessTypeVo();
        if (row != null) {
            brief.setId(row.getId());
            brief.setCode(row.getCode());
            brief.setName(row.getName());
        } else {
            brief.setId(skillId);
            brief.setCode(String.valueOf(skillId));
            brief.setName(StringUtils.defaultString(privilegeNode.getString("name")));
        }
        brief.setBusinessTypeCode(categoryCode);
        brief.setBusinessTypeName(categoryName);
        return brief;
    }

    private static Long parseArchitectureSkillId(JSONObject privilegeNode) {
        if (privilegeNode == null) {
            return null;
        }
        Object skillId = privilegeNode.get(ConstantsSystem.ARCHITECTURE_TREE_JSON_SKILL_ID);
        if (skillId instanceof Number number) {
            return number.longValue();
        }
        if (skillId != null) {
            try {
                return Long.parseLong(String.valueOf(skillId));
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        String extId = architectureNodeIdString(privilegeNode);
        if (StringUtils.isNumeric(extId)) {
            return Long.parseLong(extId);
        }
        return null;
    }

    /**
     * 本地 AI 大脑技能树：不按权限中心过滤，按首页功能分类组装与权限树一致的 category / privilege 结构。
     */
    private List<JSONObject> buildHomeFunctionOptionsTreeFromLocalAIBrainSkills(FunctionAIBrainParam param, Long userId,
        Integer filterVersionType) {
        log.info("getHomeFunctionOptionsTree() 本地 AI 大脑技能树模式已开启，跳过权限中心, userId={}", userId);
        // 1. 拉取 AI 大脑技能（含 isFarm 等 SQL 条件），可选再收窄为数字人绑定
        List<FunctionDetailVo> flat = listAllAIBrainFunctionDetailsForHomeOptions(param, userId, filterVersionType);
        List<HomeFunctionOptionGroupVo> groups = enrichAndGroupByHomepageFunction(flat);
        if (CollectionUtils.isEmpty(groups)) {
            return new ArrayList<>();
        }
        // 2. 分组 → 权限树形态（category 下挂 privilege 叶子，叶子带 skill_id、icon）
        List<JSONObject> roots = new ArrayList<>(groups.size());
        for (HomeFunctionOptionGroupVo group : groups) {
            JSONObject category = toLocalArchitectureCategoryNode(group);
            if (category != null) {
                roots.add(category);
            }
        }
        return roots;
    }

    /**
     * 本地树模式：查询技能归属为 AI 大脑的已发布候选（不走权限中心）；仍支持 isFarm、filterBoundSkill。
     */
    private List<FunctionDetailVo> listAllAIBrainFunctionDetailsForHomeOptions(FunctionAIBrainParam param, Long userId,
        Integer filterVersionType) {
        FunctionDetailRecord functionDetailRecord = buildAIBrainHomepageQueryRecord(
            param, AI_BRAIN_FULL_QUERY_START_INDEX, AI_BRAIN_FULL_QUERY_PAGE_SIZE,
            AI_BRAIN_PUBLISH_STATE_LIST, null);
        List<FunctionDetailVo> functionDetailVos =
            functionDetailDao.selectVoPageListByCategoryAndHomepage(functionDetailRecord);
        if (CollectionUtils.isEmpty(functionDetailVos)) {
            return new ArrayList<>();
        }
        Set<Long> functionIds = functionDetailVos.stream()
            .map(FunctionDetailVo::getId)
            .filter(Objects::nonNull)
            .collect(Collectors.toCollection(HashSet::new));
        restrictToBoundDigitalHumanFunctionsIfRequested(functionIds, param, userId, "getHomeFunctionOptionsTree-local");
        if (CollectionUtils.isEmpty(functionIds)) {
            return new ArrayList<>();
        }
        return functionDetailVos.stream()
            .filter(item -> item.getId() != null && functionIds.contains(item.getId()))
            .filter(item -> matchesFilterVersionType(item.getVersionType(), filterVersionType))
            .sorted(MY_AUTHORIZED_AI_BRAIN_SORT)
            .collect(Collectors.toList());
    }

    /**
     * 补全首页分类字段并按首页功能分类分组、排序（{@link #getHomeFunctionOptions} 与本地树共用）。
     */
    private List<HomeFunctionOptionGroupVo> enrichAndGroupByHomepageFunction(List<FunctionDetailVo> flat) {
        if (CollectionUtils.isEmpty(flat)) {
            return new ArrayList<>();
        }
        // 1. 批量补全各技能绑定的首页分类展示字段
        List<Long> functionIds = flat.stream().map(FunctionDetailVo::getId).filter(Objects::nonNull).distinct().toList();
        Map<Long, HomepageFunctionDetailVo> homepageByFunctionId =
            homepageFunctionService.getFunctionHomepageFunctionMap(functionIds);
        for (FunctionDetailVo vo : flat) {
            Long id = vo.getId();
            if (id == null) {
                clearHomepageExtensionFields(vo);
                continue;
            }
            HomepageFunctionDetailVo hf = homepageByFunctionId.get(id);
            if (hf != null) {
                vo.setHomepageFunctionId(hf.getId());
                vo.setHomepageFunctionCode(hf.getCode());
                vo.setHomepageFunctionNameStr(hf.getName());
                vo.setHomepageFunctionOrder(hf.getOrder());
                vo.setHomepageFunctionUpdateTime(hf.getUpdateTime());
            } else {
                clearHomepageExtensionFields(vo);
            }
        }
        // 2. 按首页分类 id 分组（无绑定则为 null 组）
        Map<Long, List<FunctionDetailVo>> byHomepageName = new LinkedHashMap<>();
        for (FunctionDetailVo vo : flat) {
            Long groupKey = vo.getHomepageFunctionId();
            byHomepageName.computeIfAbsent(groupKey, k -> new ArrayList<>()).add(vo);
        }
        // 3. 每组选 canonical 首页元数据，组内排序
        List<HomeFunctionOptionGroupVo> groups = new ArrayList<>(byHomepageName.size());
        for (Map.Entry<Long, List<FunctionDetailVo>> en : byHomepageName.entrySet()) {
            HomeFunctionOptionGroupVo groupVo = new HomeFunctionOptionGroupVo();
            groupVo.setHomepageFunctionId(en.getKey());
            List<FunctionDetailVo> groupList = new ArrayList<>(en.getValue());
            FunctionDetailVo canonical = pickCanonicalHomepageForGroup(groupList);
            groupVo.setHomepageFunctionId(canonical.getHomepageFunctionId());
            groupVo.setHomepageFunctionCode(canonical.getHomepageFunctionCode());
            groupVo.setHomepageFunctionNameStr(canonical.getHomepageFunctionNameStr());
            groupList.sort(MY_AUTHORIZED_AI_BRAIN_SORT);
            groupVo.setList(groupList);
            groups.add(groupVo);
        }
        // 4. 组间按首页 order、更新时间排序
        groups.sort(groupHomepageComparator());
        return groups;
    }

    private static JSONObject toLocalArchitectureCategoryNode(HomeFunctionOptionGroupVo group) {
        if (group == null || CollectionUtils.isEmpty(group.getList())) {
            return null;
        }
        String categoryName = StringUtils.trimToNull(group.getHomepageFunctionNameStr());
        if (categoryName == null) {
            categoryName = ConstantsSystem.PORTAL_FUNCTION_BUSINESS_TYPE_UNCATEGORIZED_NODE_NAME;
        }
        String categoryId = group.getHomepageFunctionId() != null
            ? String.valueOf(group.getHomepageFunctionId())
            : ConstantsSystem.PORTAL_FUNCTION_BUSINESS_TYPE_UNCATEGORIZED_NODE_CODE;
        JSONArray privilegeLeaves = new JSONArray(group.getList().size());
        for (FunctionDetailVo skill : group.getList()) {
            JSONObject leaf = toLocalArchitecturePrivilegeNode(skill);
            if (leaf != null) {
                privilegeLeaves.add(leaf);
            }
        }
        if (privilegeLeaves.isEmpty()) {
            return null;
        }
        JSONObject category = new JSONObject();
        category.put(ConstantsSystem.ARCHITECTURE_TREE_JSON_NODE_TYPE,
            ConstantsSystem.ARCHITECTURE_TREE_NODE_TYPE_CATEGORY);
        category.put(ConstantsSystem.ARCHITECTURE_TREE_JSON_ID, categoryId);
        category.put("name", categoryName);
        category.put("full_name", categoryName);
        category.put(ConstantsSystem.ARCHITECTURE_TREE_JSON_CHILDREN, privilegeLeaves);
        return category;
    }

    private static JSONObject toLocalArchitecturePrivilegeNode(FunctionDetailVo skill) {
        if (skill == null || skill.getId() == null) {
            return null;
        }
        String leafCode = optionsTreeLeafCodeFromEnglishName(skill.getEnglishName());
        if (leafCode == null) {
            return null;
        }
        String privilegeId = String.valueOf(skill.getId());
        String displayName = StringUtils.defaultString(skill.getName());
        JSONObject privilege = new JSONObject();
        privilege.put(ConstantsSystem.ARCHITECTURE_TREE_JSON_NODE_TYPE,
            ConstantsSystem.ARCHITECTURE_TREE_NODE_TYPE_PRIVILEGE);
        privilege.put(ConstantsSystem.ARCHITECTURE_TREE_JSON_ID, privilegeId);
        privilege.put("privilege_code", privilegeId);
        privilege.put("name", displayName);
        privilege.put("full_name", displayName);
        privilege.put(ConstantsSystem.ARCHITECTURE_TREE_JSON_SKILL_ID, skill.getId());
        privilege.put(ConstantsSystem.ARCHITECTURE_TREE_JSON_CODE, leafCode);
        privilege.put(ConstantsSystem.ARCHITECTURE_TREE_JSON_ICON, skill.getIcon());
        privilege.put(ConstantsSystem.ARCHITECTURE_TREE_JSON_CHILDREN, new JSONArray());
        return privilege;
    }

    private static JSONObject toLocalArchitecturePrivilegeNode(FunctionSimpleDetailVo skill) {
        if (skill == null || skill.getId() == null) {
            return null;
        }
        String leafCode = optionsTreeLeafCodeFromEnglishName(skill.getEnglishName());
        if (leafCode == null) {
            return null;
        }
        String privilegeId = String.valueOf(skill.getId());
        String displayName = StringUtils.defaultString(skill.getFunctionName());
        JSONObject privilege = new JSONObject();
        privilege.put(ConstantsSystem.ARCHITECTURE_TREE_JSON_NODE_TYPE,
            ConstantsSystem.ARCHITECTURE_TREE_NODE_TYPE_PRIVILEGE);
        privilege.put(ConstantsSystem.ARCHITECTURE_TREE_JSON_ID, privilegeId);
        privilege.put("privilege_code", privilegeId);
        privilege.put("name", displayName);
        privilege.put("full_name", displayName);
        privilege.put(ConstantsSystem.ARCHITECTURE_TREE_JSON_SKILL_ID, skill.getId());
        privilege.put(ConstantsSystem.ARCHITECTURE_TREE_JSON_CODE, leafCode);
        privilege.put(ConstantsSystem.ARCHITECTURE_TREE_JSON_ICON, skill.getFunctionIcon());
        privilege.put(ConstantsSystem.ARCHITECTURE_TREE_JSON_CHILDREN, new JSONArray());
        return privilege;
    }

    private static void collectPrivilegeExternalIdsDeep(JSONObject node, Set<String> out) {
        if (node == null || out == null) {
            return;
        }
        String nt = architectureNodeType(node);
        // 仅收集叶子权限节点 id，分类等非 privilege 节点跳过
        if (ConstantsSystem.ARCHITECTURE_TREE_NODE_TYPE_PRIVILEGE.equalsIgnoreCase(nt)) {
            String id = architectureNodeIdString(node);
            if (StringUtils.isNotBlank(id)) {
                out.add(id);
            }
        }
        JSONArray ch = node.getJSONArray(ConstantsSystem.ARCHITECTURE_TREE_JSON_CHILDREN);
        if (ch == null || ch.isEmpty()) {
            return;
        }
        for (int i = 0; i < ch.size(); i++) {
            JSONObject c = ch.getJSONObject(i);
            if (c != null) {
                collectPrivilegeExternalIdsDeep(c, out);
            }
        }
    }

    private static JSONObject pruneArchitectureOptionNode(JSONObject node, Set<Long> allowedFunctionIds,
        Map<String, Long> externalToFunction, Map<Long, String> functionIdToIcon,
        Map<Long, String> functionIdToEnglishName) {
        if (node == null) {
            return null;
        }
        String nt = architectureNodeType(node);
        JSONArray rawChildren = node.getJSONArray(ConstantsSystem.ARCHITECTURE_TREE_JSON_CHILDREN);
        // 先递归处理子节点，空枝则上层可整体裁掉
        List<JSONObject> prunedChildren =
            pruneArchitectureChildList(rawChildren, allowedFunctionIds, externalToFunction, functionIdToIcon,
                functionIdToEnglishName);

        if (ConstantsSystem.ARCHITECTURE_TREE_NODE_TYPE_PRIVILEGE.equalsIgnoreCase(nt)) {
            String extId = architectureNodeIdString(node);
            Long fid = extId == null ? null : externalToFunction.get(extId);
            // 无本地绑定或不在允许集合内则丢弃该叶子
            if (fid == null || !allowedFunctionIds.contains(fid)) {
                return null;
            }
            JSONObject copy = JSONObject.parseObject(node.toJSONString());
            copy.remove(ConstantsSystem.ARCHITECTURE_TREE_JSON_CHILDREN);
            if (!prunedChildren.isEmpty()) {
                copy.put(ConstantsSystem.ARCHITECTURE_TREE_JSON_CHILDREN, new JSONArray(prunedChildren));
            }
            copy.put(ConstantsSystem.ARCHITECTURE_TREE_JSON_SKILL_ID, fid);
            String leafCode = optionsTreeLeafCodeFromEnglishName(
                functionIdToEnglishName == null ? null : functionIdToEnglishName.get(fid));
            if (leafCode == null) {
                log.warn("pruneArchitectureOptionNode() 权限树叶子缺少 english_name，已丢弃, functionId={}, externalId={}, name={}",
                    fid, extId, node.getString("name"));
                return null;
            }
            copy.put(ConstantsSystem.ARCHITECTURE_TREE_JSON_CODE, leafCode);
            // 与 function_detail.icon 对齐，供门户树展示
            copy.put(ConstantsSystem.ARCHITECTURE_TREE_JSON_ICON,
                functionIdToIcon == null ? null : functionIdToIcon.get(fid));
            return copy;
        }
        if (ConstantsSystem.ARCHITECTURE_TREE_NODE_TYPE_CATEGORY.equalsIgnoreCase(nt)) {
            // 分类下无有效子节点则移除该分类
            if (prunedChildren.isEmpty()) {
                return null;
            }
            JSONObject copy = JSONObject.parseObject(node.toJSONString());
            copy.put(ConstantsSystem.ARCHITECTURE_TREE_JSON_CHILDREN, new JSONArray(prunedChildren));
            return copy;
        }
        // 其它节点类型：仅当仍有子树时保留
        if (prunedChildren.isEmpty()) {
            return null;
        }
        JSONObject copy = JSONObject.parseObject(node.toJSONString());
        copy.put(ConstantsSystem.ARCHITECTURE_TREE_JSON_CHILDREN, new JSONArray(prunedChildren));
        return copy;
    }

    private static List<JSONObject> pruneArchitectureChildList(JSONArray ch, Set<Long> allowedFunctionIds,
        Map<String, Long> externalToFunction, Map<Long, String> functionIdToIcon,
        Map<Long, String> functionIdToEnglishName) {
        if (ch == null || ch.isEmpty()) {
            return List.of();
        }
        List<JSONObject> out = new ArrayList<>(ch.size());
        for (int i = 0; i < ch.size(); i++) {
            JSONObject c = ch.getJSONObject(i);
            if (c == null) {
                continue;
            }
            JSONObject p = pruneArchitectureOptionNode(c, allowedFunctionIds, externalToFunction, functionIdToIcon,
                functionIdToEnglishName);
            if (p != null) {
                out.add(p);
            }
        }
        return out;
    }

    /** options-tree 叶子 {@code code}：仅 {@code function_detail.english_name}。 */
    private static String optionsTreeLeafCodeFromEnglishName(String englishName) {
        return StringUtils.trimToNull(englishName);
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

    private static void clearHomepageExtensionFields(FunctionDetailVo vo) {
        vo.setHomepageFunctionNameStr("");
        vo.setHomepageFunctionId(null);
        vo.setHomepageFunctionCode(null);
        vo.setHomepageFunctionOrder(null);
        vo.setHomepageFunctionUpdateTime(null);
    }

    /**
     * 分组排序：首页分类 {@code order} 升序，{@code update_time} 倒序（组内取最小 order、同 order 下取最新更新时间代表该组）。
     */
    private static Comparator<HomeFunctionOptionGroupVo> groupHomepageComparator() {
        return Comparator.comparing(FunctionAIBrainServiceImpl::groupHomepageOrderKey,
                Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(FunctionAIBrainServiceImpl::groupHomepageUpdateKey,
                Comparator.nullsLast(Comparator.reverseOrder()));
    }

    private static Integer groupHomepageOrderKey(HomeFunctionOptionGroupVo g) {
        if (g == null || CollectionUtils.isEmpty(g.getList())) {
            return null;
        }
        return g.getList().stream()
            .map(FunctionDetailVo::getHomepageFunctionOrder)
            .filter(Objects::nonNull)
            .min(Integer::compareTo)
            .orElse(null);
    }

    private static Date groupHomepageUpdateKey(HomeFunctionOptionGroupVo g) {
        if (g == null || CollectionUtils.isEmpty(g.getList())) {
            return null;
        }
        return g.getList().stream()
            .map(FunctionDetailVo::getHomepageFunctionUpdateTime)
            .filter(Objects::nonNull)
            .max(Date::compareTo)
            .orElse(null);
    }

    /**
     * 组内多条（同名聚合等）时，用首页分类 order 升序、更新时间倒序选一条作为分组上的 id/code。
     */
    private static FunctionDetailVo pickCanonicalHomepageForGroup(List<FunctionDetailVo> groupList) {
        if (CollectionUtils.isEmpty(groupList)) {
            throw new IllegalArgumentException("groupList must not be empty");
        }
        return groupList.stream()
            .min(Comparator.comparing(FunctionDetailVo::getHomepageFunctionOrder, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(FunctionDetailVo::getHomepageFunctionUpdateTime, Comparator.nullsLast(Comparator.reverseOrder())))
            .orElse(groupList.get(0));
    }



    /**
     * 门户「我的技能分页 / 首页可 @ 选项」共用：按首页分类拉取 AI 大脑候选列表，仅保留权限中心已开通技能。
     *
     * @param param  非 null（调用方已校验）
     * @param userId 用户 id
     * @return 过滤后的列表（{@code order} 升序，{@code updateTime} 降序）
     */
    private List<FunctionDetailVo> listMyAuthorizedAIBrainFunctionDetails(FunctionAIBrainParam param, Long userId) {
        // 1. 全量分页条件拉取 AI 大脑 + 首页维度候选（上限见 AI_BRAIN_FULL_QUERY_PAGE_SIZE）
        FunctionDetailRecord functionDetailRecord = buildAIBrainHomepageQueryRecord(
            param, AI_BRAIN_FULL_QUERY_START_INDEX, AI_BRAIN_FULL_QUERY_PAGE_SIZE,
            AI_BRAIN_DETAIL_STATE_LIST, null);
        List<FunctionDetailVo> functionDetailVos =
            functionDetailDao.selectVoPageListByCategoryAndHomepage(functionDetailRecord);
        // 2. 与开放平台已开通 function_id 求交（+ 可选数字人绑定），再排序
        return filterToMyAuthorizedFunctionIds(functionDetailVos, param, userId);
    }

    /**
     * {@link #getMyFunctionOptions} 技能商店段：排除 state=-1，其余状态均参与查询。
     */
    private List<FunctionDetailVo> listMyAuthorizedAIBrainFunctionDetailsForMyOptions(FunctionAIBrainParam param,
        Long userId) {
        FunctionDetailRecord functionDetailRecord = buildAIBrainHomepageQueryRecord(
            param, AI_BRAIN_FULL_QUERY_START_INDEX, AI_BRAIN_FULL_QUERY_PAGE_SIZE,
            null, FunctionDetailStateEnum.DELETED.getCode());
        List<FunctionDetailVo> functionDetailVos =
            functionDetailDao.selectVoPageListByCategoryAndHomepage(functionDetailRecord);
        return filterToMyAuthorizedFunctionIds(functionDetailVos, param, userId);
    }

    /**
     * 当 {@link FunctionAIBrainParam#getFilterBoundSkill()} 为 true 且 {@link FunctionAIBrainParam#getHumanId()} 非空时，
     * 将 {@code functionIds} 约束为数字人已绑定技能；若无绑定或交集为空则清空集合。
     *
     * @param logContext 日志前缀（区分调用场景）
     */
    private void restrictToBoundDigitalHumanFunctionsIfRequested(Set<Long> functionIds, FunctionAIBrainParam param,
        Long userId, String logContext) {
        if (CollectionUtils.isEmpty(functionIds) || param == null) {
            return;
        }
        Boolean filterBoundSkill = param.getFilterBoundSkill();
        Long humanId = param.getHumanId();
        if (filterBoundSkill == null || !filterBoundSkill || humanId == null) {
            return;
        }
        log.info("{} 过滤需要数字人绑定的技能 humanId:[{}], userId:[{}]", logContext, humanId, userId);
        // 取数字人已绑定的 function_id，与当前集合取交集；无绑定则清空
        List<DigitalFunctionVo> boundFunctions = digitalFunctionService.getFunctionCacheListByHumanId(humanId);
        if (CollectionUtils.isEmpty(boundFunctions)) {
            log.warn("{} 数字人[{}] 没有绑定的技能", logContext, humanId);
            functionIds.clear();
            return;
        }
        functionIds.retainAll(boundFunctions.stream().map(DigitalFunctionVo::getFunctionId).collect(Collectors.toSet()));
    }

    /**
     * 门户「我的技能」共用：仅保留 {@link #getPermissionFunctionIds} 已开通技能，不含免费技能扩集；
     * 可选仅保留数字人绑定技能；排序同 {@link #MY_AUTHORIZED_AI_BRAIN_SORT}。
     */
    private List<FunctionDetailVo> filterToMyAuthorizedFunctionIds(List<FunctionDetailVo> functionDetailVos,
        FunctionAIBrainParam param, Long userId) {
        if (CollectionUtils.isEmpty(functionDetailVos)) {
            return new ArrayList<>();
        }
        if (param == null || param.getGroupId() == null || userId == null) {
            return new ArrayList<>();
        }
        // 1. 扁平权限 privilege → 本地绑定 → 已开通 function_id
        Set<Long> functionIds = getPermissionFunctionIds(userId, param.getGroupId());
        // 2. 按需收窄为数字人绑定技能
        restrictToBoundDigitalHumanFunctionsIfRequested(functionIds, param, userId, "filterToMyAuthorizedFunctionIds");
        if (CollectionUtils.isEmpty(functionIds)) {
            return new ArrayList<>();
        }
        // 3. 过滤 + 统一排序
        return functionDetailVos.stream()
            .filter(item -> functionIds.contains(item.getId()))
            .sorted(MY_AUTHORIZED_AI_BRAIN_SORT)
            .collect(Collectors.toList());
    }

    /**
     * 【旧逻辑，保留便于回滚】企业技能模式按分类列表：
     * 1）{@code functionCategory} SQL 候选 ∩ 企业功能树；2）再校验订阅；3）前置补全用户自建。
     * <p>2026-06 起 enterprise 路径已改 {@link #listEnterpriseArchitectureSkillBriefs}。</p>
     */
    private List<FunctionDetailVo> filterToSubscribedArchitectureListByFunctionCategory(
        List<FunctionDetailVo> categoryRows, FunctionAIBrainParam param, Long userId) {
        String logContext = "filterToSubscribedArchitectureListByFunctionCategory";
        // 1. 企业功能树：仅保留该企业已挂载且本地有绑定的 function_id
        Set<Long> enterpriseFunctionIds = loadEnterpriseTreeCandidateFunctionIds(param);
        Set<Long> candidateIds = CollectionUtils.isEmpty(categoryRows)
            ? new LinkedHashSet<>()
            : categoryRows.stream()
                .map(FunctionDetailVo::getId)
                .filter(Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        candidateIds.retainAll(enterpriseFunctionIds);
        // 2. 订阅态
        Set<Long> subscribedIds = loadSubscribedFunctionIds(userId, candidateIds,
            param.getEnterpriseId(), param.getGroupId());
        restrictToBoundDigitalHumanFunctionsIfRequested(subscribedIds, param, userId, logContext);
        List<FunctionDetailVo> subscribedCategoryRows = CollectionUtils.isEmpty(categoryRows)
            ? new ArrayList<>()
            : categoryRows.stream()
                .filter(item -> item.getId() != null && subscribedIds.contains(item.getId()))
                .sorted(MY_AUTHORIZED_AI_BRAIN_SORT)
                .toList();
        List<FunctionDetailVo> result = new ArrayList<>();
        Set<String> seenCodes = new HashSet<>();
        Set<Long> seenIds = new HashSet<>();
        // 1. 自建已发布：不按 functionCategory 限定，与 options-tree「我的」同源
        List<FunctionSimpleDetailVo> myCreated =
            listMyCreatedPublishedForOptionsTree(param, userId, Collections.emptySet());
        if (!CollectionUtils.isEmpty(myCreated)) {
            List<Long> myIds = myCreated.stream()
                .map(FunctionSimpleDetailVo::getId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
            Map<Long, FunctionDetailVo> detailById = CollectionUtils.isEmpty(myIds)
                ? Map.of()
                : functionDetailService.selectVoListByIds(myIds).stream()
                    .filter(vo -> vo.getId() != null)
                    .collect(Collectors.toMap(FunctionDetailVo::getId, vo -> vo, (a, b) -> a, LinkedHashMap::new));
            for (FunctionSimpleDetailVo simple : myCreated) {
                Long id = simple.getId();
                if (id == null || seenIds.contains(id)) {
                    continue;
                }
                if (!shouldIncludeMyCreatedSkillInArchitectureList(simple)) {
                    continue;
                }
                FunctionDetailVo detail = detailById.get(id);
                if (detail == null) {
                    continue;
                }
                String code = StringUtils.trimToNull(detail.getCode());
                if (code != null && seenCodes.contains(code)) {
                    continue;
                }
                result.add(detail);
                seenIds.add(id);
                if (code != null) {
                    seenCodes.add(code);
                }
            }
        }
        // 2. 分类下已订阅技能（functionCategory 已由 SQL 过滤）
        for (FunctionDetailVo vo : subscribedCategoryRows) {
            if (vo.getId() == null || seenIds.contains(vo.getId())) {
                continue;
            }
            String code = StringUtils.trimToNull(vo.getCode());
            if (code != null && seenCodes.contains(code)) {
                continue;
            }
            result.add(vo);
            seenIds.add(vo.getId());
            if (code != null) {
                seenCodes.add(code);
            }
        }
        return result;
    }

    /**
     * architecture/list/by-function-category：前置用户自建技能（置顶），与主列表按 id/code 去重；各段内
     * {@link #MY_AUTHORIZED_AI_BRAIN_SORT}，自建段整体排在主列表之前。
     */
    private List<FunctionDetailVo> mergeArchitectureListWithMyCreatedSkillsOnTop(List<FunctionDetailVo> mainRows,
        FunctionAIBrainParam param, Long userId, Integer filterVersionType) {
        List<FunctionDetailVo> safeMainRows = mainRows == null ? new ArrayList<>() : mainRows;
        if (userId == null || param == null) {
            return new ArrayList<>(safeMainRows);
        }
        String nameLike = StringUtils.trimToNull(param.getName());
        String keywordsLike = StringUtils.trimToNull(param.getKeywords());
        FunctionAIBrainParam myCreatedParam = new FunctionAIBrainParam();
        myCreatedParam.setIsFarm(param.getIsFarm());
        myCreatedParam.setFilterBoundSkill(param.getFilterBoundSkill());
        myCreatedParam.setHumanId(param.getHumanId());
        // 1. 用户自建已发布（不按 functionCategory；filterBoundSkill 在 listMyCreated 内处理）
        List<FunctionSimpleDetailVo> myCreated =
            listMyCreatedPublishedForOptionsTree(myCreatedParam, userId, Collections.emptySet(), filterVersionType);
        List<FunctionDetailVo> myCreatedDetails = new ArrayList<>();
        if (!CollectionUtils.isEmpty(myCreated)) {
            List<Long> myIds = myCreated.stream()
                .map(FunctionSimpleDetailVo::getId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
            Map<Long, FunctionDetailVo> detailById = CollectionUtils.isEmpty(myIds)
                ? Map.of()
                : functionDetailService.selectVoListByIds(myIds).stream()
                    .filter(vo -> vo.getId() != null)
                    .collect(Collectors.toMap(FunctionDetailVo::getId, vo -> vo, (a, b) -> a, LinkedHashMap::new));
            for (FunctionSimpleDetailVo simple : myCreated) {
                Long id = simple.getId();
                if (id == null || !shouldIncludeMyCreatedSkillInArchitectureList(simple)) {
                    continue;
                }
                FunctionDetailVo detail = detailById.get(id);
                if (detail == null || !FunctionDetailStateEnum.PUBLISHED.matches(detail.getState())
                    || !matchesFilterVersionType(detail.getVersionType(), filterVersionType)
                    || !matchesPortalSkillBriefSearch(detail, nameLike, keywordsLike)) {
                    continue;
                }
                myCreatedDetails.add(detail);
            }
        }
        myCreatedDetails.sort(MY_AUTHORIZED_AI_BRAIN_SORT);
        List<FunctionDetailVo> mainSorted = safeMainRows.stream().sorted(MY_AUTHORIZED_AI_BRAIN_SORT).toList();
        // 2. 自建置顶合并：id + code 去重，同 code 不同 id 时保留先写入的自建项
        List<FunctionDetailVo> result = new ArrayList<>();
        Set<String> seenCodes = new HashSet<>();
        Set<Long> seenIds = new HashSet<>();
        appendArchitectureListSegment(result, seenIds, seenCodes, myCreatedDetails);
        appendArchitectureListSegment(result, seenIds, seenCodes, mainSorted);
        return result;
    }

    private static void appendArchitectureListSegment(List<FunctionDetailVo> result, Set<Long> seenIds,
        Set<String> seenCodes, List<FunctionDetailVo> segment) {
        if (CollectionUtils.isEmpty(segment)) {
            return;
        }
        for (FunctionDetailVo vo : segment) {
            if (vo == null || vo.getId() == null || seenIds.contains(vo.getId())) {
                continue;
            }
            String code = StringUtils.trimToNull(vo.getCode());
            if (code != null && seenCodes.contains(code)) {
                continue;
            }
            result.add(vo);
            seenIds.add(vo.getId());
            if (code != null) {
                seenCodes.add(code);
            }
        }
    }

    /**
     * architecture/list/by-function-category 自建段：个人级（ownerType=2）与系统级（ownerType=1 且 create_bo_id=当前用户，
     * 见 {@link #listMyCreatedPublishedForOptionsTree}）已发布候选均可见，不校验权限中心/订阅/企业树。
     */
    private static boolean shouldIncludeMyCreatedSkillInArchitectureList(FunctionSimpleDetailVo simple) {
        return simple != null && simple.getId() != null;
    }

    /**
     * 构造门户 AI 大脑列表查询条件（含名称、关键词模糊）。
     */
    private FunctionDetailRecord buildAIBrainHomepageQueryRecord(FunctionAIBrainParam param, int startIndex,
        int pageSize, List<Integer> stateList, Integer excludeDeletedState) {
        String homepageCategoryCode = StringUtils.isNotBlank(param.getHomepageTypeCategory())
            ? param.getHomepageTypeCategory().trim()
            : null;
        String nameLike = StringUtils.trimToNull(param.getName());
        String keywordsLike = StringUtils.trimToNull(param.getKeywords());
        return new FunctionDetailRecord(
            startIndex,
            pageSize,
            FunctionCategoryEnum.AI_BRAIN.getCode(),
            homepageCategoryCode,
            stateList,
            nameLike,
            keywordsLike,
            portalIsFarmFunctionForRecord(param.getIsFarm()),
            param.getOwnerType(),
            excludeDeletedState,
            param.getRequirePermissionCenterBinding());
    }

    /**
     * 按 {@code function_category.category_code} 查列表；nameLike、keywordsLike 为 null 时不限制（同共用 SQL 片段）。
     */
    private FunctionDetailRecord buildFunctionCategoryQueryRecord(String functionCategory, int startIndex,
        int pageSize, String nameLike, String keywordsLike, Boolean isFarmFunction) {
        return new FunctionDetailRecord(
            startIndex,
            pageSize,
            functionCategory,
            null,
            AI_BRAIN_PUBLISH_STATE_LIST,
            nameLike,
            keywordsLike,
            isFarmFunction,
            null,
            null,
            null);
    }


    @Override
    public AIBrainPortalFunctionDetailVo getFunctionDetail(Long functionId) {
        if (functionId == null) {
            return null;
        }
        // 1. 主数据：selectVoDetail（fd + fp + 业务类型字典）
        FunctionDetailVo functionDetailVo = functionDetailDao.selectVoDetail(functionId);
        if (functionDetailVo == null) {
            log.warn("getFunctionDetail functionId:[{}] is not exist", functionId);
            return null;
        }
        // 2. 首页功能分类：与 getHomeFunctionOptions 同源 map，多绑定时按 order、更新时间取一条
        Map<Long, HomepageFunctionDetailVo> homepageByFunctionId =
            homepageFunctionService.getFunctionHomepageFunctionMap(Collections.singletonList(functionId));
        HomepageFunctionDetailVo hf = homepageByFunctionId.get(functionId);
        if (hf != null) {
            functionDetailVo.setHomepageFunctionId(hf.getId());
            functionDetailVo.setHomepageFunctionCode(hf.getCode());
            functionDetailVo.setHomepageFunctionNameStr(hf.getName());
            functionDetailVo.setHomepageFunctionOrder(hf.getOrder());
            functionDetailVo.setHomepageFunctionUpdateTime(hf.getUpdateTime());
        } else {
            clearHomepageExtensionFields(functionDetailVo);
        }
        return toAIBrainPortalFunctionDetailVo(functionDetailVo);
    }

    private static AIBrainPortalFunctionDetailVo toAIBrainPortalFunctionDetailVo(FunctionDetailVo src) {
        if (src == null) {
            return null;
        }
        AIBrainPortalFunctionDetailVo out = new AIBrainPortalFunctionDetailVo();
        out.setId(src.getId());
        out.setCode(src.getCode());
        out.setName(src.getName());
        out.setIcon(src.getIcon());
        out.setDescription(src.getDescription());
        out.setHomepageFunctionNameStr(src.getHomepageFunctionNameStr());
        out.setHomepageFunctionId(src.getHomepageFunctionId());
        out.setHomepageFunctionCode(src.getHomepageFunctionCode());
        out.setState(src.getState());
        out.setCreateState(src.getCreateState());
        out.setDatasetFetchMode(DatasetFetchModeEnum.resolveCode(src.getDatasetFetchMode()));
        FunctionPropertyParam fp = src.getFunctionPropertyParam();
        out.setIntroduce(fp == null ? null : fp.getIntroduce());
        out.setProcessDesc(fp == null ? null : fp.getProcessDesc());
        return out;
    }

    @Override
    public Set<Long> getPermissionFunctionIds(Long userId, Long groupId) {
        if (useLocalAIBrainSkills()) {
            return resolveLocalAIBrainPermissionFunctionIds(userId, groupId);
        }
        // 1. 架构侧仅 privilege 类型节点（扁平列表）
        List<JSONObject> nodeList = architecturePrivilegesService.listUserArchitectureFunctions(userId,
            groupId, "getPermissionFunctionIds");
        if (CollectionUtils.isEmpty(nodeList)) {
            log.warn("getPermissionFunctionIds privilege nodeList empty, relatedLog={}, groupId={}",
                "getPermissionFunctionIds", groupId);
            return new HashSet<>();
        }
        List<String> privilegeIds =
            nodeList.stream().map(item -> item.getString(ConstantsSystem.ARCHITECTURE_TREE_JSON_ID)).toList();
        // 2. 外部 id 映射到本地 function_id（UNISPHERE）
        Map<Long, FunctionExternalBindingActiveVo> functionExternalBindingMap =
            functionExternalBindingService.loadActiveMapByExternalIdsFromCacheOrDb(privilegeIds,
                ConstantsSystem.FUNCTION_EXTERNAL_BINDING_TYPE_UNISPHERE);
        Set<Long> functionIds = new HashSet<>();
        for (FunctionExternalBindingActiveVo wrap : functionExternalBindingMap.values()) {
            if (wrap.getBinding() != null && wrap.getBinding().getFunctionId() != null) {
                functionIds.add(wrap.getBinding().getFunctionId());
            }
        }
        log.info("getPermissionFunctionIds functionIds:[{}]", functionIds);
        return functionIds;
    }

    @Override
    public Set<Long> getPortalGeneralSkillsFunctionIds(Long userId, Long groupId, Long enterpriseId, Boolean isFarm,
        Boolean useDefaultPermissionSkill, Integer filterVersionType) {
        if (userId == null || groupId == null) {
            return new HashSet<>();
        }
        // 1. 企业树∩订阅 或 权限中心已开通（须可变 Set，后续合并自建/默认技能）
        Set<Long> functionIds = new HashSet<>(
            resolvePortalAuthorizedFunctionIds(userId, groupId, enterpriseId, isFarm, filterVersionType));
        // 2. 用户自建已发布且不在权限内（与 options-tree「我的」、getMyFunctionOptions 同源）
        FunctionAIBrainParam param = new FunctionAIBrainParam();
        param.setGroupId(groupId);
        param.setEnterpriseId(enterpriseId);
        param.setIsFarm(isFarm);
        for (FunctionSimpleDetailVo created : listMyCreatedPublishedForOptionsTree(param, userId, functionIds,
            filterVersionType)) {
            if (created.getId() != null) {
                functionIds.add(created.getId());
            }
        }
        // 3. 合并 Apollo 默认系统技能（同 ID 由 Set 自动去重；同名但不同 ID 的冲突由下游 GeneralSkillsMetaMergeRules 消解）
        if (Boolean.TRUE.equals(useDefaultPermissionSkill)) {
            functionIds.addAll(loadDefaultPermissionSkillIds());
        }
        log.info(
            "getPortalGeneralSkillsFunctionIds userId={}, groupId={}, enterpriseId={}, useDefaultPermissionSkill={}, filterVersionType={}, functionIds={}",
            userId, groupId, enterpriseId, useDefaultPermissionSkill, filterVersionType, functionIds);
        return functionIds;
    }

    @Override
    public void mergeAssociateHumanBoundSkillIds(Set<Long> skillIds, Long humanId) {
        if (humanId == null) {
            return;
        }
        // 与 digital_function 绑定同源（同 human/info 查询口径）；走缓存，未命中时回退 DB
        List<DigitalFunctionVo> boundFunctions = digitalFunctionService.getFunctionCacheListByHumanId(humanId);
        if (CollectionUtils.isEmpty(boundFunctions)) {
            return;
        }
        boundFunctions.stream()
            .map(DigitalFunctionVo::getFunctionId)
            .filter(Objects::nonNull)
            .forEach(skillIds::add);
    }

    /**
     * general_skills / options-tree 同源：企业模式为企业功能树候选 ∩ 已订阅；否则权限中心已开通。
     */
    private Set<Long> resolvePortalAuthorizedFunctionIds(Long userId, Long groupId, Long enterpriseId, Boolean isFarm,
        Integer filterVersionType) {
        if (userId == null || groupId == null) {
            return new HashSet<>();
        }
        if (useEnterpriseFunctionsTree()) {
            if (enterpriseId == null) {
                return new HashSet<>();
            }
            FunctionAIBrainParam param = new FunctionAIBrainParam();
            param.setGroupId(groupId);
            param.setEnterpriseId(enterpriseId);
            param.setIsFarm(isFarm);
            if (useEnterpriseSkillAutoSubscribeFromPermission) {
                ensureEnterpriseSkillSubscribedFromPermissionIfNeeded(param, userId);
            }
            Set<Long> enterpriseFunctionIds;
            if (filterVersionType != null) {
                List<JSONObject> roots = loadEnterpriseFunctionsArchitectureTree(param);
                enterpriseFunctionIds = resolveArchitectureTreeBindingContext(roots, param, filterVersionType)
                    .candidateFunctionIds();
            } else {
                enterpriseFunctionIds = loadEnterpriseTreeCandidateFunctionIds(param);
            }
            return loadSubscribedFunctionIds(userId, enterpriseFunctionIds, enterpriseId, groupId);
        }
        return new HashSet<>(getPermissionFunctionIds(userId, groupId, filterVersionType));
    }

    /**
     * 权限中心已开通 function_id；{@code filterVersionType != null} 时按绑定联查 {@code version_type} 内存过滤。
     */
    private Set<Long> getPermissionFunctionIds(Long userId, Long groupId, Integer filterVersionType) {
        if (filterVersionType == null) {
            return getPermissionFunctionIds(userId, groupId);
        }
        if (useLocalAIBrainSkills()) {
            FunctionAIBrainParam param = new FunctionAIBrainParam();
            param.setGroupId(groupId);
            return listAllAIBrainFunctionDetailsForHomeOptions(param, userId, filterVersionType).stream()
                .map(FunctionDetailVo::getId)
                .filter(Objects::nonNull)
                .collect(Collectors.toCollection(HashSet::new));
        }
        List<JSONObject> nodeList = architecturePrivilegesService.listUserArchitectureFunctions(userId,
            groupId, "getPermissionFunctionIds");
        if (CollectionUtils.isEmpty(nodeList)) {
            log.warn("getPermissionFunctionIds privilege nodeList empty, relatedLog={}, groupId={}",
                "getPermissionFunctionIds", groupId);
            return new HashSet<>();
        }
        List<String> privilegeIds =
            nodeList.stream().map(item -> item.getString(ConstantsSystem.ARCHITECTURE_TREE_JSON_ID)).toList();
        Map<Long, FunctionExternalBindingActiveVo> functionExternalBindingMap =
            functionExternalBindingService.loadActiveMapByExternalIdsFromCacheOrDb(privilegeIds,
                ConstantsSystem.FUNCTION_EXTERNAL_BINDING_TYPE_UNISPHERE);
        Set<Long> functionIds = new HashSet<>();
        for (FunctionExternalBindingActiveVo wrap : functionExternalBindingMap.values()) {
            if (wrap.getBinding() == null || wrap.getBinding().getFunctionId() == null) {
                continue;
            }
            if (!matchesFilterVersionType(wrap.getVersionType(), filterVersionType)) {
                continue;
            }
            functionIds.add(wrap.getBinding().getFunctionId());
        }
        log.info("getPermissionFunctionIds filterVersionType={}, functionIds:[{}]", filterVersionType, functionIds);
        return functionIds;
    }

    @Override
    public List<Long> listDefaultPermissionSkillIds() {
        return loadDefaultPermissionSkillIds();
    }

    /**
     * 读取 Apollo {@link ConstantsSystem#DEFAULT_PERMISSION_SKILL_ID_LIST_APOLLO_KEY}，值为 JSON 数字数组。
     */
    private static List<Long> loadDefaultPermissionSkillIds() {
        String raw = ConfigService.getAppConfig()
            .getProperty(ConstantsSystem.DEFAULT_PERMISSION_SKILL_ID_LIST_APOLLO_KEY, "[]");
        if (StringUtils.isBlank(raw)) {
            return List.of();
        }
        try {
            List<Long> ids = JSON.parseArray(raw.trim(), Long.class);
            if (CollectionUtils.isEmpty(ids)) {
                return List.of();
            }
            return ids.stream().filter(Objects::nonNull).distinct().toList();
        } catch (RuntimeException e) {
            log.warn("解析 {} 失败: {}", ConstantsSystem.DEFAULT_PERMISSION_SKILL_ID_LIST_APOLLO_KEY, e.getMessage());
            return List.of();
        }
    }

    /**
     * 本地 AI 大脑技能模式：与 {@link #buildHomeFunctionOptionsTreeFromLocalAIBrainSkills} 同源，不按权限中心过滤。
     */
    private Set<Long> resolveLocalAIBrainPermissionFunctionIds(Long userId, Long groupId) {
        log.info("getPermissionFunctionIds() 本地 AI 大脑技能模式已开启，跳过权限中心, userId={}", userId);
        FunctionAIBrainParam param = new FunctionAIBrainParam();
        param.setGroupId(groupId);
        return listAllAIBrainFunctionDetailsForHomeOptions(param, userId, null).stream()
            .map(FunctionDetailVo::getId)
            .filter(Objects::nonNull)
            .collect(Collectors.toCollection(HashSet::new));
    }

    /**
     * 「我的」分类排除集：用户权限内技能优先走权限树分类；已在当前树中的 skill_id 也不再重复放入「我的」。
     *
     * @param permissionFunctionIds 已预计算的用户权限 function_id 集合（含场级剔除与数字人绑定过滤）
     * @param roots                 当前权限树（用于补充已在树中的 skill_id）
     */
    private Set<Long> buildExcludeFunctionIdsForMyCategory(Set<Long> permissionFunctionIds,
        List<JSONObject> roots) {
        Set<Long> exclude = permissionFunctionIds == null ? new HashSet<>() : new HashSet<>(permissionFunctionIds);
        if (roots != null) {
            collectSkillIdsFromOptionsTree(roots, exclude);
        }
        return exclude;
    }

    /**
     * 查询当前用户自己创建的已发布功能（用户级 ownerType=2；系统级 ownerType=1 且 create_bo_id=当前用户），
     * 不在权限/已有树节点中的放入「我的」分类并插入树顶；有数据才显示。
     */
    private void prependMyCreatedCategory(List<JSONObject> roots, FunctionAIBrainParam param, Long userId,
        Set<Long> excludeFunctionIds, Integer filterVersionType) {
        if (roots == null || userId == null || param == null) {
            return;
        }
        List<FunctionSimpleDetailVo> myFunctions =
            listMyCreatedPublishedForOptionsTree(param, userId, excludeFunctionIds, filterVersionType);
        if (CollectionUtils.isEmpty(myFunctions)) {
            return;
        }
        JSONArray privilegeLeaves = new JSONArray(myFunctions.size());
        for (FunctionSimpleDetailVo skill : myFunctions) {
            if (skill.getId() == null) {
                continue;
            }
            if (!matchesFilterVersionType(skill.getVersionType(), filterVersionType)) {
                continue;
            }
            JSONObject leaf = toLocalArchitecturePrivilegeNode(skill);
            if (leaf != null) {
                privilegeLeaves.add(leaf);
            }
        }
        if (privilegeLeaves.isEmpty()) {
            return;
        }
        JSONObject myCategory = new JSONObject();
        myCategory.put(ConstantsSystem.ARCHITECTURE_TREE_JSON_NODE_TYPE,
            ConstantsSystem.ARCHITECTURE_TREE_NODE_TYPE_CATEGORY);
        myCategory.put(ConstantsSystem.ARCHITECTURE_TREE_JSON_ID, ConstantsSystem.PORTAL_FUNCTION_MY_CREATED_NODE_CODE);
        myCategory.put("name", ConstantsSystem.PORTAL_FUNCTION_MY_CREATED_NODE_NAME);
        myCategory.put("full_name", ConstantsSystem.PORTAL_FUNCTION_MY_CREATED_NODE_NAME);
        myCategory.put(ConstantsSystem.ARCHITECTURE_TREE_JSON_CHILDREN, privilegeLeaves);
        roots.addFirst(myCategory);
    }

    /**
     * 与 {@link #getMyFunctionOptions} 同源：先用户个人（ownerType=2），再系统级（ownerType=1 且 create_bo_id=当前用户）；
     * 仅已发布；已在权限或 exclude 集合中的跳过；按 code 去重。
     */
    private List<FunctionSimpleDetailVo> listMyCreatedPublishedForOptionsTree(FunctionAIBrainParam param, Long userId,
        Set<Long> excludeFunctionIds) {
        return listMyCreatedPublishedForOptionsTree(param, userId, excludeFunctionIds, null);
    }

    private List<FunctionSimpleDetailVo> listMyCreatedPublishedForOptionsTree(FunctionAIBrainParam param, Long userId,
        Set<Long> excludeFunctionIds, Integer versionTypeForQuery) {
        if (param == null || userId == null) {
            return new ArrayList<>();
        }
        return listMyCreatedPublishedForOptionsTree(param, userId, excludeFunctionIds,
            Boolean.TRUE.equals(param.getIsFarm()), versionTypeForQuery);
    }

    private List<FunctionSimpleDetailVo> listMyCreatedPublishedForOptionsTree(FunctionAIBrainParam param, Long userId,
        Set<Long> excludeFunctionIds, boolean farmAudienceShowsAll) {
        return listMyCreatedPublishedForOptionsTree(param, userId, excludeFunctionIds, farmAudienceShowsAll, null);
    }

    private List<FunctionSimpleDetailVo> listMyCreatedPublishedForOptionsTree(FunctionAIBrainParam param, Long userId,
        Set<Long> excludeFunctionIds, boolean farmAudienceShowsAll, Integer versionTypeForQuery) {
        String ownerId = String.valueOf(userId);
        Boolean isFarmFunction = portalIsFarmFunctionForRecord(param.getIsFarm());
        Set<String> seenCodes = new HashSet<>();
        List<FunctionSimpleDetailVo> result = new ArrayList<>();
        // 先用户个人 ownerType=2，再系统级 ownerType=1 且 create_bo_id=当前用户；两段分别走 Redis 分片缓存
        appendMyCreatedForOptionsTree(result, seenCodes, excludeFunctionIds, ConstantsSystem.FUNCTION_OWNER_TYPE_USER,
            ownerId, null, isFarmFunction, param, userId, farmAudienceShowsAll, versionTypeForQuery);
        appendMyCreatedForOptionsTree(result, seenCodes, excludeFunctionIds, ConstantsSystem.FUNCTION_OWNER_TYPE_SYSTEM,
            null, userId, isFarmFunction, param, userId, farmAudienceShowsAll, versionTypeForQuery);
        return result;
    }

    private void appendMyCreatedForOptionsTree(List<FunctionSimpleDetailVo> result, Set<String> seenCodes,
        Set<Long> excludeFunctionIds, int ownerType, String ownerId, Long createBoId, Boolean isFarmFunction,
        FunctionAIBrainParam param, Long userId, boolean farmAudienceShowsAll, Integer versionTypeForQuery) {
        if (param == null || userId == null) {
            return;
        }
        Integer queryVersionType = versionTypeForQuery != null ? versionTypeForQuery : param.getVersionType();
        List<FunctionSimpleDetailVo> rows =
            loadMyCreatedRowsByOwnerTypeWithCache(userId, ownerType, ownerId, createBoId, isFarmFunction,
                farmAudienceShowsAll, queryVersionType);
        if (CollectionUtils.isEmpty(rows)) {
            return;
        }
        // 缓存行为 SQL 全量；exclude 与 filterBoundSkill 在组装时实时过滤
        Set<Long> functionIds = rows.stream()
            .map(FunctionSimpleDetailVo::getId)
            .filter(Objects::nonNull)
            .filter(id -> excludeFunctionIds == null || !excludeFunctionIds.contains(id))
            .collect(Collectors.toCollection(HashSet::new));
        restrictToBoundDigitalHumanFunctionsIfRequested(functionIds, param, userId, "prependMyCreatedCategory");
        if (CollectionUtils.isEmpty(functionIds)) {
            return;
        }
        for (FunctionSimpleDetailVo item : rows) {
            if (item.getId() == null || !functionIds.contains(item.getId())) {
                continue;
            }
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

    /**
     * 用户自建「我的」段：按 ownerType 分桶缓存 SQL 全量行；exclude / filterBoundSkill 在组装时实时过滤。
     */
    private List<FunctionSimpleDetailVo> loadMyCreatedRowsByOwnerTypeWithCache(Long userId, int ownerType,
        String ownerId, Long createBoId, Boolean isFarmFunction, boolean farmAudienceShowsAll, Integer versionType) {
        if (userId == null) {
            return new ArrayList<>();
        }
        String cacheKey =
            RedisConstants.getPortalMyCreatedForOptionsTreeCacheKey(userId, ownerType, farmAudienceShowsAll, versionType);
        List<FunctionSimpleDetailVo> cached = redisCache.getCacheObject(cacheKey);
        if (cached != null) {
            if (isPortalMyCreatedOptionsTreeCacheUsable(cached, versionType)) {
                return new ArrayList<>(cached);
            }
            redisCache.deleteObject(cacheKey);
        }
        // 缓存未命中：按 ownerType 查用户自建已发布技能
        List<FunctionSimpleDetailVo> rows = functionDetailDao.selectFunctionsByOwnerTypeForPortal(ownerType, ownerId,
            createBoId, AI_BRAIN_PUBLISH_STATE_LIST, null, isFarmFunction, versionType);
        List<FunctionSimpleDetailVo> out = CollectionUtils.isEmpty(rows) ? new ArrayList<>() : new ArrayList<>(rows);
        if (isPortalMyCreatedOptionsTreeCacheUsable(out, versionType)) {
            redisCache.setCacheObject(cacheKey, out, RedisExpireConstants.PORTAL_AI_BRAIN_SKILL_BRIEF_CACHE_TTL_SECONDS,
                TimeUnit.SECONDS);
        }
        return out;
    }

    /**
     * 「我的」段 Redis 缓存须含 {@code englishName}、{@code versionType}；缺字段或与分桶 {@code versionType} 不一致视为旧/脏缓存并回源。
     */
    private static boolean isPortalMyCreatedOptionsTreeCacheUsable(List<FunctionSimpleDetailVo> rows,
        Integer bucketVersionType) {
        if (CollectionUtils.isEmpty(rows)) {
            return true;
        }
        for (FunctionSimpleDetailVo row : rows) {
            if (row == null || StringUtils.isBlank(row.getEnglishName()) || row.getVersionType() == null) {
                return false;
            }
            if (bucketVersionType != null && !Objects.equals(row.getVersionType(), bucketVersionType)) {
                return false;
            }
        }
        return true;
    }

    private static Set<Long> collectSkillIdsFromOptionsTree(List<JSONObject> roots) {
        Set<Long> out = new HashSet<>();
        collectSkillIdsFromOptionsTree(roots, out);
        return out;
    }

    private static void collectSkillIdsFromOptionsTree(List<JSONObject> roots, Set<Long> out) {
        if (CollectionUtils.isEmpty(roots) || out == null) {
            return;
        }
        for (JSONObject root : roots) {
            collectSkillIdsFromOptionsTreeDeep(root, out);
        }
    }

    private static void collectSkillIdsFromOptionsTreeDeep(JSONObject node, Set<Long> out) {
        if (node == null || out == null) {
            return;
        }
        Object skillId = node.get(ConstantsSystem.ARCHITECTURE_TREE_JSON_SKILL_ID);
        if (skillId instanceof Number number) {
            out.add(number.longValue());
        } else if (skillId != null) {
            try {
                out.add(Long.parseLong(String.valueOf(skillId)));
            } catch (NumberFormatException ignored) {
                // 非数字 skill_id 忽略
            }
        }
        JSONArray ch = node.getJSONArray(ConstantsSystem.ARCHITECTURE_TREE_JSON_CHILDREN);
        if (ch == null || ch.isEmpty()) {
            return;
        }
        for (int i = 0; i < ch.size(); i++) {
            JSONObject c = ch.getJSONObject(i);
            if (c != null) {
                collectSkillIdsFromOptionsTreeDeep(c, out);
            }
        }
    }
}


