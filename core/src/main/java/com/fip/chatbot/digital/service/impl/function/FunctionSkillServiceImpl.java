package com.nxin.chatbot.digital.service.impl.function;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.client.ApiSetClient;
import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.digital.dao.FunctionDetailDao;
import com.nxin.chatbot.digital.dao.FunctionPropertyDao;
import com.nxin.chatbot.digital.dao.FunctionSkillDao;
import com.nxin.chatbot.digital.dao.SkillDetailDao;
import com.nxin.chatbot.digital.domain.SkillDetail;
import com.nxin.chatbot.digital.domain.function.*;
import com.nxin.chatbot.digital.enums.FunctionDetailStateEnum;
import com.nxin.chatbot.digital.enums.ResourceBindTypeEnum;
import com.nxin.chatbot.digital.event.FunctionChangedEventPublisher;
import com.nxin.chatbot.digital.service.SkillDetailService;
import com.nxin.chatbot.digital.service.function.FunctionDetailService;
import com.nxin.chatbot.digital.service.function.FunctionExternalBindingService;
import com.nxin.chatbot.digital.service.function.FunctionSkillService;
import com.nxin.chatbot.digital.support.EnterpriseSkillMetaProxySupport;
import com.nxin.chatbot.digital.support.GeneralSkillsMetaMergeRules;
import com.nxin.chatbot.digital.vo.FunctionSkillsVo;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import jakarta.validation.constraints.NotNull;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * @Description: 功能绑定的技能
 * @Author: wenyongyuan
 * @Date: 2025/11/20
 **/
@Service
@Slf4j
public class FunctionSkillServiceImpl implements FunctionSkillService {

    /** function_detail 侧字段写入基础块；写路径 {@link com.nxin.chatbot.digital.service.CacheManageService#evictFunctionDetailWriteCaches} 失效，命中后不再查库。 */
    private static final long META_CACHE_TTL_MINUTES = 10L;

    @Resource
    private FunctionSkillDao functionSkillDao;
    @Resource
    private FunctionExternalBindingService functionExternalBindingService;
    @Resource
    private FunctionDetailDao functionDetailDao;
    @Resource
    private FunctionDetailService functionDetailService;

    @Resource
    private FunctionPropertyDao functionPropertyDao;
    @Resource
    private RedisCache redisCache;
    @Resource
    private SkillDetailService skillDetailService;
    @Resource
    private SkillDetailDao skillDetailDao;
    @Resource
    private ApiSetClient apiSetClient;

    @Resource
    private FunctionChangedEventPublisher functionChangedEventPublisher;


    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysResult<?> updateFunctionSkill(FunctionSkillParam functionSkillParam, Long userId) {
        Long functionId = functionSkillParam.getFunctionId();
        if (functionId == null) {
            log.warn("更新数字人function skill,functionId为空");
            return SysResult.fail("更新数字人function skill,functionId为空");
        }
        Integer skillExecuteType = functionSkillParam.getSkillExecuteType();
        if (skillExecuteType == null) {
            log.warn("更新数字人function skill,skillExecuteType为空");
            return SysResult.fail("更新数字人function skill,skillExecuteType为空");
        }
        String syncErr = functionDetailService.syncResourceBindTypeBeforeBinding(
                functionId, functionSkillParam.getResourceBindType(), userId);
        if (syncErr != null) {
            return SysResult.fail(syncErr);
        }
        // 更新property
        FunctionProperty functionProperty = functionPropertyDao.selectByFunctionId(functionId);
        if (functionProperty == null) {
            log.warn("更新数字人function skill,functionProperty不存在,functionId:{}",functionId);
            return SysResult.fail("更新数字人function skill,functionProperty不存在");
        }
        FunctionProperty updateProper = new FunctionProperty();
        updateProper.setId(functionProperty.getId());
        updateProper.setSkillExecuteType(skillExecuteType);
        functionPropertyDao.updateByPrimaryKeySelective(updateProper);
        //删除关联技能之后，重新绑定
        functionSkillDao.deleteByFunctionId(functionId);
        if (!CollectionUtils.isEmpty(functionSkillParam.getFunctionSkillList())) {
            List<FunctionSkill> functionSkillList = functionSkillParam.getFunctionSkillList();
            for (int i = 0; i < functionSkillList.size(); i++) {
                FunctionSkill item = functionSkillList.get(i);
                item.setFunctionId(functionId);
                item.setCreateBy(userId);
                item.setUpdateBy(userId);
                item.setSort(i +1);
            }
            functionSkillDao.batchInsert(functionSkillList);
        }
        // 删除缓存
        deleteFunctionSkillMetaInfoCache(functionId);
        functionChangedEventPublisher.publishChanged(functionId);
        return SysResult.success("更新成功");
    }

    @Override
    public SysResult<?> updateFunctionSkillSort(List<FunctionSkill> list) {
        if (CollectionUtils.isEmpty(list)) {
            log.warn("更新数字人function skill 排序,list为空");
            return SysResult.fail("更新数字人function skill 排序,list为空");
        }
        functionSkillDao.batchUpdateSort(list);
        // 删除缓存
        list.forEach(item -> deleteFunctionSkillMetaInfoCache(item.getFunctionId()));
        return SysResult.success("更新排序成功");
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysResult<?> addFunctionSkill(FunctionSkill functionSkill) {
        Long functionId = functionSkill.getFunctionId();
        Long skillId = functionSkill.getSkillId();
        if (functionId == null) {
            return SysResult.fail("functionId不能为空");
        }
        String syncErr = functionDetailService.syncResourceBindTypeBeforeBinding(
                functionId, functionSkill.getResourceBindType(), functionSkill.getCreateBy());
        if (syncErr != null) {
            return SysResult.fail(syncErr);
        }
        FunctionDetail functionDetail = functionDetailDao.selectByPrimaryKey(functionId);
        if (functionDetail == null) {
            log.warn("功能不存在,functionId:{}",functionId);
            return SysResult.fail("功能不存在");
        }
        SkillDetail skillDetail = skillDetailDao.selectByPrimaryKey(skillId);
        if (skillDetail == null) {
            log.warn("技能不存在,skillId:{}",skillId);
            return SysResult.fail("技能不存在");
        }
        FunctionSkill selectByFunctionIdAndSkillId = functionSkillDao.selectByFunctionIdAndSkillId(functionId, skillId);
        if (selectByFunctionIdAndSkillId != null){
            log.warn("已存在，不用重复添加,functionId:[{}], skillId:[{}]", functionId, skillId);
            return SysResult.fail("已存在,不用重复添加");
        }
        Integer maxSort = functionSkillDao.getMaxSort(functionSkill.getFunctionId());
        functionSkill.setSort(maxSort == null ? 1 : maxSort + 1);
        functionSkillDao.insertSelective(functionSkill);
        // 删除缓存
        deleteFunctionSkillMetaInfoCache(functionSkill.getFunctionId());
        return SysResult.success("新增成功");
    }

    @Override
    public SysResult<?> deleteFunctionSkill(FunctionSkill functionSkill) {
        FunctionSkill selectByFunctionIdAndSkillId = functionSkillDao.selectByFunctionIdAndSkillId(functionSkill.getFunctionId(), functionSkill.getSkillId());
        if (null == selectByFunctionIdAndSkillId){
            log.warn("没有绑定，不需要删除，param:[{}]", functionSkill);
            return SysResult.fail("没有绑定，不需要删除");
        }
        int deleteCount = functionSkillDao.deleteByPrimaryKey(selectByFunctionIdAndSkillId.getId());
        if (deleteCount == 0) {
            log.warn("删除失败,functionSkillId:{}",selectByFunctionIdAndSkillId.getId());
            return SysResult.fail("删除失败");
        }
        // 删除缓存
        deleteFunctionSkillMetaInfoCache(functionSkill.getFunctionId());
        return SysResult.success("删除成功");
    }

    @Override
    @NotNull
    public FunctionSkillMetaInfo getFunctionSkillMetaInfo(Long functionId, String datasetToken) {
        return getFunctionSkillMetaInfo(functionId, datasetToken, true);
    }

    @Override
    @NotNull
    public FunctionSkillMetaInfo getFunctionSkillMetaInfo(Long functionId, String datasetToken,
                                                          boolean loadDatasetViaApiSet) {
        String cacheKey = RedisConstants.getFunctionSkillMetaCacheKey(functionId);
        FunctionSkillMetaInfo cached = redisCache.getCacheObject(cacheKey);
        FunctionSkillMetaInfo base = cached != null ? cloneBaseMetaForRedis(cached) : null;
        // state 缺失视为不完整缓存（与批量 MGET 口径一致），回源重写
        if (base == null || base.getState() == null) {
            base = getFunctionToolMetaInfo(functionId);
            saveFunctionSkillMetaBaseCache(functionId, base);
        }
        FunctionSkillMetaInfo out = cloneBaseMetaForRedis(base);
        if (!loadDatasetViaApiSet || StringUtils.isBlank(datasetToken)) {
            if (!loadDatasetViaApiSet && StringUtils.isNotBlank(datasetToken)) {
                log.debug("legacy permission: skip ApiSet dataset meta, functionId={}", functionId);
            }
            return out;
        }
        List<FunctionExternalBinding> bindings =
                functionExternalBindingService.loadDatasetBindingsFromCacheOrDb(functionId);
        if (CollectionUtils.isEmpty(bindings)) {
            out.setDatasetMetaList(new JSONArray());
            applyResourceBindType(out, out.getResourceBindType());
            return out;
        }
        List<String> idList =
                bindings.stream()
                        .map(FunctionExternalBinding::getExternalId)
                        .filter(StringUtils::isNotBlank)
                        .map(String::trim)
                        .toList();
        Map<String, JSONObject> map = apiSetClient.getDatasetMetaInnerJsonMapByIds(idList, datasetToken);
        out.setDatasetMetaList(buildDatasetMetaListOrdered(bindings, map, datasetToken));
        applyResourceBindType(out, out.getResourceBindType());
        return out;
    }

    /**
     * 批量加载 meta（与多次 {@link #getFunctionSkillMetaInfo(Long, String)} 语义一致），仅供本类门户列表组装复用。
     * Redis MGET；未命中时 property / function_skill / binding 各一次批量 SQL；技能 inner json、数据集元信息各合并去重后拉取一次。
     */
    @NotNull
    private Map<Long, FunctionSkillMetaInfo> batchLoadFunctionSkillMetaInfo(
            List<Long> functionIds, String token, boolean loadDatasetViaApiSet) {
        if (CollectionUtils.isEmpty(functionIds)) {
            return Collections.emptyMap();
        }
        List<Long> orderedDistinctIds = normalizeDistinctFunctionIds(functionIds);
        if (orderedDistinctIds.isEmpty()) {
            return Collections.emptyMap();
        }
        MetaBatchCachePartition cachePartition = loadMetaBatchCachePartition(orderedDistinctIds);
        Map<Long, FunctionSkillMetaInfo> result = new LinkedHashMap<>(orderedDistinctIds.size());
        Set<Long> cacheHitIds = new HashSet<>();
        for (Long fid : orderedDistinctIds) {
            FunctionSkillMetaInfo hit = cachePartition.orderedCacheHits().get(fid);
            if (hit != null) {
                result.put(fid, cloneBaseMetaForRedis(hit));
                cacheHitIds.add(fid);
            }
        }
        if (!cachePartition.missIds().isEmpty()) {
            MetaBatchMissPrefetch missPrefetch =
                prefetchMetaBatchMissData(cachePartition.missIds(), token, loadDatasetViaApiSet);
            for (Long functionId : cachePartition.missIds()) {
                FunctionSkillMetaInfo meta =
                        assembleFunctionSkillMetaFromBatch(
                                functionId,
                                missPrefetch.propertyByFunctionId().get(functionId),
                                missPrefetch.functionToSkillIds().get(functionId),
                                missPrefetch.skillJsonMap(),
                                missPrefetch.bindingsByFunction().getOrDefault(functionId, List.of()),
                                missPrefetch.datasetJsonMap(),
                                token,
                                loadDatasetViaApiSet);
                FunctionDetail functionDetail = missPrefetch.functionDetailByFunctionId().get(functionId);
                applyFunctionDetailFields(meta, functionDetail);
                result.put(functionId, meta);
                saveFunctionSkillMetaBaseCache(functionId, meta, functionDetail);
            }
        }
        if (loadDatasetViaApiSet && StringUtils.isNotBlank(token) && !cacheHitIds.isEmpty()) {
            mergeDatasetMetaForCacheHits(result, cacheHitIds, token);
            for (Long fid : cacheHitIds) {
                FunctionSkillMetaInfo meta = result.get(fid);
                if (meta != null) {
                    applyResourceBindType(meta, meta.getResourceBindType());
                }
            }
        } else if (!loadDatasetViaApiSet && !cacheHitIds.isEmpty()) {
            log.debug("legacy permission: skip ApiSet dataset meta merge, hitCount={}", cacheHitIds.size());
        }
        return result;
    }

    @Override
    @NotNull
    public List<FunctionSkillMetaInfo> listPublishedGeneralSkillsMetaInfo(List<Long> functionIds, String token) {
        return listPublishedGeneralSkillsMetaInfo(functionIds, token, true);
    }

    @Override
    @NotNull
    public List<FunctionSkillMetaInfo> listPublishedGeneralSkillsMetaInfo(
            List<Long> functionIds, String token, boolean loadDatasetViaApiSet) {
        if (CollectionUtils.isEmpty(functionIds)) {
            return List.of();
        }
        List<Long> orderedDistinctIds = normalizeDistinctFunctionIds(functionIds);
        if (orderedDistinctIds.isEmpty()) {
            return List.of();
        }
        // 1）批量加载 meta（详情已含 state，缓存 miss 时一并写入；命中则用缓存中的 state）
        Map<Long, FunctionSkillMetaInfo> metaById = batchLoadFunctionSkillMetaInfo(orderedDistinctIds, token, loadDatasetViaApiSet);
        List<FunctionSkillMetaInfo> ordered = new ArrayList<>(orderedDistinctIds.size());
        for (Long functionId : orderedDistinctIds) {
            FunctionSkillMetaInfo meta = metaById.get(functionId);
            if (meta == null) {
                continue;
            }
            // 2）仅已发布：内存过滤，不再额外 selectBatchOfId
            if (!FunctionDetailStateEnum.PUBLISHED.matches(meta.getState())) {
                continue;
            }
            ordered.add(meta);
        }
        if (ordered.size() < orderedDistinctIds.size()) {
            log.info("[general-skills] filter non-published, before={}, after={}",
                orderedDistinctIds.size(), ordered.size());
        }
        // 3）按 skill_english_name 同名消解：个人 > 企业 > 系统
        List<FunctionSkillMetaInfo> resolved = GeneralSkillsMetaMergeRules.resolveByEnglishName(ordered);
        if (resolved.size() < ordered.size()) {
            log.info("[general-skills] english_name conflict resolved, before={}, after={}",
                ordered.size(), resolved.size());
        }
        EnterpriseSkillMetaProxySupport.forceProxyUrlForEnterpriseSkills(resolved);
        return resolved;
    }

    /**
     * 规范化批量入参的 functionId 列表。
     *
     * @return 过滤 null、去重，且保留首次出现顺序（与返回 Map 的遍历顺序一致）
     */
    private static List<Long> normalizeDistinctFunctionIds(List<Long> functionIds) {
        return functionIds.stream().filter(Objects::nonNull).distinct().toList();
    }

    /**
     * 构造猪小慧 2.0 function skill meta 在 Redis 中的 key 列表（与 {@link #getFunctionSkillMetaInfo} 写入规则一致）。
     *
     * @param orderedFunctionIds 已规范化的 functionId，顺序与 MGET 入参一致
     */
    private static List<String> buildMetaCacheKeys(List<Long> orderedFunctionIds) {
        List<String> keys = new ArrayList<>(orderedFunctionIds.size());
        for (Long id : orderedFunctionIds) {
            keys.add(RedisConstants.getFunctionSkillMetaCacheKey(id));
        }
        return keys;
    }

    /**
     * 解析 Redis MGET：以反序列化后 {@link FunctionSkillMetaInfo#getFunctionId()} 为主键建临时 Map（无 id 的旧缓存
     * 视为未命中，回源后会写入 id 并命中）；再按 {@code orderedDistinctIds} 取本次请求范围内的命中项。
     *
     * @param orderedDistinctIds 本次请求的 functionId 顺序
     * @param cacheKeys          与 {@code orderedDistinctIds} 等长、与 MGET 入参顺序一致（用于与返回条数对账）
     * @param cachedList         MGET 返回值，允许为 null；元素可为 null 表示该 key 未命中
     * @return 仅含缓存命中的稀疏 Map（key=请求的 functionId）
     */
    private Map<Long, FunctionSkillMetaInfo> parseMgetMetaHitsByFunctionId(
            List<Long> orderedDistinctIds,
            List<String> cacheKeys,
            List<FunctionSkillMetaInfo> cachedList) {
        Map<Long, FunctionSkillMetaInfo> hitsByFunctionId = new HashMap<>(orderedDistinctIds.size());
        if (cachedList == null) {
            return hitsByFunctionId;
        }
        int keySize = cacheKeys.size();
        int valSize = cachedList.size();
        if (valSize != keySize) {
            log.warn("Redis MGET 返回条目数与 key 数不一致, keySize={}, valSize={}", keySize, valSize);
        }
        if (orderedDistinctIds.size() != keySize) {
            log.warn("functionId 数与缓存 key 数不一致, idSize={}, keySize={}", orderedDistinctIds.size(), keySize);
        }
        Map<Long, FunctionSkillMetaInfo> decodedByFunctionId = new HashMap<>(Math.max(16, valSize * 2));
        for (FunctionSkillMetaInfo val : cachedList) {
            if (val == null) {
                continue;
            }
            Long bodyFunctionId = val.getFunctionId();
            if (bodyFunctionId == null) {
                continue;
            }
            decodedByFunctionId.put(bodyFunctionId, val);
        }
        for (Long fid : orderedDistinctIds) {
            if (fid == null) {
                continue;
            }
            FunctionSkillMetaInfo hit = decodedByFunctionId.get(fid);
            if (hit != null) {
                hitsByFunctionId.put(fid, hit);
            }
        }
        return hitsByFunctionId;
    }

    /**
     * 批量读取 function meta 缓存：一次 MGET，再按入参顺序拆成「命中子 Map」与「未命中 id 列表」。
     *
     * @param orderedDistinctIds 已规范化的 functionId 列表
     */
    private MetaBatchCachePartition loadMetaBatchCachePartition(List<Long> orderedDistinctIds) {
        List<String> cacheKeys = buildMetaCacheKeys(orderedDistinctIds);
        List<FunctionSkillMetaInfo> cachedList = redisCache.multiGetCacheObject(cacheKeys);
        Map<Long, FunctionSkillMetaInfo> hitsByFid =
                parseMgetMetaHitsByFunctionId(orderedDistinctIds, cacheKeys, cachedList);
        // 按调用方入参顺序输出命中项，便于上游稳定遍历
        LinkedHashMap<Long, FunctionSkillMetaInfo> orderedCacheHits = new LinkedHashMap<>(orderedDistinctIds.size());
        List<Long> missIds = new ArrayList<>();
        for (Long fid : orderedDistinctIds) {
            FunctionSkillMetaInfo hit = hitsByFid.get(fid);
            // state 缺失视为不完整（历史上 serialize=false 导致 Redis 未落 state），强制回源重写
            if (hit != null && hit.getState() != null) {
                orderedCacheHits.put(fid, hit);
            } else {
                missIds.add(fid);
            }
        }
        return new MetaBatchCachePartition(orderedCacheHits, missIds);
    }

    /**
     * 为缓存未命中的 functionId 一次性预取：属性、技能绑定、数据集绑定；技能详情与数据集元信息各自合并请求。
     *
     * @param missIds 未命中缓存的 functionId（通常远小于全量）
     * @param token   数据集 ApiSet 所需 token；空则跳过数据集 HTTP，{@code datasetJsonMap} 为空 Map
     */
    private MetaBatchMissPrefetch prefetchMetaBatchMissData(List<Long> missIds, String token,
                                                            boolean loadDatasetViaApiSet) {
        List<FunctionProperty> propertyList = functionPropertyDao.selectByFunctionIds(missIds);
        Map<Long, FunctionProperty> propertyByFunctionId = new HashMap<>(Math.max(16, propertyList.size() * 2));
        for (FunctionProperty p : propertyList) {
            if (p.getFunctionId() != null) {
                propertyByFunctionId.put(p.getFunctionId(), p);
            }
        }
        // function_skill：多行结果按 function_id + sort 排序后分组为「每功能有序 skillId 列表」
        List<FunctionSkill> skillRows = functionSkillDao.selectByFunctionIdsOrderBySort(missIds);
        Map<Long, List<Long>> functionToSkillIds = new LinkedHashMap<>();
        for (Long id : missIds) {
            functionToSkillIds.put(id, new ArrayList<>());
        }
        for (FunctionSkill row : skillRows) {
            if (row.getFunctionId() == null || row.getSkillId() == null) {
                continue;
            }
            functionToSkillIds.computeIfAbsent(row.getFunctionId(), k -> new ArrayList<>()).add(row.getSkillId());
        }
        // skill_detail：全量 skillId 去重后只查一次，供各 function 复用 inner json
        List<Long> distinctSkillIds =
                skillRows.stream().map(FunctionSkill::getSkillId).filter(Objects::nonNull).distinct().toList();
        Map<Long, JSONObject> skillJsonMap =
                distinctSkillIds.isEmpty()
                        ? Collections.emptyMap()
                        : skillDetailService.getSkillDetailInnerJsonMapByIds(distinctSkillIds, false);
        // 数据集绑定：Redis MGET + 未命中批量 DB，与单条 loadDatasetBindingsFromCacheOrDb 语义一致
        Map<Long, List<FunctionExternalBinding>> bindingsByFunction =
                functionExternalBindingService.loadDatasetBindingsByFunctionIdsFromCacheOrDb(missIds);
        List<FunctionExternalBinding> allBindings = new ArrayList<>();
        for (Long id : missIds) {
            allBindings.addAll(bindingsByFunction.getOrDefault(id, List.of()));
        }
        // external_id 合并去重后一次拉 ApiSet，后续按各 function 绑定顺序从 Map 取片段
        Map<String, JSONObject> datasetJsonMap;
        if (StringUtils.isBlank(token) || !loadDatasetViaApiSet) {
            datasetJsonMap = Collections.emptyMap();
        } else {
            LinkedHashSet<String> mergedDatasetIds = new LinkedHashSet<>();
            for (FunctionExternalBinding b : allBindings) {
                if (StringUtils.isNotBlank(b.getExternalId())) {
                    mergedDatasetIds.add(b.getExternalId().trim());
                }
            }
            datasetJsonMap =
                    mergedDatasetIds.isEmpty()
                            ? Collections.emptyMap()
                            : apiSetClient.getDatasetMetaInnerJsonMapByIds(new ArrayList<>(mergedDatasetIds), token);
        }
        Map<Long, FunctionDetail> functionDetailByFunctionId = new LinkedHashMap<>();
        for (Long id : missIds) {
            functionDetailByFunctionId.put(id, null);
        }
        List<FunctionDetail> detailRows = functionDetailDao.selectBatchOfId(missIds);
        if (!CollectionUtils.isEmpty(detailRows)) {
            for (FunctionDetail d : detailRows) {
                if (d.getId() != null) {
                    functionDetailByFunctionId.put(d.getId(), d);
                }
            }
        }
        return new MetaBatchMissPrefetch(
                propertyByFunctionId,
                functionToSkillIds,
                skillJsonMap,
                bindingsByFunction,
                datasetJsonMap,
                functionDetailByFunctionId);
    }

    /**
     * 批量 meta：Redis 层一次 MGET 后的拆分结果。
     *
     * @param orderedCacheHits 仅含缓存命中项，key 顺序与本次请求的 functionId 顺序一致
     * @param missIds          需回源（DB/HTTP）的 functionId，顺序与请求一致
     */
    private record MetaBatchCachePartition(
            Map<Long, FunctionSkillMetaInfo> orderedCacheHits, List<Long> missIds) {}

    /**
     * 缓存未命中时，{@link #prefetchMetaBatchMissData} 的一次性查询结果，供 {@link #assembleFunctionSkillMetaFromBatch} 消费。
     *
     * @param propertyByFunctionId functionId → 功能属性（无行则无 key）
     * @param functionToSkillIds   functionId → 已绑定 skillId 列表（与 sort 一致；无绑定则为空列表）
     * @param skillJsonMap         skillId → 猪小慧渠道 inner json 片段
     * @param bindingsByFunction   functionId → 数据集绑定行列表
     * @param datasetJsonMap       数据集 external_id（trim）→ inner json；无 token 或未请求时为 empty
     */
    private record MetaBatchMissPrefetch(
            Map<Long, FunctionProperty> propertyByFunctionId,
            Map<Long, List<Long>> functionToSkillIds,
            Map<Long, JSONObject> skillJsonMap,
            Map<Long, List<FunctionExternalBinding>> bindingsByFunction,
            Map<String, JSONObject> datasetJsonMap,
            Map<Long, FunctionDetail> functionDetailByFunctionId) {}

    /**
     * 构造「无属性/无数据」时的默认 {@link FunctionSkillMetaInfo}，与 {@link #getFunctionSkill(Long, String)} 初始态一致。
     */
    private FunctionSkillMetaInfo newEmptyFunctionSkillMetaInfo() {
        FunctionSkillMetaInfo meta = new FunctionSkillMetaInfo();
        meta.setSkillExecuteType(1);
        meta.setResourceBindType(ResourceBindTypeEnum.TOOL_ONLY.getCode());
        meta.setSkillMetaList(new JSONArray());
        meta.setDatasetMetaList(new JSONArray());
        return meta;
    }

    /**
     * 写入 function_detail 侧下发字段；仅在缓存 miss 回源写入 Redis 前调用。
     * 命中后直接使用基础块内字段；主档变更由 {@link com.nxin.chatbot.digital.service.CacheManageService#evictFunctionDetailWriteCaches} 失效。
     */
    private void applyFunctionDetailFields(FunctionSkillMetaInfo meta, FunctionDetail functionDetail) {
        if (meta == null) {
            return;
        }
        applyResourceBindType(meta, functionDetail == null ? null : functionDetail.getResourceBindType());
        if (functionDetail == null) {
            meta.setSkillPrompt(null);
            meta.setVersionType(null);
            meta.setSkillEnglishName(null);
            meta.setSkillChineseName(null);
            meta.setOwnerType(null);
            meta.setOwnerId(null);
            meta.setState(null);
            return;
        }
        meta.setSkillPrompt(functionDetail.getPrompt());
        meta.setVersionType(functionDetail.getVersionType());
        meta.setSkillEnglishName(functionDetail.getEnglishName());
        meta.setSkillChineseName(functionDetail.getName());
        meta.setOwnerType(functionDetail.getOwnerType());
        meta.setOwnerId(functionDetail.getOwnerId());
        meta.setState(functionDetail.getState());
    }

    private void applyFunctionDetailFields(FunctionSkillMetaInfo meta, Long functionId) {
        if (meta == null || functionId == null) {
            return;
        }
        applyFunctionDetailFields(meta, functionDetailDao.selectByPrimaryKey(functionId));
    }

    /**
     * 写入下发类型并按类型裁剪列表（与 {@code function_detail.resource_bind_type} 一致）。
     */
    private void applyResourceBindType(FunctionSkillMetaInfo meta, Integer rawBindTypeFromDb) {
        ResourceBindTypeEnum t = ResourceBindTypeEnum.resolve(rawBindTypeFromDb);
        meta.setResourceBindType(t.getCode());
        if (t == ResourceBindTypeEnum.TOOL_ONLY) {
            meta.setDatasetMetaList(new JSONArray());
        } else if (t == ResourceBindTypeEnum.DATASET_ONLY) {
            meta.setSkillMetaList(new JSONArray());
        }
    }

    /**
     * 与 {@link #getFunctionSkill(Long, String)} 等价拼装；字段均由 {@link #prefetchMetaBatchMissData} 预取传入。
     * <p>数据集：优先用 {@code datasetJsonMap} 按绑定顺序组装；Map 为空时回退
     * {@link ApiSetClient#getDatasetMetaListForSkillMetabase}（与旧单条路径一致，含批量拉取失败场景）。</p>
     *
     * @param functionId       当前功能 id
     * @param functionProperty 功能属性，null 时返回默认空 meta
     * @param orderedSkillIds  已按 sort 排好的 skillId 列表
     * @param skillJsonMap     skillId → inner json；可为 empty
     * @param bindings         本功能数据集绑定列表
     * @param datasetJsonMap   external_id → inner json；无 token 时为 empty
     * @param token            数据集请求用 token
     */
    private FunctionSkillMetaInfo assembleFunctionSkillMetaFromBatch(
            Long functionId,
            FunctionProperty functionProperty,
            List<Long> orderedSkillIds,
            Map<Long, JSONObject> skillJsonMap,
            List<FunctionExternalBinding> bindings,
            Map<String, JSONObject> datasetJsonMap,
            String token,
            boolean loadDatasetViaApiSet) {
        FunctionSkillMetaInfo meta = newEmptyFunctionSkillMetaInfo();
        meta.setFunctionId(functionId);
        if (functionProperty == null) {
            log.warn("获取数字人function skill meta info,functionProperty不存在,functionId:{}", functionId);
            return meta;
        }
        Integer skillExecuteType = functionProperty.getSkillExecuteType();
        meta.setSkillExecuteType(skillExecuteType == null ? 1 : skillExecuteType);
        // 按 function_skill.sort 顺序从预取 Map 取 inner json；详情缺失则跳过该项
        JSONArray skillMetaList = new JSONArray();
        if (!CollectionUtils.isEmpty(orderedSkillIds) && skillJsonMap != null) {
            for (Long skillId : orderedSkillIds) {
                JSONObject fragment = skillJsonMap.get(skillId);
                if (fragment != null) {
                    skillMetaList.add(fragment);
                }
            }
        }
        meta.setSkillMetaList(skillMetaList);
        meta.setFunctionId(functionProperty.getFunctionId());
        if (StringUtils.isBlank(token) || !loadDatasetViaApiSet) {
            if (!loadDatasetViaApiSet && StringUtils.isNotBlank(token)) {
                log.debug("legacy permission: skip ApiSet in assemble batch, functionId={}", functionId);
            } else if (StringUtils.isBlank(token)) {
                log.warn("fillBindingDatasetList() token为空,functionId:{}", functionId);
            }
            return meta;
        }
        if (CollectionUtils.isEmpty(bindings)) {
            log.warn("fillBindingDatasetList() 没有绑定数据集,functionId:{}", functionId);
            meta.setDatasetMetaList(new JSONArray());
            return meta;
        }
        JSONArray datasetMetaList;
        // 批量路径已拉到全量 dataset → 按本 function 绑定 external_id 顺序过滤子集
        if (datasetJsonMap != null && !datasetJsonMap.isEmpty()) {
            datasetMetaList = new JSONArray();
            for (FunctionExternalBinding b : bindings) {
                if (StringUtils.isBlank(b.getExternalId())) {
                    continue;
                }
                JSONObject jo = datasetJsonMap.get(b.getExternalId().trim());
                if (jo != null) {
                    datasetMetaList.add(jo);
                }
            }
        } else {
            List<String> datasetIdList = bindings.stream().map(FunctionExternalBinding::getExternalId).toList();
            datasetMetaList = apiSetClient.getDatasetMetaListForSkillMetabase(datasetIdList, token);
        }
        meta.setDatasetMetaList(datasetMetaList);
        return meta;
    }

    /**
     * Redis 基础块拷贝（不含 {@code dataset_meta_list}，与 {@link RedisConstants#FUNCTION_Skill_META} 写入形态一致）。
     */
    @NotNull
    private static FunctionSkillMetaInfo cloneBaseMetaForRedis(FunctionSkillMetaInfo source) {
        FunctionSkillMetaInfo m = new FunctionSkillMetaInfo();
        m.setFunctionId(source.getFunctionId());
        m.setSkillExecuteType(source.getSkillExecuteType());
        m.setResourceBindType(
                source.getResourceBindType() == null
                        ? ResourceBindTypeEnum.TOOL_ONLY.getCode()
                        : source.getResourceBindType());
        m.setSkillPrompt(source.getSkillPrompt());
        m.setVersionType(source.getVersionType());
        m.setSkillEnglishName(source.getSkillEnglishName());
        m.setSkillChineseName(source.getSkillChineseName());
        m.setOwnerType(source.getOwnerType());
        m.setOwnerId(source.getOwnerId());
        m.setState(source.getState());
        if (source.getSkillMetaList() == null) {
            m.setSkillMetaList(new JSONArray());
        } else {
            m.setSkillMetaList(new JSONArray(source.getSkillMetaList()));
        }
        m.setDatasetMetaList(new JSONArray());
        return m;
    }

    /** 写入 Redis 基础块：先补齐 function_detail 侧字段，再按 v5 结构落库。 */
    private void saveFunctionSkillMetaBaseCache(Long functionId, FunctionSkillMetaInfo base) {
        saveFunctionSkillMetaBaseCache(functionId, base, null);
    }

    private void saveFunctionSkillMetaBaseCache(Long functionId, FunctionSkillMetaInfo base, FunctionDetail functionDetail) {
        if (functionId == null || base == null) {
            return;
        }
        if (functionDetail != null) {
            applyFunctionDetailFields(base, functionDetail);
        } else {
            applyFunctionDetailFields(base, functionId);
        }
        redisCache.setCacheObject(
                RedisConstants.getFunctionSkillMetaCacheKey(functionId),
                cloneBaseMetaForRedis(base),
                META_CACHE_TTL_MINUTES,
                TimeUnit.MINUTES);
    }

    /**
     * 按绑定顺序组装 dataset_meta_list；优先使用已预取的 Map，否则在 token 非空时走 ApiSet 列表接口。
     */
    @NotNull
    private JSONArray buildDatasetMetaListOrdered(
            List<FunctionExternalBinding> bindings,
            Map<String, JSONObject> datasetJsonMap,
            String token) {
        if (CollectionUtils.isEmpty(bindings)) {
            return new JSONArray();
        }
        if (datasetJsonMap != null && !datasetJsonMap.isEmpty()) {
            JSONArray datasetMetaList = new JSONArray();
            for (FunctionExternalBinding b : bindings) {
                if (StringUtils.isBlank(b.getExternalId())) {
                    continue;
                }
                JSONObject jo = datasetJsonMap.get(b.getExternalId().trim());
                if (jo != null) {
                    datasetMetaList.add(jo);
                }
            }
            return datasetMetaList;
        }
        if (StringUtils.isBlank(token)) {
            return new JSONArray();
        }
        List<String> datasetIdList =
                bindings.stream()
                        .map(FunctionExternalBinding::getExternalId)
                        .filter(StringUtils::isNotBlank)
                        .map(String::trim)
                        .toList();
        return apiSetClient.getDatasetMetaListForSkillMetabase(datasetIdList, token);
    }

    /**
     * 批量场景下仅 Redis 命中了「基础块」的 function，需补拉 dataset_meta_list（与单条有 token 路径一致）。
     */
    private void mergeDatasetMetaForCacheHits(
            Map<Long, FunctionSkillMetaInfo> result, Set<Long> hitFunctionIds, String token) {
        if (CollectionUtils.isEmpty(hitFunctionIds) || StringUtils.isBlank(token)) {
            return;
        }
        List<Long> fidList = new ArrayList<>(hitFunctionIds);
        Map<Long, List<FunctionExternalBinding>> byF =
                functionExternalBindingService.loadDatasetBindingsByFunctionIdsFromCacheOrDb(fidList);
        LinkedHashSet<String> merged = new LinkedHashSet<>();
        for (Long fid : fidList) {
            for (FunctionExternalBinding b : byF.getOrDefault(fid, List.of())) {
                if (StringUtils.isNotBlank(b.getExternalId())) {
                    merged.add(b.getExternalId().trim());
                }
            }
        }
        Map<String, JSONObject> datasetJsonMap =
                merged.isEmpty()
                        ? Collections.emptyMap()
                        : apiSetClient.getDatasetMetaInnerJsonMapByIds(new ArrayList<>(merged), token);
        for (Long fid : fidList) {
            FunctionSkillMetaInfo meta = result.get(fid);
            if (meta == null) {
                continue;
            }
            meta.setDatasetMetaList(
                    buildDatasetMetaListOrdered(byF.getOrDefault(fid, List.of()), datasetJsonMap, token));
        }
    }

    @NotNull
    private FunctionSkillMetaInfo getFunctionToolMetaInfo(Long functionId) {
        FunctionSkillMetaInfo meta = new FunctionSkillMetaInfo();
        meta.setFunctionId(functionId);
        meta.setSkillExecuteType(1);
        meta.setSkillMetaList(new JSONArray());
        meta.setDatasetMetaList(new JSONArray());
        FunctionProperty functionProperty = functionPropertyDao.selectByFunctionId(functionId);
        if (functionProperty == null) {
            log.warn("获取数字人function skill meta info,functionProperty不存在,functionId:{}", functionId);
            return meta;
        }
        Integer skillExecuteType = functionProperty.getSkillExecuteType();
        meta.setSkillExecuteType(skillExecuteType == null ? 1 : skillExecuteType);
        meta.setSkillMetaList(buildSkillMetaList(functionId));
        return meta;
    }

    /**
     * 步骤一：按 function_skill 绑定与技能详情组装 skill_meta_list（猪小慧 2.0 渠道用的 json 片段列表）。
     */
    private JSONArray buildSkillMetaList(Long functionId) {
        List<Long> skillIdList = functionSkillDao.selectFunctionSkillIdList(functionId);
        if (CollectionUtils.isEmpty(skillIdList)) {
            return new JSONArray();
        }
        JSONArray list = skillDetailService.getSkillDetailMetaByIdList(skillIdList);
        if (list == null || list.isEmpty()) {
            return new JSONArray();
        }
        JSONArray res = new JSONArray(list.size());
        for (int i = 0; i < list.size(); i++) {
            res.add(list.getJSONObject(i).getJSONObject("json"));
        }
        return res;
    }


    @Override
    public List<FunctionSkillsVo> getFunctionBoundSkillList(Long functionId, List<Integer> skillTypeList) {
        return functionSkillDao.selectSkillsListByFunctionId(functionId, skillTypeList);
    }

    /**
     * 删除给猪小慧2.0的功能缓存
     * @param functionId
     */
    private void deleteFunctionSkillMetaInfoCache(Long functionId) {
        String cacheKey = RedisConstants.getFunctionSkillMetaCacheKey(functionId);
        redisCache.deleteObject(cacheKey);
    }

}
