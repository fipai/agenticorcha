package com.nxin.chatbot.digital.service.impl.function;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.nxin.chatbot.common.client.ApiSetClient;
import com.nxin.chatbot.common.constants.ConstantsSystem;
import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.digital.enums.FunctionBindTypeEnum;
import com.nxin.chatbot.digital.dao.FunctionDetailDao;
import com.nxin.chatbot.digital.dao.FunctionExternalBindingDao;
import com.nxin.chatbot.digital.domain.function.FunctionDetail;
import com.nxin.chatbot.digital.domain.function.FunctionExternalBinding;
import com.nxin.chatbot.digital.domain.function.FunctionExternalBindingParam;
import com.nxin.chatbot.digital.event.FunctionChangedEventPublisher;
import com.nxin.chatbot.digital.vo.FunctionExternalBindingActiveVo;
import com.nxin.chatbot.digital.service.CacheManageService;
import com.nxin.chatbot.digital.service.function.FunctionDetailService;
import com.nxin.chatbot.digital.service.function.FunctionExternalBindingService;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

/**
 * 功能外部绑定：整体替换时对该类型有效行逻辑删；按 id 单项删除为物理删除；数据集绑定变更时删除 {@link RedisConstants#FUNCTION_Skill_META} 与
 * {@link RedisConstants#FUNCTION_DATASET_BINDING_LIST} 对应 functionId 缓存（值为 {@link com.alibaba.fastjson2.JSONArray}，元素为绑定对象 JSON）。
 * 按 externalId 反查（如 UniSphere）使用 {@link RedisConstants#FUNCTION_EXTERNAL_ACTIVE_BINDING_BY_EXT} 单条 JSON 短缓存
 * （{@link FunctionExternalBindingActiveVo}，兼容历史扁平绑定 JSON），写库后须 {@link #evictActiveBindingCacheForExternalId}；
 * 功能主档更新时须 {@link #evictActiveBindingCacheForFunctionId}。
 */
@Service
@Slf4j
public class FunctionExternalBindingServiceImpl implements FunctionExternalBindingService {

    /** 与猪小慧 function skill meta 短缓存同级；正确性以绑定写路径主动删除为主。 */
    private static final long DATASET_BINDING_CACHE_TTL_MINUTES = 30L;

    /**
     * 按 externalId 反查绑定的单条缓存 TTL（秒），与架构权限用户技能树短缓存量级一致；变更依赖写路径 {@link #evictActiveBindingCacheForExternalId}。
     */
    private static final long EXTERNAL_BINDING_BY_EXT_CACHE_TTL_SECONDS = 3600L;

    /** 与 {@code selectActiveMapByExternalIdsAndBindingType} 排序一致，用于多行合并为 functionId → 行。 */
    private static final Comparator<FunctionExternalBinding> ACTIVE_EXT_BINDING_SQL_ORDER =
        Comparator.comparing(FunctionExternalBinding::getFunctionId, Comparator.nullsLast(Long::compareTo))
            .thenComparing(FunctionExternalBinding::getSort, Comparator.nullsLast(Integer::compareTo))
            .thenComparing(FunctionExternalBinding::getId, Comparator.nullsLast(Long::compareTo));

    /** 按内嵌 {@link FunctionExternalBinding} 与 {@link #ACTIVE_EXT_BINDING_SQL_ORDER} 一致排序。 */
    private static final Comparator<FunctionExternalBindingActiveVo> ACTIVE_VO_ORDER =
        Comparator.comparing(FunctionExternalBindingActiveVo::getBinding,
            Comparator.nullsLast(ACTIVE_EXT_BINDING_SQL_ORDER));

    /** 与表 function_external_binding.external_id 一致 */
    private static final int MAX_EXTERNAL_ID_LENGTH = 128;
    /** 与表 function_external_binding.remark 一致 */
    private static final int MAX_REMARK_LENGTH = 255;

    @Resource
    private FunctionExternalBindingDao functionExternalBindingDao;

    @Resource
    private FunctionDetailDao functionDetailDao;

    @Resource
    private FunctionDetailService functionDetailService;

    @Resource
    private RedisCache redisCache;

    @Resource
    private ApiSetClient apiSetClient;

    @Resource
    private FunctionChangedEventPublisher functionChangedEventPublisher;

    @Lazy
    @Resource
    private CacheManageService cacheManageService;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysResult<?> replaceBindings(FunctionExternalBindingParam param, Long userId) {
        Long functionId = param.getFunctionId();
        if (functionId == null) {
            return SysResult.fail("functionId不能为空");
        }
        Byte bindingType = resolveBindingType(param.getBindingType());
        FunctionDetail functionDetail = functionDetailDao.selectByPrimaryKey(functionId);
        if (functionDetail == null) {
            log.warn("功能不存在,functionId:{}", functionId);
            return SysResult.fail("功能不存在");
        }
        String syncErr = functionDetailService.syncResourceBindTypeBeforeBinding(functionId, param.getResourceBindType(), userId);
        if (syncErr != null) {
            return SysResult.fail(syncErr);
        }
        List<FunctionExternalBinding> bindingList = param.getBindingList();
        List<FunctionExternalBinding> previousActive =
                functionExternalBindingDao.selectActiveListByFunctionIdAndBindingType(functionId, bindingType);
        Set<String> datasetIdsToEvict = new HashSet<>();
        for (FunctionExternalBinding p : previousActive) {
            if (StringUtils.hasText(p.getExternalId())) {
                datasetIdsToEvict.add(p.getExternalId().trim());
            }
        }
        if (!CollectionUtils.isEmpty(bindingList)) {
            Set<String> seen = new HashSet<>();
            for (FunctionExternalBinding item : bindingList) {
                String ext = item.getExternalId() == null ? "" : item.getExternalId().trim();
                if (!StringUtils.hasText(ext)) {
                    return SysResult.fail("externalId不能为空");
                }
                if (ext.length() > MAX_EXTERNAL_ID_LENGTH) {
                    return SysResult.fail("externalId长度不能超过" + MAX_EXTERNAL_ID_LENGTH);
                }
                String remarkRaw = item.getRemark() == null ? "" : item.getRemark();
                if (Objects.equals(bindingType, ConstantsSystem.FUNCTION_EXTERNAL_BINDING_TYPE_DATASET)) {
                    String remarkTrimmed = remarkRaw.trim();
                    if (!StringUtils.hasText(remarkTrimmed)) {
                        return SysResult.fail("名称不能为空");
                    }
                    if (remarkTrimmed.length() > MAX_REMARK_LENGTH) {
                        return SysResult.fail("名称长度不能超过" + MAX_REMARK_LENGTH);
                    }
                } else if (remarkRaw.length() > MAX_REMARK_LENGTH) {
                    return SysResult.fail("remark长度不能超过" + MAX_REMARK_LENGTH);
                }
                if (!seen.add(ext)) {
                    return SysResult.fail("同一请求中 externalId 重复: " + ext);
                }
            }
        }
        functionExternalBindingDao.deleteAllByFunctionIdAndBindingType(functionId, bindingType);
        if (!CollectionUtils.isEmpty(bindingList)) {
            for (int i = 0; i < bindingList.size(); i++) {
                FunctionExternalBinding item = bindingList.get(i);
                item.setFunctionId(functionId);
                item.setBindingType(bindingType);
                item.setExternalId(item.getExternalId().trim());
                item.setSort(i + 1);
                if (Objects.equals(bindingType, ConstantsSystem.FUNCTION_EXTERNAL_BINDING_TYPE_DATASET)) {
                    String r = item.getRemark() == null ? "" : item.getRemark().trim();
                    item.setRemark(r);
                } else {
                    item.setRemark(item.getRemark() == null ? "" : item.getRemark());
                }
                item.setStatus(ConstantsSystem.FUNCTION_EXTERNAL_BINDING_STATUS_NORMAL);
                item.setCreateBy(userId);
                item.setUpdateBy(userId);
            }
            functionExternalBindingDao.batchInsert(bindingList);
            for (FunctionExternalBinding item : bindingList) {
                if (StringUtils.hasText(item.getExternalId())) {
                    datasetIdsToEvict.add(item.getExternalId().trim());
                }
            }
        }
        deleteFunctionSkillMetaInfoCache(functionId);
        if (Objects.equals(bindingType, ConstantsSystem.FUNCTION_EXTERNAL_BINDING_TYPE_DATASET)) {
            apiSetClient.deleteDatasetMetabaseItemCacheForIds(datasetIdsToEvict);
        }
        // 按 externalId 反查缓存失效（各类型独立 key）
        for (String ext : datasetIdsToEvict) {
            if (StringUtils.hasText(ext)) {
                evictActiveBindingCacheForExternalId(bindingType, ext.trim());
            }
        }
        evictPortalCategoryCachesIfPermissionBinding(bindingType);
        functionChangedEventPublisher.publishChanged(functionId);
        return SysResult.success("保存成功");
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysResult<?> addBinding(FunctionExternalBinding binding, Long userId) {
        if (binding.getFunctionId() == null) {
            return SysResult.fail("functionId不能为空");
        }
        Byte bindingType = resolveBindingType(binding.getBindingType());
        String externalId = binding.getExternalId() == null ? "" : binding.getExternalId().trim();
        if (!StringUtils.hasText(externalId)) {
            return SysResult.fail("externalId不能为空");
        }
        if (externalId.length() > MAX_EXTERNAL_ID_LENGTH) {
            return SysResult.fail("externalId长度不能超过" + MAX_EXTERNAL_ID_LENGTH);
        }
        String remarkIn = binding.getRemark() == null ? "" : binding.getRemark();
        if (Objects.equals(bindingType, ConstantsSystem.FUNCTION_EXTERNAL_BINDING_TYPE_DATASET)) {
            remarkIn = remarkIn.trim();
            if (!StringUtils.hasText(remarkIn)) {
                return SysResult.fail("名称不能为空");
            }
            if (remarkIn.length() > MAX_REMARK_LENGTH) {
                return SysResult.fail("名称长度不能超过" + MAX_REMARK_LENGTH);
            }
        } else if (remarkIn.length() > MAX_REMARK_LENGTH) {
            return SysResult.fail("remark长度不能超过" + MAX_REMARK_LENGTH);
        }
        String syncErr = functionDetailService.syncResourceBindTypeBeforeBinding(
                binding.getFunctionId(), binding.getResourceBindType(), userId);
        if (syncErr != null) {
            return SysResult.fail(syncErr);
        }
        FunctionDetail functionDetail = functionDetailDao.selectByPrimaryKey(binding.getFunctionId());
        if (functionDetail == null) {
            log.warn("功能不存在,functionId:{}", binding.getFunctionId());
            return SysResult.fail("功能不存在");
        }
        FunctionExternalBinding exists = functionExternalBindingDao.selectActiveByFunctionTypeAndExternalId(
                binding.getFunctionId(), bindingType, externalId);
        if (exists != null) {
            return SysResult.fail("已存在相同绑定，请勿重复添加");
        }
        functionExternalBindingDao.deleteByFunctionIdBindingTypeExternalId(binding.getFunctionId(), bindingType, externalId);
        Integer maxSort = functionExternalBindingDao.getMaxSort(binding.getFunctionId(), bindingType);
        binding.setBindingType(bindingType);
        binding.setExternalId(externalId);
        binding.setSort(maxSort == null ? 1 : maxSort + 1);
        if (Objects.equals(bindingType, ConstantsSystem.FUNCTION_EXTERNAL_BINDING_TYPE_DATASET)) {
            binding.setRemark(remarkIn);
        } else {
            binding.setRemark(binding.getRemark() == null ? "" : binding.getRemark());
        }
        binding.setStatus(ConstantsSystem.FUNCTION_EXTERNAL_BINDING_STATUS_NORMAL);
        binding.setCreateBy(userId);
        binding.setUpdateBy(userId);
        functionExternalBindingDao.insertSelective(binding);
        deleteFunctionSkillMetaInfoCache(binding.getFunctionId());
        evictActiveBindingCacheForExternalId(bindingType, externalId);
        evictPortalCategoryCachesIfPermissionBinding(bindingType);
        if (Objects.equals(bindingType, ConstantsSystem.FUNCTION_EXTERNAL_BINDING_TYPE_DATASET)) {
            apiSetClient.deleteDatasetMetabaseItemCacheForIds(List.of(externalId));
            functionChangedEventPublisher.publishChanged(binding.getFunctionId());
        }
        return SysResult.success("新增成功");
    }

    @Override
    @SuppressWarnings("unused")
    public SysResult<?> deleteById(Long id, Long userId) {
        if (id == null) {
            return SysResult.fail("id不能为空");
        }
        FunctionExternalBinding row = functionExternalBindingDao.selectByPrimaryKey(id);
        if (row == null) {
            return SysResult.fail("记录不存在");
        }
        Long functionId = row.getFunctionId();
        int n = functionExternalBindingDao.deleteByPrimaryKey(id);
        if (n == 0) {
            return SysResult.fail("删除失败");
        }
        deleteFunctionSkillMetaInfoCache(functionId);
        if (StringUtils.hasText(row.getExternalId())) {
            evictActiveBindingCacheForExternalId(row.getBindingType(), row.getExternalId().trim());
        }
        evictPortalCategoryCachesIfPermissionBinding(row.getBindingType());
        if (Objects.equals(row.getBindingType(), ConstantsSystem.FUNCTION_EXTERNAL_BINDING_TYPE_DATASET)
                && StringUtils.hasText(row.getExternalId())) {
            apiSetClient.deleteDatasetMetabaseItemCacheForIds(List.of(row.getExternalId().trim()));
            functionChangedEventPublisher.publishChanged(functionId);
        }
        return SysResult.success("删除成功");
    }

    @Override
    public List<FunctionExternalBinding> listActive(Long functionId, Byte bindingType) {
        if (functionId == null) {
            return List.of();
        }
        if (bindingType != null) {
            return functionExternalBindingDao.selectActiveListByFunctionIdAndBindingType(functionId, bindingType);
        }
        return functionExternalBindingDao.selectActiveListByFunctionId(functionId);
    }

    @Override
    public Set<Long> findFunctionIdsWithActiveBinding(Collection<Long> functionIds, byte bindingType) {
        if (CollectionUtils.isEmpty(functionIds)) {
            return Collections.emptySet();
        }
        List<Long> idList = functionIds.stream().filter(Objects::nonNull).distinct().toList();
        if (idList.isEmpty()) {
            return Collections.emptySet();
        }
        List<FunctionExternalBinding> rows =
            functionExternalBindingDao.selectActiveListByFunctionIdsAndBindingType(idList, bindingType);
        if (CollectionUtils.isEmpty(rows)) {
            return Collections.emptySet();
        }
        return rows.stream()
            .map(FunctionExternalBinding::getFunctionId)
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());
    }

    @Override
    public List<FunctionExternalBinding> loadDatasetBindingsFromCacheOrDb(Long functionId) {
        List<FunctionExternalBinding> decoded =
                parseDatasetBindingsFromRedisCache(redisCache.getCacheObject(datasetBindingListCacheKey(functionId)));
        if (decoded != null) {
            return decoded;
        }
        List<FunctionExternalBinding> fromDb = selectActiveDatasetBindingsFromDb(functionId);
        JSONArray snapshotJson = bindingsToJsonArray(fromDb);
        redisCache.setCacheObject(
                datasetBindingListCacheKey(functionId),
                snapshotJson,
                DATASET_BINDING_CACHE_TTL_MINUTES,
                TimeUnit.MINUTES);
        return CollectionUtils.isEmpty(fromDb) ? List.of() : new ArrayList<>(fromDb);
    }

    @Override
    public Map<Long, List<FunctionExternalBinding>> loadDatasetBindingsByFunctionIdsFromCacheOrDb(
            List<Long> orderedFunctionIds) {
        if (CollectionUtils.isEmpty(orderedFunctionIds)) {
            return Collections.emptyMap();
        }
        List<String> keys = new ArrayList<>(orderedFunctionIds.size());
        for (Long id : orderedFunctionIds) {
            keys.add(datasetBindingListCacheKey(id));
        }
        List<?> cachedSlices = redisCache.multiGetCacheObject(keys);
        Map<Long, List<FunctionExternalBinding>> byF = new LinkedHashMap<>(orderedFunctionIds.size());
        List<Long> missIds = new ArrayList<>();
        for (int i = 0; i < orderedFunctionIds.size(); i++) {
            Long fid = orderedFunctionIds.get(i);
            Object raw = cachedSlices != null && i < cachedSlices.size() ? cachedSlices.get(i) : null;
            List<FunctionExternalBinding> decoded = parseDatasetBindingsFromRedisCache(raw);
            if (decoded != null) {
                byF.put(fid, decoded);
            } else {
                missIds.add(fid);
            }
        }
        if (!missIds.isEmpty()) {
            List<FunctionExternalBinding> rows = selectActiveDatasetBindingsFromDbByFunctionIds(missIds);
            Map<Long, List<FunctionExternalBinding>> loaded =
                    rows.stream()
                            .filter(b -> b.getFunctionId() != null)
                            .collect(
                                    Collectors.groupingBy(
                                            FunctionExternalBinding::getFunctionId,
                                            LinkedHashMap::new,
                                            Collectors.toList()));
            for (Long fid : missIds) {
                List<FunctionExternalBinding> slice = loaded.getOrDefault(fid, List.of());
                redisCache.setCacheObject(
                        datasetBindingListCacheKey(fid),
                        bindingsToJsonArray(slice),
                        DATASET_BINDING_CACHE_TTL_MINUTES,
                        TimeUnit.MINUTES);
                byF.put(fid, slice);
            }
        }
        return byF;
    }

    @Override
    public Map<Long, FunctionExternalBindingActiveVo> loadActiveMapByExternalIdsFromCacheOrDb(Collection<String> externalIds, byte bindingType) {
        if (CollectionUtils.isEmpty(externalIds)) {
            return Collections.emptyMap();
        }
        // 去重且保持首次出现顺序，与 MGET 键顺序一致
        LinkedHashSet<String> deduped = new LinkedHashSet<>();
        for (String raw : externalIds) {
            if (StringUtils.hasText(raw)) {
                deduped.add(raw.trim());
            }
        }
        if (deduped.isEmpty()) {
            return Collections.emptyMap();
        }
        List<String> dedupedList = new ArrayList<>(deduped);
        // 1. Redis MGET：单 externalId 一条 JSON 字符串（新形态为 {@link FunctionExternalBindingActiveVo}，兼容历史纯绑定 JSON）
        List<String> keys = new ArrayList<>(dedupedList.size());
        for (String eid : dedupedList) {
            keys.add(RedisConstants.getFunctionExternalActiveBindingByExtCacheKey(bindingType, eid));
        }
        List<?> cachedSlice = redisCache.multiGetCacheObject(keys);
        Map<String, FunctionExternalBindingActiveVo> extToVo = new HashMap<>(dedupedList.size());
        // MGET 只负责批量取回；是否命中以「缓存反序列化后的 externalId」为准，不依赖返回值下标与 keys 顺序严格对齐（契约虽一致，避免隐式耦合）
        if (cachedSlice != null) {
            for (Object raw : cachedSlice) {
                FunctionExternalBindingActiveVo hit = parseSingleActiveVoFromCache(raw);
                if (!isUsableActiveBindingCacheHit(hit)) {
                    evictStaleActiveBindingCacheIfPresent(hit, bindingType);
                    continue;
                }
                extToVo.put(hit.getBinding().getExternalId().trim(), hit);
            }
        }
        List<String> misses = new ArrayList<>();
        for (String eid : dedupedList) {
            if (!extToVo.containsKey(eid)) {
                misses.add(eid);
            }
        }
        // 2. 未命中合并查库（联查 function_detail）并逐条回写缓存（无行则不缓存，下次仍回源）
        if (!misses.isEmpty()) {
            List<FunctionExternalBindingActiveVo> rows =
                functionExternalBindingDao.selectActiveListWithDetailByExternalIdsAndBindingType(misses, bindingType);
            for (FunctionExternalBindingActiveVo row : rows) {
                if (row.getBinding() == null || row.getBinding().getExternalId() == null
                    || !StringUtils.hasText(row.getBinding().getExternalId())
                    || !StringUtils.hasText(row.getEnglishName())) {
                    continue;
                }
                String k = row.getBinding().getExternalId().trim();
                extToVo.put(k, row);
                redisCache.setCacheObject(
                    RedisConstants.getFunctionExternalActiveBindingByExtCacheKey(bindingType, k),
                    JSON.toJSONString(row),
                    EXTERNAL_BINDING_BY_EXT_CACHE_TTL_SECONDS,
                    TimeUnit.SECONDS);
            }
        }
        // 3. 合并为 function_id → VO（同 function 多行时保留 SQL 序最后一条）
        List<FunctionExternalBindingActiveVo> merged = new ArrayList<>(extToVo.values());
        merged.sort(ACTIVE_VO_ORDER);
        Map<Long, FunctionExternalBindingActiveVo> out = new LinkedHashMap<>();
        for (FunctionExternalBindingActiveVo v : merged) {
            if (v.getBinding() != null && v.getBinding().getFunctionId() != null) {
                out.put(v.getBinding().getFunctionId(), v);
            }
        }
        return out;
    }

    /** 权限中心（UniSphere）绑定变更时，失效门户分类 function 缓存与用户自建「我的」段缓存。 */
    private void evictPortalCategoryCachesIfPermissionBinding(Byte bindingType) {
        if (!Objects.equals(bindingType, ConstantsSystem.FUNCTION_EXTERNAL_BINDING_TYPE_UNISPHERE)) {
            return;
        }
        cacheManageService.deletePortalAIBrainSkillBriefByFunctionCategoryCache();
    }

    @Override
    public void evictActiveBindingCacheForExternalId(byte bindingType, String externalId) {
        if (!StringUtils.hasText(externalId)) {
            return;
        }
        redisCache.deleteObject(
            RedisConstants.getFunctionExternalActiveBindingByExtCacheKey(bindingType, externalId.trim()));
    }

    @Override
    public void evictActiveBindingCacheForFunctionId(Long functionId) {
        if (functionId == null) {
            return;
        }
        List<FunctionExternalBinding> rows = functionExternalBindingDao.selectActiveListByFunctionId(functionId);
        if (CollectionUtils.isEmpty(rows)) {
            return;
        }
        for (FunctionExternalBinding row : rows) {
            if (row.getBindingType() == null || !StringUtils.hasText(row.getExternalId())) {
                continue;
            }
            evictActiveBindingCacheForExternalId(row.getBindingType(), row.getExternalId().trim());
        }
    }

    /**
     * 单条缓存：新形态为 {@link FunctionExternalBindingActiveVo}；历史为扁平 {@link FunctionExternalBinding}（无 icon，回源联查前仅缺扩展字段）。
     */
    private static FunctionExternalBindingActiveVo parseSingleActiveVoFromCache(Object raw) {
        if (raw == null) {
            return null;
        }
        if (!(raw instanceof String s) || !StringUtils.hasText(s)) {
            return null;
        }
        try {
            if (s.indexOf("\"binding\"") >= 0) {
                return JSON.parseObject(s, FunctionExternalBindingActiveVo.class);
            }
            FunctionExternalBinding b = JSON.parseObject(s, FunctionExternalBinding.class);
            if (b == null) {
                return null;
            }
            return FunctionExternalBindingActiveVo.of(b, null);
        } catch (RuntimeException ex) {
            return null;
        }
    }

    /** 缓存命中须为有效绑定：externalId、functionId 非空、{@code englishName}/{@code state}/{@code versionType} 已带出且 status 正常。 */
    private static boolean isUsableActiveBindingCacheHit(FunctionExternalBindingActiveVo hit) {
        if (hit == null || hit.getBinding() == null) {
            return false;
        }
        FunctionExternalBinding binding = hit.getBinding();
        if (!StringUtils.hasText(binding.getExternalId()) || binding.getFunctionId() == null) {
            return false;
        }
        if (!StringUtils.hasText(hit.getEnglishName())) {
            return false;
        }
        // 缺 state / versionType 视为旧缓存结构，回源联查以带上 function_detail 扩展字段
        if (hit.getState() == null || hit.getVersionType() == null) {
            return false;
        }
        return ConstantsSystem.isFunctionExternalBindingNormal(binding.getStatus());
    }

    /** 残缺或已失效的缓存条目删除，避免假命中阻断回源 DB。 */
    private void evictStaleActiveBindingCacheIfPresent(FunctionExternalBindingActiveVo hit, byte bindingType) {
        if (hit == null || hit.getBinding() == null || !StringUtils.hasText(hit.getBinding().getExternalId())) {
            return;
        }
        evictActiveBindingCacheForExternalId(bindingType, hit.getBinding().getExternalId().trim());
    }

    private List<FunctionExternalBinding> selectActiveDatasetBindingsFromDb(Long functionId) {
        if (functionId == null) {
            return List.of();
        }
        return functionExternalBindingDao.selectActiveListByFunctionIdAndBindingType(
                functionId, FunctionBindTypeEnum.DATASET.getBindType());
    }

    private List<FunctionExternalBinding> selectActiveDatasetBindingsFromDbByFunctionIds(List<Long> functionIds) {
        if (CollectionUtils.isEmpty(functionIds)) {
            return List.of();
        }
        return functionExternalBindingDao.selectActiveListByFunctionIdsAndBindingType(
                functionIds, FunctionBindTypeEnum.DATASET.getBindType());
    }

    private static String datasetBindingListCacheKey(Long functionId) {
        return RedisConstants.FUNCTION_DATASET_BINDING_LIST + functionId;
    }

    /**
     * 写入 Redis 的数据集绑定列表统一为 {@link JSONArray}，与 Spring Redis + Fastjson2 反序列化形态一致，避免 List 泛型擦除后的元素类型歧义。
     */
    private static JSONArray bindingsToJsonArray(List<FunctionExternalBinding> bindings) {
        if (CollectionUtils.isEmpty(bindings)) {
            return new JSONArray();
        }
        return JSONArray.parseArray(JSON.toJSONString(bindings));
    }

    /**
     * 从 Redis 读取的缓存值解析为绑定列表；仅接受 {@link JSONArray}（含空数组表示命中且无绑定）。
     * 非 JSONArray（如历史 List 形态）返回 null，触发回源 DB 并以 JSONArray 覆盖写回。
     * 包可见供同包单测覆盖。
     */
    static List<FunctionExternalBinding> parseDatasetBindingsFromRedisCache(Object raw) {
        if (raw == null) {
            return null;
        }
        if (!(raw instanceof JSONArray ja)) {
            return null;
        }
        if (ja.isEmpty()) {
            return List.of();
        }
        return ja.toJavaList(FunctionExternalBinding.class);
    }

    private static Byte resolveBindingType(Byte bindingType) {
        if (bindingType == null) {
            return ConstantsSystem.FUNCTION_EXTERNAL_BINDING_TYPE_DATASET;
        }
        return bindingType;
    }

    private void deleteFunctionSkillMetaInfoCache(Long functionId) {
        redisCache.deleteObject(RedisConstants.getFunctionSkillMetaCacheKey(functionId));
        redisCache.deleteObject(RedisConstants.FUNCTION_DATASET_BINDING_LIST + functionId);
    }
}
