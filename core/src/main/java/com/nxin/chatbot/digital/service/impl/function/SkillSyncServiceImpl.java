package com.nxin.chatbot.digital.service.impl.function;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.client.SkillSyncRemoteClient;
import com.nxin.chatbot.common.config.AiAbilityConfigAccessor;
import com.nxin.chatbot.common.constants.ConstantsSystem;
import com.nxin.chatbot.digital.dao.FunctionExternalBindingDao;
import com.nxin.chatbot.digital.dao.FunctionSkillSyncMappingDao;
import com.nxin.chatbot.digital.dao.SkillSyncQueryDao;
import com.nxin.chatbot.digital.domain.function.FunctionExternalBinding;
import com.nxin.chatbot.digital.domain.function.FunctionSkillSyncMapping;
import com.nxin.chatbot.digital.enums.FunctionDetailStateEnum;
import com.nxin.chatbot.digital.event.FunctionSyncDeletePayload;
import com.nxin.chatbot.digital.service.function.SkillSyncService;
import com.nxin.chatbot.digital.vo.SkillSyncCandidateVo;
import jakarta.annotation.Resource;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

/**
 * 技能同步第三方：增量 get-range + 批量 push + 映射表维护。
 */
@Service
public class SkillSyncServiceImpl implements SkillSyncService {

    private static final Logger logger = LoggerFactory.getLogger(SkillSyncServiceImpl.class);

    private static final ZoneId SYNC_ZONE = ZoneId.of("Asia/Shanghai");

    private static final DateTimeFormatter RFC3339_FORMATTER =
        DateTimeFormatter.ISO_OFFSET_DATE_TIME.withZone(SYNC_ZONE);

    /** get-range 无记录或 synced_count=0 时使用的极小游标，等价于首次全量 */
    private static final Date EPOCH_CURSOR = Date.from(Instant.EPOCH);

    private final Object syncLock = new Object();

    @Resource
    private AiAbilityConfigAccessor aiAbilityConfigAccessor;

    @Resource
    private SkillSyncRemoteClient skillSyncRemoteClient;

    @Resource
    private SkillSyncQueryDao skillSyncQueryDao;

    @Resource
    private FunctionSkillSyncMappingDao functionSkillSyncMappingDao;

    @Resource
    private FunctionExternalBindingDao functionExternalBindingDao;

    @Override
    public void runIncrementalSync(FunctionSyncDeletePayload deletePayload) {
        synchronized (syncLock) {
            doRunIncrementalSync(deletePayload);
        }
    }

    /**
     * 增量同步主流程（串行执行，避免并发重复推送）。
     */
    private void doRunIncrementalSync(FunctionSyncDeletePayload deletePayload) {
        Optional<String> configErr = aiAbilityConfigAccessor.validateForSync();
        if (configErr.isPresent()) {
            logger.debug("[skill-sync] skip: {}", configErr.get());
            return;
        }
        String batchId = UUID.randomUUID().toString().substring(0, 8);
        String baseUrl = aiAbilityConfigAccessor.getBaseUrlTrimmed();
        String apiKey = aiAbilityConfigAccessor.getApiKeyTrimmed();
        String sourceSystem = ConstantsSystem.SKILL_SYNC_SOURCE_SYSTEM;

        // 1）远端游标
        Date remoteCursor = resolveRemoteCursor(batchId, baseUrl, apiKey, sourceSystem);
        logger.info("[skill-sync] batch={} start remoteCursor={}", batchId, remoteCursor);

        // 2）本库候选（正常 + 归档 + 删除快照）
        Map<String, SkillSyncCandidateVo> merged = new LinkedHashMap<>();
        List<SkillSyncCandidateVo> normalList =
            skillSyncQueryDao.selectIncrementalNormalCandidates(sourceSystem, remoteCursor);
        if (!CollectionUtils.isEmpty(normalList)) {
            for (SkillSyncCandidateVo vo : normalList) {
                if (StringUtils.isNotBlank(vo.getCode())) {
                    merged.put(vo.getCode(), vo);
                }
            }
        }
        List<SkillSyncCandidateVo> archiveList =
            skillSyncQueryDao.selectArchiveCandidates(sourceSystem, remoteCursor);
        if (!CollectionUtils.isEmpty(archiveList)) {
            for (SkillSyncCandidateVo vo : archiveList) {
                if (StringUtils.isNotBlank(vo.getCode())) {
                    vo.setArchive(Boolean.TRUE);
                    merged.put(vo.getCode(), vo);
                }
            }
        }
        if (deletePayload != null && StringUtils.isNotBlank(deletePayload.getCode())) {
            merged.put(deletePayload.getCode(), toEventDrivenSyncCandidate(deletePayload));
        }
        // 2.1）白名单：仅试同步指定 code 时配置 syncCodeWhitelist
        Set<String> codeWhitelist = aiAbilityConfigAccessor.getSyncCodeWhitelistOrEmpty();
        if (!codeWhitelist.isEmpty()) {
            merged.entrySet().removeIf(entry -> !codeWhitelist.contains(entry.getKey()));
            logger.info("[skill-sync] batch={} syncCodeWhitelist active, allowed={}, matched={}",
                batchId, codeWhitelist, merged.keySet());
        }
        if (merged.isEmpty()) {
            logger.info("[skill-sync] batch={} no candidates", batchId);
            return;
        }

        // 3）预加载数据集绑定
        List<Long> functionIds = merged.values().stream()
            .map(SkillSyncCandidateVo::getFunctionId)
            .filter(Objects::nonNull)
            .distinct()
            .toList();
        Map<Long, List<String>> datasetIdsByFunctionId = loadDatasetIdsByFunctionId(functionIds);
        Map<Long, String> permissionCenterFunctionIdByFunctionId =
            loadPermissionCenterFunctionIdByFunctionId(functionIds);

        // 4）分批 push
        List<SkillSyncCandidateVo> allCandidates = new ArrayList<>(merged.values());
        int batchSize = ConstantsSystem.SKILL_SYNC_PUSH_BATCH_SIZE;
        for (int from = 0; from < allCandidates.size(); from += batchSize) {
            int to = Math.min(from + batchSize, allCandidates.size());
            List<SkillSyncCandidateVo> chunk = allCandidates.subList(from, to);
            pushChunk(batchId, baseUrl, apiKey, sourceSystem, chunk, datasetIdsByFunctionId,
                permissionCenterFunctionIdByFunctionId);
        }
        logger.info("[skill-sync] batch={} done candidates={}", batchId, allCandidates.size());
    }

    /**
     * 推送单批 items 并写映射表。
     */
    private void pushChunk(String batchId, String baseUrl, String apiKey, String sourceSystem,
        List<SkillSyncCandidateVo> chunk, Map<Long, List<String>> datasetIdsByFunctionId,
        Map<Long, String> permissionCenterFunctionIdByFunctionId) {
        JSONArray items = new JSONArray();
        for (SkillSyncCandidateVo candidate : chunk) {
            String permissionCenterFunctionId = resolvePermissionCenterFunctionId(candidate,
                permissionCenterFunctionIdByFunctionId);
            if (StringUtils.isNotBlank(permissionCenterFunctionId)) {
                candidate.setPermissionCenterFunctionId(permissionCenterFunctionId);
            }
            JSONObject item = buildPushItem(candidate, datasetIdsByFunctionId, permissionCenterFunctionIdByFunctionId);
            if (item != null) {
                items.add(item);
            }
        }
        if (items.isEmpty()) {
            return;
        }
        JSONObject body = new JSONObject();
        body.put("source_system", sourceSystem);
        body.put("items", items);
        JSONObject response = skillSyncRemoteClient.push(baseUrl, apiKey, body, batchId);
        if (response == null) {
            logger.error("[skill-sync] batch={} push failed: empty response, size={}", batchId, items.size());
            return;
        }
        if (response.containsKey("code") && response.get("code") instanceof String errCode) {
            logger.error("[skill-sync] batch={} push error code={}, message={}", batchId, errCode,
                response.getString("message"));
            return;
        }
        persistMappingResults(sourceSystem, response, chunk);
        logger.info("[skill-sync] batch={} push total={}, created={}, updated={}, skipped={}, failed={}",
            batchId,
            response.getIntValue("total"),
            response.getIntValue("created"),
            response.getIntValue("updated"),
            response.getIntValue("skipped"),
            response.getIntValue("failed"));
    }

    /**
     * 将候选行组装为接收方 push.items 单条 JSON。
     */
    private JSONObject buildPushItem(SkillSyncCandidateVo candidate,
        Map<Long, List<String>> datasetIdsByFunctionId,
        Map<Long, String> permissionCenterFunctionIdByFunctionId) {
        if (candidate == null || StringUtils.isBlank(candidate.getCode())) {
            return null;
        }
        if (StringUtils.isBlank(candidate.getName())) {
            logger.warn("[skill-sync] skip item without name, code={}", candidate.getCode());
            return null;
        }
        boolean archive = Boolean.TRUE.equals(candidate.getArchive());
        String permissionCenterFunctionId = resolvePermissionCenterFunctionId(candidate,
            permissionCenterFunctionIdByFunctionId);
        JSONObject item = new JSONObject();
        item.put("source_skill_id", candidate.getCode());
        item.put("source_updated_at", formatSourceUpdatedAt(candidate.getUpdateTime()));
        item.put("owner_user_id", resolveOwnerUserId(candidate.getOwnerType(), candidate.getOwnerId()));
        item.put("name", candidate.getName());
        if (StringUtils.isNotBlank(candidate.getDescription())) {
            item.put("description", candidate.getDescription());
        }
        if (StringUtils.isNotBlank(candidate.getIntroduce())) {
            item.put("introduce", candidate.getIntroduce());
        }
        if (StringUtils.isNotBlank(candidate.getFrequentQuestions())) {
            item.put("frequent_questions", candidate.getFrequentQuestions());
        }
        if (StringUtils.isNotBlank(candidate.getIcon())) {
            item.put("icon", candidate.getIcon());
        }
        if (StringUtils.isNotBlank(candidate.getHomepageCategoryName())) {
            item.put("category", candidate.getHomepageCategoryName());
        }
        if (!archive && StringUtils.isNotBlank(permissionCenterFunctionId)) {
            putPermissionCenterFunctionId(item, permissionCenterFunctionId);
        }
        if (archive) {
            item.put("publish", false);
            if (Boolean.TRUE.equals(candidate.getDeleted())) {
                item.put("status", ConstantsSystem.SKILL_SYNC_REMOTE_STATUS_DELETED);
                if (StringUtils.isNotBlank(permissionCenterFunctionId)) {
                    putPermissionCenterFunctionId(item, permissionCenterFunctionId);
                }
            } else {
                item.put("status", ConstantsSystem.SKILL_SYNC_REMOTE_STATUS_ARCHIVED);
            }
        } else {
            boolean published = FunctionDetailStateEnum.PUBLISHED.matches(candidate.getState());
            item.put("publish", published);
            List<String> datasets = datasetIdsByFunctionId.get(candidate.getFunctionId());
            if (!CollectionUtils.isEmpty(datasets)) {
                item.put("datasets", datasets);
            }
            if (StringUtils.isNotBlank(candidate.getProcessDesc())
                || StringUtils.isNotBlank(candidate.getInstruction())) {
                JSONObject definition = new JSONObject();
                if (StringUtils.isNotBlank(candidate.getProcessDesc())) {
                    definition.put("process_desc", candidate.getProcessDesc());
                }
                if (StringUtils.isNotBlank(candidate.getInstruction())) {
                    definition.put("instruction", candidate.getInstruction());
                }
                item.put("definition", definition);
            }
            if (StringUtils.isNotBlank(candidate.getInstruction())) {
                item.put("prompt_template", candidate.getInstruction());
            }
        }
        return item;
    }

    /**
     * 按 push 响应 results 更新或插入映射表。
     */
    private void persistMappingResults(String sourceSystem, JSONObject response, List<SkillSyncCandidateVo> chunk) {
        JSONArray results = response.getJSONArray("results");
        if (results == null || results.isEmpty()) {
            return;
        }
        Map<String, SkillSyncCandidateVo> candidateByCode = new LinkedHashMap<>();
        for (SkillSyncCandidateVo vo : chunk) {
            if (StringUtils.isNotBlank(vo.getCode())) {
                candidateByCode.put(vo.getCode(), vo);
            }
        }
        Date now = new Date();
        for (int i = 0; i < results.size(); i++) {
            JSONObject row = results.getJSONObject(i);
            if (row == null) {
                continue;
            }
            String code = row.getString("source_skill_id");
            String action = row.getString("action");
            if (StringUtils.isBlank(code) || StringUtils.isBlank(action)) {
                continue;
            }
            SkillSyncCandidateVo candidate = candidateByCode.get(code);
            FunctionSkillSyncMapping existing =
                functionSkillSyncMappingDao.selectBySourceSystemAndCode(sourceSystem, code);
            FunctionSkillSyncMapping mapping = existing != null ? existing : new FunctionSkillSyncMapping();
            if (existing == null) {
                mapping.setSourceSystem(sourceSystem);
                mapping.setFunctionCode(code);
            }
            if (candidate != null && candidate.getFunctionId() != null) {
                mapping.setFunctionId(candidate.getFunctionId());
            }
            String localSkillId = row.getString("local_skill_id");
            if (StringUtils.isNotBlank(localSkillId)) {
                mapping.setLocalSkillId(localSkillId);
            }
            mapping.setLastAction(action);
            mapping.setLastSyncedAt(now);
            if (candidate != null && candidate.getUpdateTime() != null) {
                mapping.setLastSourceUpdatedAt(candidate.getUpdateTime());
            }
            if ("failed".equals(action)) {
                String message = row.getString("message");
                mapping.setLastErrorMessage(StringUtils.defaultString(message));
            } else {
                mapping.setLastErrorMessage("");
                if (candidate != null && Boolean.TRUE.equals(candidate.getArchive())) {
                    mapping.setLastPermissionCenterFunctionId("");
                } else if (candidate != null
                    && StringUtils.isNotBlank(candidate.getPermissionCenterFunctionId())) {
                    mapping.setLastPermissionCenterFunctionId(candidate.getPermissionCenterFunctionId().trim());
                }
            }
            if (existing == null) {
                functionSkillSyncMappingDao.insertSelective(mapping);
            } else {
                functionSkillSyncMappingDao.updateByPrimaryKeySelective(mapping);
            }
        }
    }

    /**
     * 批量加载功能的数据集 external_id 列表（按 sort 排序）。
     */
    private Map<Long, List<String>> loadDatasetIdsByFunctionId(List<Long> functionIds) {
        Map<Long, List<String>> result = new LinkedHashMap<>();
        if (CollectionUtils.isEmpty(functionIds)) {
            return result;
        }
        List<FunctionExternalBinding> bindings = functionExternalBindingDao.selectActiveListByFunctionIdsAndBindingType(
            functionIds, ConstantsSystem.FUNCTION_EXTERNAL_BINDING_TYPE_DATASET);
        if (CollectionUtils.isEmpty(bindings)) {
            return result;
        }
        bindings.sort(Comparator
            .comparing(FunctionExternalBinding::getFunctionId, Comparator.nullsLast(Long::compareTo))
            .thenComparing(FunctionExternalBinding::getSort, Comparator.nullsLast(Integer::compareTo))
            .thenComparing(FunctionExternalBinding::getId, Comparator.nullsLast(Long::compareTo)));
        for (FunctionExternalBinding binding : bindings) {
            if (binding.getFunctionId() == null || StringUtils.isBlank(binding.getExternalId())) {
                continue;
            }
            result.computeIfAbsent(binding.getFunctionId(), k -> new ArrayList<>())
                .add(binding.getExternalId().trim());
        }
        return result;
    }

    /**
     * 批量加载功能的权限中心 external_id（binding_type=2，按 sort、id 取首条）。
     */
    private Map<Long, String> loadPermissionCenterFunctionIdByFunctionId(List<Long> functionIds) {
        Map<Long, String> result = new LinkedHashMap<>();
        if (CollectionUtils.isEmpty(functionIds)) {
            return result;
        }
        List<FunctionExternalBinding> bindings = functionExternalBindingDao.selectActiveListByFunctionIdsAndBindingType(
            functionIds, ConstantsSystem.FUNCTION_EXTERNAL_BINDING_TYPE_UNISPHERE);
        if (CollectionUtils.isEmpty(bindings)) {
            return result;
        }
        bindings.sort(Comparator
            .comparing(FunctionExternalBinding::getFunctionId, Comparator.nullsLast(Long::compareTo))
            .thenComparing(FunctionExternalBinding::getSort, Comparator.nullsLast(Integer::compareTo))
            .thenComparing(FunctionExternalBinding::getId, Comparator.nullsLast(Long::compareTo)));
        for (FunctionExternalBinding binding : bindings) {
            if (binding.getFunctionId() == null || StringUtils.isBlank(binding.getExternalId())) {
                continue;
            }
            result.putIfAbsent(binding.getFunctionId(), binding.getExternalId().trim());
        }
        return result;
    }

    /**
     * 解析 push.function_id：优先候选行字段，否则取 binding_type=2 绑定 external_id。
     */
    private static String resolvePermissionCenterFunctionId(SkillSyncCandidateVo candidate,
        Map<Long, String> permissionCenterFunctionIdByFunctionId) {
        if (candidate == null) {
            return null;
        }
        if (StringUtils.isNotBlank(candidate.getPermissionCenterFunctionId())) {
            return candidate.getPermissionCenterFunctionId().trim();
        }
        if (candidate.getFunctionId() != null && permissionCenterFunctionIdByFunctionId != null) {
            String fromBinding = permissionCenterFunctionIdByFunctionId.get(candidate.getFunctionId());
            if (StringUtils.isNotBlank(fromBinding)) {
                return fromBinding.trim();
            }
        }
        return null;
    }

    /**
     * 解析远端游标：synced_count=0 或失败时返回极小默认值（全量）；否则取 latest_source_updated_at。
     */
    private Date resolveRemoteCursor(String batchId, String baseUrl, String apiKey, String sourceSystem) {
        JSONObject response = skillSyncRemoteClient.getRange(baseUrl, apiKey, sourceSystem, batchId);
        if (response == null) {
            logger.warn("[skill-sync] get-range empty response, use epoch cursor");
            return EPOCH_CURSOR;
        }
        if (response.containsKey("code") && response.get("code") instanceof String) {
            logger.warn("[skill-sync] get-range error: {}, use epoch cursor", response.getString("message"));
            return EPOCH_CURSOR;
        }
        int syncedCount = response.getIntValue("synced_count");
        if (syncedCount <= 0) {
            return EPOCH_CURSOR;
        }
        String latest = response.getString("latest_source_updated_at");
        if (StringUtils.isBlank(latest)) {
            logger.warn("[skill-sync] latest_source_updated_at missing, use epoch cursor");
            return EPOCH_CURSOR;
        }
        try {
            return Date.from(Instant.parse(latest));
        } catch (RuntimeException e) {
            logger.warn("[skill-sync] parse latest_source_updated_at failed: {}, use epoch cursor", latest);
            return EPOCH_CURSOR;
        }
    }

    /** 将事件携带的快照转为归档/已删除候选行。 */
    private static SkillSyncCandidateVo toEventDrivenSyncCandidate(FunctionSyncDeletePayload payload) {
        SkillSyncCandidateVo vo = new SkillSyncCandidateVo();
        vo.setFunctionId(payload.getFunctionId());
        vo.setCode(payload.getCode());
        vo.setName(payload.getName());
        vo.setOwnerType(payload.getOwnerType());
        vo.setOwnerId(payload.getOwnerId());
        vo.setUpdateTime(payload.getUpdateTime());
        vo.setArchive(Boolean.TRUE);
        if (ConstantsSystem.SKILL_SYNC_REMOTE_STATUS_DELETED.equals(payload.getRemoteStatus())) {
            vo.setDeleted(Boolean.TRUE);
            vo.setPermissionCenterFunctionId(payload.getPermissionCenterFunctionId());
        }
        return vo;
    }

    /** 解析 push.owner_user_id：用户级为 boId，系统级为 0。 */
    private static long resolveOwnerUserId(Integer ownerType, String ownerId) {
        if (ownerType != null && ownerType == ConstantsSystem.FUNCTION_OWNER_TYPE_USER
            && StringUtils.isNotBlank(ownerId)) {
            try {
                return Long.parseLong(ownerId.trim());
            } catch (NumberFormatException e) {
                return ConstantsSystem.SKILL_SYNC_SYSTEM_OWNER_USER_ID;
            }
        }
        return ConstantsSystem.SKILL_SYNC_SYSTEM_OWNER_USER_ID;
    }

    /** 格式化为 RFC3339（Asia/Shanghai）。 */
    private static String formatSourceUpdatedAt(Date updateTime) {
        Instant instant = updateTime != null ? updateTime.toInstant() : Instant.now();
        return RFC3339_FORMATTER.format(instant);
    }

    /** push.items.function_id：权限中心功能 id，优先以数字写入 JSON。 */
    private static void putPermissionCenterFunctionId(JSONObject item, String permissionCenterFunctionId) {
        item.put("function_id", permissionCenterFunctionId.trim());
    }
}
