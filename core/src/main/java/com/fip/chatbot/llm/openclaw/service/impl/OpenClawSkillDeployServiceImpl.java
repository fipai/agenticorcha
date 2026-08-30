package com.nxin.chatbot.llm.openclaw.service.impl;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.redis.RedisLock;
import com.nxin.chatbot.common.redis.RedisService;
import com.nxin.chatbot.common.utils.Sha256Utils;
import com.nxin.common.utils.LogPreviewUtils;
import com.nxin.chatbot.digital.domain.function.FunctionSkillMetaInfo;
import com.nxin.chatbot.digital.enums.FunctionVersionTypeEnum;
import com.nxin.chatbot.digital.service.function.FunctionAIBrainService;
import com.nxin.chatbot.digital.support.GeneralSkillsMetaMergeRules;
import com.nxin.chatbot.llm.openclaw.client.OpenClawSkillBatchClient;
import com.nxin.chatbot.llm.openclaw.config.OpenClawSkillDeployConfigAccessor;
import com.nxin.chatbot.llm.openclaw.dao.OpenClawSkillDeployQueryDao;
import com.nxin.chatbot.llm.openclaw.dao.UserOpenClawSkillDeployDao;
import com.nxin.chatbot.llm.openclaw.domain.UserOpenClawSkillDeploy;
import com.nxin.chatbot.llm.openclaw.service.OpenClawSkillDeployService;
import com.nxin.chatbot.llm.openclaw.support.OpenClawSkillDeployConstants;
import com.nxin.chatbot.llm.openclaw.support.OpenClawSkillDeployRedisKeys;
import com.nxin.chatbot.llm.openclaw.support.ProcessDescSha256Support;
import com.nxin.chatbot.llm.openclaw.vo.OpenClawSkillDeployCandidateRow;
import com.nxin.chatbot.llm.openclaw.vo.OpenClawSkillDeploySyncPayload;
import jakarta.annotation.Resource;

import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

/**
 * OpenClaw 用户标准技能增量下发：权限期望集合 → 本地 diff → K8s batch → 写映射表与 Redis 闸门。
 */
@Service
public class OpenClawSkillDeployServiceImpl implements OpenClawSkillDeployService {

    private static final Logger logger = LoggerFactory.getLogger(OpenClawSkillDeployServiceImpl.class);

    /** Apollo 开关、batchUrl、闸门间隔等 */
    @Resource
    private OpenClawSkillDeployConfigAccessor configAccessor;

    /** 门户通用技能 functionId 与权限快照 */
    @Resource
    private FunctionAIBrainService functionAIBrainService;

    /** 查 version_type=2 可下发技能明细 */
    @Resource
    private OpenClawSkillDeployQueryDao openClawSkillDeployQueryDao;

    /** user_openclaw_skill_deploy 读写 */
    @Resource
    private UserOpenClawSkillDeployDao userOpenClawSkillDeployDao;

    /** POST /skills/batch */
    @Resource
    private OpenClawSkillBatchClient openClawSkillBatchClient;

    /** 闸门标记、catalog-rev、perm-hash 等 */
    @Resource
    private RedisService redisService;

    /** 用户级 sync 串行锁 */
    @Resource
    private RedisTemplate redisTemplate;

    @Override
    @Async("asyncServiceExecutor")
    public void syncForUserAsync(Integer systemId, Long userId, Long groupId, Long enterpriseId, Boolean isFarm,
        String conversationId, SyncTrigger trigger, Long humanId) {
        SyncTrigger effectiveTrigger = trigger != null ? trigger : SyncTrigger.CHAT_MESSAGE;
        if (!shouldAttemptSync()) {
            logger.info("[openclaw-skill-deploy] phase=trigger_skip reason=disabled_or_no_batchUrl trigger={}"
                + " userId={} groupId={} conversationId={}",
                effectiveTrigger, userId, groupId, conversationId);
            return;
        }
        if (userId == null || groupId == null) {
            logger.warn("[openclaw-skill-deploy] phase=trigger_skip reason=missing_user_or_group trigger={}"
                + " userId={} groupId={} conversationId={}",
                effectiveTrigger, userId, groupId, conversationId);
            return;
        }
        OpenClawSkillDeploySyncPayload payload = new OpenClawSkillDeploySyncPayload();
        payload.setSystemId(systemId != null ? systemId : 164);
        payload.setUserId(userId);
        payload.setGroupId(groupId);
        payload.setEnterpriseId(enterpriseId);
        payload.setConversationId(conversationId);
        payload.setIsFarm(isFarm);
        payload.setTrigger(effectiveTrigger.name());
        payload.setHumanId(humanId);
        logger.info("[openclaw-skill-deploy] phase=trigger_dispatch trigger={} systemId={} userId={} groupId={}"
            + " conversationId={} isFarm={} humanId={}",
            effectiveTrigger, payload.getSystemId(), userId, groupId, conversationId, isFarm, humanId);
        // 方案 B：立即 sync；进行中抢不到用户锁则丢弃后续触发
        executeFullSync(payload);
    }

    @Override
    public void executeFullSync(OpenClawSkillDeploySyncPayload payload) {
        if (!shouldAttemptSync() || payload == null || payload.getUserId() == null) {
            return;
        }
        String lockKey = OpenClawSkillDeployRedisKeys.userLock(payload.getUserId());
        RedisLock lock = new RedisLock(redisTemplate, lockKey,
            OpenClawSkillDeployConstants.USER_LOCK_WAIT_MS,
            OpenClawSkillDeployConstants.USER_LOCK_EXPIRE_MS);
        boolean acquired = false;
        try {
            acquired = lock.lock();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
        if (!acquired) {
            logger.debug("[openclaw-skill-deploy] sync in progress skip userId={}", payload.getUserId());
            return;
        }
        try {
            runFullSyncInternal(payload, false);
        } catch (RuntimeException e) {
            logger.error("[openclaw-skill-deploy] sync error userId={} msg={}",
                payload.getUserId(), e.getMessage(), e);
        } finally {
            lock.unlock();
        }
    }

    /**
     * 前置校验：enabled 且 batchUrl 已配置。
     */
    private boolean shouldAttemptSync() {
        if (!configAccessor.isEnabled()) {
            logger.debug("[openclaw-skill-deploy] disabled");
            return false;
        }
        if (StringUtils.isBlank(configAccessor.getBatchUrlTrimmed())) {
            logger.warn("[openclaw-skill-deploy] batchUrl not configured");
            return false;
        }
        return true;
    }

    /**
     * 用户锁内主流程：闸门 → 期望集合 → diff → batch → Redis 快照与会话间隔。
     *
     * @param catalogRetry 是否为 catalog-rev 变更后的补跑（仅允许一次）
     */
    private void runFullSyncInternal(OpenClawSkillDeploySyncPayload payload, boolean catalogRetry) {
        Long catalogRevAtStart = readLong(redisService.get(OpenClawSkillDeployRedisKeys.CATALOG_REV));
        SyncTrigger trigger = parseTrigger(payload.getTrigger());
        if (!shouldBypassGates(trigger, payload)) {
            if (shouldSkipByConversationInterval(payload.getConversationId())) {
                logger.debug("[openclaw-skill-deploy] conversation sync skip conversationId={}",
                    payload.getConversationId());
                return;
            }
            if (shouldSkipByUserCooldown(payload.getUserId())) {
                logger.debug("[openclaw-skill-deploy] user cooldown skip userId={}", payload.getUserId());
                return;
            }
        }
        // 1. 期望集合（固定全量口径，不受 msgInput.isFarm 影响）
        List<DesiredSkill> desiredSkills = buildDesiredSkills(payload);
        Set<Long> desiredFunctionIds = desiredSkills.stream()
            .map(DesiredSkill::functionId)
            .collect(Collectors.toSet());
        // 2. 已下发记录
        List<UserOpenClawSkillDeploy> deployedRows =
            userOpenClawSkillDeployDao.selectByUserId(payload.getUserId());
        Map<Long, UserOpenClawSkillDeploy> deployedByFunctionId = new HashMap<>();
        if (!CollectionUtils.isEmpty(deployedRows)) {
            for (UserOpenClawSkillDeploy row : deployedRows) {
                if (row != null && row.getFunctionId() != null) {
                    deployedByFunctionId.put(row.getFunctionId(), row);
                }
            }
        }
        // 3. diff
        List<DiffLine> diffLines = planDiff(payload, desiredSkills, deployedByFunctionId, desiredFunctionIds);
        int addCount = 0;
        int updateCount = 0;
        int deleteCount = 0;
        int skipCount = 0;
        int failedCount = 0;
        for (DiffLine line : diffLines) {
            switch (line.operation()) {
                case OpenClawSkillDeployConstants.ACTION_ADD -> addCount++;
                case OpenClawSkillDeployConstants.ACTION_UPDATE -> updateCount++;
                case OpenClawSkillDeployConstants.ACTION_DELETE -> deleteCount++;
                default -> skipCount++;
            }
        }
        // 4. batch
        if (addCount + updateCount + deleteCount > 0) {
            failedCount = executeBatches(payload, diffLines);
        }
        logger.info("[openclaw-skill-deploy] userId={} add={} update={} delete={} skip={} failed={}",
            payload.getUserId(), addCount, updateCount, deleteCount, skipCount, failedCount);
        // 5. Redis 快照
        writeRedisSnapshots(payload, trigger, addCount, updateCount, deleteCount, failedCount);
        if (StringUtils.isNotBlank(payload.getConversationId())) {
            redisService.set(OpenClawSkillDeployRedisKeys.convSync(payload.getConversationId()),
                String.valueOf(System.currentTimeMillis()),
                (long) OpenClawSkillDeployConstants.CONVERSATION_SYNC_INTERVAL_SECONDS, TimeUnit.SECONDS);
        }
        // sync 进行中 catalog-rev 递增时补跑一轮（避免因忙时丢弃而漏更）
        if (!catalogRetry) {
            Long catalogRevAfter = readLong(redisService.get(OpenClawSkillDeployRedisKeys.CATALOG_REV));
            if (catalogRevAtStart != null && catalogRevAfter != null && catalogRevAfter > catalogRevAtStart) {
                logger.info("[openclaw-skill-deploy] catalog-rev advanced during sync, retry once userId={}",
                    payload.getUserId());
                runFullSyncInternal(payload, true);
            }
        }
    }

    /**
     * 组装用户当前应下发的标准技能列表（权限 ∪ 自建 ∪ 数字人绑定 + 同名消解 + process_desc）。
     * <p>固定 {@code isFarm=true}，避免非场发问 sync 时期望集合缩窄导致 diff 误删场级已下发技能。</p>
     */
    private List<DesiredSkill> buildDesiredSkills(OpenClawSkillDeploySyncPayload payload) {
        Set<Long> functionIds = new HashSet<>(functionAIBrainService.getPortalGeneralSkillsFunctionIds(
            payload.getUserId(), payload.getGroupId(), payload.getEnterpriseId(), Boolean.TRUE, false,
            FunctionVersionTypeEnum.STANDARD.getCode()));
        functionIds.removeAll(functionAIBrainService.listDefaultPermissionSkillIds());
        functionAIBrainService.mergeAssociateHumanBoundSkillIds(functionIds, payload.getHumanId());
        if (CollectionUtils.isEmpty(functionIds)) {
            return List.of();
        }
        List<OpenClawSkillDeployCandidateRow> rows =
            openClawSkillDeployQueryDao.selectDeployCandidatesByFunctionIds(new ArrayList<>(functionIds));
        if (CollectionUtils.isEmpty(rows)) {
            return List.of();
        }
        List<FunctionSkillMetaInfo> mergeCandidates = new ArrayList<>(rows.size());
        Map<Long, OpenClawSkillDeployCandidateRow> rowByFunctionId = new LinkedHashMap<>();
        for (OpenClawSkillDeployCandidateRow row : rows) {
            if (row == null || row.getFunctionId() == null) {
                continue;
            }
            rowByFunctionId.put(row.getFunctionId(), row);
            FunctionSkillMetaInfo shell = new FunctionSkillMetaInfo();
            shell.setFunctionId(row.getFunctionId());
            shell.setSkillEnglishName(row.getEnglishName());
            shell.setOwnerType(row.getOwnerType());
            mergeCandidates.add(shell);
        }
        List<FunctionSkillMetaInfo> merged = GeneralSkillsMetaMergeRules.resolveByEnglishName(mergeCandidates);
        List<DesiredSkill> desired = new ArrayList<>(merged.size());
        for (FunctionSkillMetaInfo meta : merged) {
            OpenClawSkillDeployCandidateRow row = rowByFunctionId.get(meta.getFunctionId());
            if (row == null) {
                continue;
            }
            desired.add(new DesiredSkill(
                row.getFunctionId(),
                row.getFunctionCode(),
                ProcessDescSha256Support.normalizeSkillName(row.getEnglishName()),
                row.getProcessDesc(),
                ProcessDescSha256Support.resolveSourceUpdatedAt(
                    row.getDetailUpdateTime(), row.getPropertyUpdateTime())
            ));
        }
        return desired;
    }

    /**
     * 期望 vs 已下发：upsert（add/update/skip）+ 权限外 ready 记录 delete + failed delete 重试。
     */
    private List<DiffLine> planDiff(OpenClawSkillDeploySyncPayload payload, List<DesiredSkill> desiredSkills,
        Map<Long, UserOpenClawSkillDeploy> deployedByFunctionId, Set<Long> desiredFunctionIds) {
        List<DiffLine> lines = new ArrayList<>();
        for (DesiredSkill desired : desiredSkills) {
            UserOpenClawSkillDeploy deployed = deployedByFunctionId.get(desired.functionId());
            String operation = resolveUpsertOperation(desired, deployed);
            if (OpenClawSkillDeployConstants.ACTION_SKIP.equals(operation)) {
                continue;
            }
            lines.add(new DiffLine(operation, desired, deployed));
        }
        for (UserOpenClawSkillDeploy deployed : deployedByFunctionId.values()) {
            if (deployed == null || deployed.getFunctionId() == null) {
                continue;
            }
            if (!OpenClawSkillDeployConstants.DEPLOY_STATUS_READY.equals(deployed.getDeployStatus())) {
                if (OpenClawSkillDeployConstants.DEPLOY_STATUS_FAILED.equals(deployed.getDeployStatus())
                    && OpenClawSkillDeployConstants.ACTION_DELETE.equals(deployed.getLastAction())
                    && !desiredFunctionIds.contains(deployed.getFunctionId())) {
                    lines.add(new DiffLine(OpenClawSkillDeployConstants.ACTION_DELETE, null, deployed));
                }
                continue;
            }
            if (!desiredFunctionIds.contains(deployed.getFunctionId())) {
                lines.add(new DiffLine(OpenClawSkillDeployConstants.ACTION_DELETE, null, deployed));
            }
        }
        return lines;
    }

    /**
     * 单条 upsert 判定：last_source_updated_at 快筛 + content_sha256 终审；failed 按 last_action 重试策略。
     */
    private String resolveUpsertOperation(DesiredSkill desired, UserOpenClawSkillDeploy deployed) {
        if (deployed == null) {
            return OpenClawSkillDeployConstants.ACTION_ADD;
        }
        String status = deployed.getDeployStatus();
        if (OpenClawSkillDeployConstants.DEPLOY_STATUS_FAILED.equals(status)) {
            if (OpenClawSkillDeployConstants.ACTION_UPDATE.equals(deployed.getLastAction())) {
                String sha = ProcessDescSha256Support.sha256Hex(desired.processDesc());
                if (!sha.equals(StringUtils.defaultString(deployed.getContentSha256()))) {
                    return OpenClawSkillDeployConstants.ACTION_UPDATE;
                }
                return OpenClawSkillDeployConstants.ACTION_SKIP;
            }
            if (OpenClawSkillDeployConstants.ACTION_DELETE.equals(deployed.getLastAction())) {
                return OpenClawSkillDeployConstants.ACTION_SKIP;
            }
            return OpenClawSkillDeployConstants.ACTION_ADD;
        }
        if (!OpenClawSkillDeployConstants.DEPLOY_STATUS_READY.equals(status)) {
            return OpenClawSkillDeployConstants.ACTION_ADD;
        }
        if (ProcessDescSha256Support.isSourceNotAdvanced(desired.sourceUpdatedAt(),
            deployed.getLastSourceUpdatedAt())) {
            return OpenClawSkillDeployConstants.ACTION_SKIP;
        }
        String sha = ProcessDescSha256Support.sha256Hex(desired.processDesc());
        if (sha.equals(StringUtils.defaultString(deployed.getContentSha256()))) {
            return OpenClawSkillDeployConstants.ACTION_SKIP;
        }
        return OpenClawSkillDeployConstants.ACTION_UPDATE;
    }

    /**
     * 按 batchSize 分片调用网关，返回失败条数。
     */
    private int executeBatches(OpenClawSkillDeploySyncPayload payload, List<DiffLine> diffLines) {
        int failed = 0;
        int batchSize = OpenClawSkillDeployConstants.BATCH_SIZE;
        String skillsPath = OpenClawSkillDeployConstants.SKILLS_PATH;
        String userIdStr = String.valueOf(payload.getUserId());
        List<DiffLine> actionable = diffLines.stream()
            .filter(line -> !OpenClawSkillDeployConstants.ACTION_SKIP.equals(line.operation()))
            .toList();
        for (int from = 0; from < actionable.size(); from += batchSize) {
            int to = Math.min(from + batchSize, actionable.size());
            List<DiffLine> chunk = actionable.subList(from, to);
            String batchId = UUID.randomUUID().toString().replace("-", "").substring(0, 16);
            JSONArray body = new JSONArray(chunk.size());
            for (DiffLine line : chunk) {
                body.add(toBatchJson(line, userIdStr, skillsPath));
            }
            JSONObject response = openClawSkillBatchClient.postBatch(
                configAccessor.getBatchUrlTrimmed(), body, batchId);
            BatchApplyOutcome outcome = applyBatchResults(payload, chunk, response, batchId);
            failed += outcome.failed();
            if (!outcome.immediateUpdates().isEmpty()) {
                failed += executeImmediateUpdates(payload, outcome.immediateUpdates());
            }
        }
        return failed;
    }

    /**
     * add 返回 existed 且内容与期望不一致时，同一次 sync 内立即补发 update。
     */
    private int executeImmediateUpdates(OpenClawSkillDeploySyncPayload payload, List<DiffLine> updateLines) {
        if (CollectionUtils.isEmpty(updateLines)) {
            return 0;
        }
        int failed = 0;
        int batchSize = OpenClawSkillDeployConstants.BATCH_SIZE;
        String skillsPath = OpenClawSkillDeployConstants.SKILLS_PATH;
        String userIdStr = String.valueOf(payload.getUserId());
        for (int from = 0; from < updateLines.size(); from += batchSize) {
            int to = Math.min(from + batchSize, updateLines.size());
            List<DiffLine> chunk = updateLines.subList(from, to);
            String batchId = UUID.randomUUID().toString().replace("-", "").substring(0, 16);
            JSONArray body = new JSONArray(chunk.size());
            for (DiffLine line : chunk) {
                body.add(toBatchJson(line, userIdStr, skillsPath));
            }
            logger.info("[openclaw-skill-deploy] add_existed_immediate_update batch={} userId={} count={}",
                batchId, payload.getUserId(), chunk.size());
            JSONObject response = openClawSkillBatchClient.postBatch(
                configAccessor.getBatchUrlTrimmed(), body, batchId);
            BatchApplyOutcome outcome = applyBatchResults(payload, chunk, response, batchId);
            failed += outcome.failed();
        }
        return failed;
    }

    /** 构造单条 batch JSON（delete 不含 content） */
    private JSONObject toBatchJson(DiffLine line, String userIdStr, String skillsPath) {
        JSONObject item = new JSONObject();
        item.put("userId", userIdStr);
        item.put("path", skillsPath);
        if (line.desired() != null) {
            item.put("name", line.desired().englishName());
        } else if (line.deployed() != null) {
            item.put("name", line.deployed().getSkillName());
        }
        item.put("operation", line.operation());
        if (OpenClawSkillDeployConstants.ACTION_DELETE.equals(line.operation())) {
            return item;
        }
        item.put("content", line.desired().processDesc());
        return item;
    }

    /**
     * 解析 results/data 数组，逐条写 ready / deleted / failed。
     *
     * @return 本 chunk 失败条数与需立即补发 update 的 diff 行
     */
    private BatchApplyOutcome applyBatchResults(OpenClawSkillDeploySyncPayload payload, List<DiffLine> chunk,
        JSONObject response, String batchId) {
        if (response == null) {
            markChunkFailed(payload, chunk, "batch http failed batchId=" + batchId);
            return new BatchApplyOutcome(chunk.size(), List.of());
        }
        JSONArray results = response.getJSONArray("results");
        if (results == null) {
            results = response.getJSONArray("data");
        }
        if (results == null) {
            logger.warn("[openclaw-skill-deploy] batch={} phase=parse_fail userId={} responseKeys={} preview={}",
                batchId, payload.getUserId(), response.keySet(),
                LogPreviewUtils.truncateForLog(response.toJSONString(), 2048));
            markChunkFailed(payload, chunk, "batch response missing results batchId=" + batchId);
            return new BatchApplyOutcome(chunk.size(), List.of());
        }
        int failed = 0;
        List<DiffLine> immediateUpdates = new ArrayList<>();
        Date now = new Date();
        for (int i = 0; i < chunk.size(); i++) {
            DiffLine line = chunk.get(i);
            JSONObject result = i < results.size() ? results.getJSONObject(i) : null;
            if (result == null) {
                persistFailed(payload, line, "missing result index=" + i, now);
                failed++;
                continue;
            }
            String status = result.getString("status");
            if (isSuccessStatus(line.operation(), status)) {
                if (OpenClawSkillDeployConstants.ACTION_DELETE.equals(line.operation())) {
                    persistDeleted(payload, line, now);
                } else {
                    persistSuccess(payload, line, result, now);
                }
            } else if (isAddExisted(line.operation(), status, result)) {
                persistExisted(payload, line, result, now).ifPresent(immediateUpdates::add);
            } else {
                String message = resolveBatchErrorMessage(result, status);
                Long functionId = line.desired() != null ? line.desired().functionId()
                    : (line.deployed() != null ? line.deployed().getFunctionId() : null);
                logger.warn("[openclaw-skill-deploy] batch={} item_fail userId={} functionId={} op={} status={} message={}",
                    batchId, payload.getUserId(), functionId, line.operation(), status, message);
                persistFailed(payload, line, message, now);
                failed++;
            }
        }
        return new BatchApplyOutcome(failed, immediateUpdates);
    }

    /** delete 成功 status 可为 deleted 或 ready（联调以网关为准） */
    private boolean isSuccessStatus(String operation, String status) {
        if (OpenClawSkillDeployConstants.ACTION_DELETE.equals(operation)) {
            return OpenClawSkillDeployConstants.BATCH_STATUS_DELETED.equalsIgnoreCase(status)
                || OpenClawSkillDeployConstants.BATCH_STATUS_READY.equalsIgnoreCase(status);
        }
        return OpenClawSkillDeployConstants.BATCH_STATUS_READY.equalsIgnoreCase(status);
    }

    /**
     * add 时 pod 目录已存在：网关显式 {@code status=existed}，或过渡期仍返回 failed 且 error 含 already exists。
     */
    private boolean isAddExisted(String operation, String status, JSONObject result) {
        if (!OpenClawSkillDeployConstants.ACTION_ADD.equals(operation) || result == null) {
            return false;
        }
        if (OpenClawSkillDeployConstants.BATCH_STATUS_EXISTED.equalsIgnoreCase(status)) {
            return true;
        }
        if (!OpenClawSkillDeployConstants.DEPLOY_STATUS_FAILED.equalsIgnoreCase(status)) {
            return false;
        }
        String err = resolveBatchErrorMessage(result, status);
        return StringUtils.containsIgnoreCase(err, "already exists")
            || StringUtils.containsIgnoreCase(err, "target already exists");
    }

    /** 网关失败文案：优先 message，其次 error */
    private static String resolveBatchErrorMessage(JSONObject result, String status) {
        if (result == null) {
            return "status=" + status;
        }
        String message = result.getString("message");
        if (StringUtils.isNotBlank(message)) {
            return message;
        }
        String error = result.getString("error");
        if (StringUtils.isNotBlank(error)) {
            return error;
        }
        return "status=" + status;
    }

    /** 整批 HTTP/解析失败时标记 chunk 内每条 failed */
    private void markChunkFailed(OpenClawSkillDeploySyncPayload payload, List<DiffLine> chunk, String message) {
        logger.warn("[openclaw-skill-deploy] batch_chunk_fail userId={} size={} reason={}",
            payload.getUserId(), chunk.size(), message);
        Date now = new Date();
        for (DiffLine line : chunk) {
            persistFailed(payload, line, message, now);
        }
    }

    /**
     * add 返回 existed：pod 已有目录，本地对齐为 ready。
     *
     * @return sha 与期望不一致时返回 update diff，供同次 sync 立即补发；已对齐则 empty
     */
    private Optional<DiffLine> persistExisted(OpenClawSkillDeploySyncPayload payload, DiffLine line,
        JSONObject result, Date now) {
        DesiredSkill desired = line.desired();
        if (desired == null) {
            return Optional.empty();
        }
        String desiredSha = ProcessDescSha256Support.sha256Hex(desired.processDesc());
        String remoteSha = StringUtils.trimToEmpty(result.getString("sha256"));
        String contentSha;
        if (StringUtils.isNotBlank(remoteSha) && desiredSha.equalsIgnoreCase(remoteSha)) {
            contentSha = desiredSha;
        } else if (StringUtils.isNotBlank(remoteSha)) {
            contentSha = remoteSha.toLowerCase();
        } else {
            contentSha = "";
        }
        UserOpenClawSkillDeploy row = line.deployed();
        if (row == null || row.getId() == null) {
            row = new UserOpenClawSkillDeploy();
            row.setSystemId(payload.getSystemId());
            row.setUserId(payload.getUserId());
        }
        row.setFunctionId(desired.functionId());
        row.setFunctionCode(StringUtils.defaultString(desired.functionCode()));
        row.setSkillName(desired.englishName());
        row.setContentSha256(contentSha);
        boolean fullyAligned = StringUtils.isNotBlank(contentSha) && desiredSha.equalsIgnoreCase(contentSha);
        row.setLastSourceUpdatedAt(fullyAligned
            ? desired.sourceUpdatedAt()
            : ProcessDescSha256Support.epochSourceUpdatedAt());
        row.setLastDeliveryId(StringUtils.defaultString(result.getString("deliveryId")));
        row.setDeployStatus(OpenClawSkillDeployConstants.DEPLOY_STATUS_READY);
        row.setLastAction(OpenClawSkillDeployConstants.ACTION_ADD);
        row.setLastSyncedAt(now);
        row.setLastErrorMessage("");
        Long functionId = desired.functionId();
        if (!fullyAligned) {
            logger.info("[openclaw-skill-deploy] add_existed reconcile userId={} functionId={} skill={}"
                + " remoteSha={} will_update_immediately",
                payload.getUserId(), functionId, desired.englishName(), abbreviate(remoteSha));
        } else {
            logger.info("[openclaw-skill-deploy] add_existed aligned userId={} functionId={} skill={}",
                payload.getUserId(), functionId, desired.englishName());
        }
        upsertRow(row);
        if (fullyAligned) {
            return Optional.empty();
        }
        return Optional.of(new DiffLine(OpenClawSkillDeployConstants.ACTION_UPDATE, desired, row));
    }

    /** add/update 成功写回 sha256、sourceUpdatedAt、deliveryId */
    private void persistSuccess(OpenClawSkillDeploySyncPayload payload, DiffLine line, JSONObject result, Date now) {
        UserOpenClawSkillDeploy row = line.deployed();
        if (row == null || row.getId() == null) {
            row = new UserOpenClawSkillDeploy();
            row.setSystemId(payload.getSystemId());
            row.setUserId(payload.getUserId());
        }
        DesiredSkill desired = line.desired();
        if (desired != null) {
            row.setFunctionId(desired.functionId());
            row.setFunctionCode(StringUtils.defaultString(desired.functionCode()));
            row.setSkillName(desired.englishName());
            row.setContentSha256(ProcessDescSha256Support.sha256Hex(desired.processDesc()));
            row.setLastSourceUpdatedAt(desired.sourceUpdatedAt());
        }
        row.setLastDeliveryId(StringUtils.defaultString(result.getString("deliveryId")));
        String remoteSha = result.getString("sha256");
        if (StringUtils.isNotBlank(remoteSha) && desired != null) {
            String localSha = ProcessDescSha256Support.sha256Hex(desired.processDesc());
            if (!localSha.equalsIgnoreCase(remoteSha)) {
                logger.warn("[openclaw-skill-deploy] sha256 mismatch functionId={} local={} remote={}",
                    row.getFunctionId(), abbreviate(localSha), abbreviate(remoteSha));
            }
        }
        row.setDeployStatus(OpenClawSkillDeployConstants.DEPLOY_STATUS_READY);
        row.setLastAction(line.operation());
        row.setLastSyncedAt(now);
        row.setLastErrorMessage("");
        upsertRow(row);
    }

    /** batch 单条失败写 deploy_status=failed */
    private void persistFailed(OpenClawSkillDeploySyncPayload payload, DiffLine line, String message, Date now) {
        UserOpenClawSkillDeploy row = line.deployed();
        if (row == null || row.getId() == null) {
            row = new UserOpenClawSkillDeploy();
            row.setSystemId(payload.getSystemId());
            row.setUserId(payload.getUserId());
            DesiredSkill desired = line.desired();
            if (desired != null) {
                row.setFunctionId(desired.functionId());
                row.setFunctionCode(StringUtils.defaultString(desired.functionCode()));
                row.setSkillName(desired.englishName());
            }
        }
        row.setDeployStatus(OpenClawSkillDeployConstants.DEPLOY_STATUS_FAILED);
        row.setLastAction(line.operation());
        row.setLastSyncedAt(now);
        row.setLastErrorMessage(StringUtils.left(message, 512));
        upsertRow(row);
    }

    /** delete 成功写 deploy_status=deleted */
    private void persistDeleted(OpenClawSkillDeploySyncPayload payload, DiffLine line, Date now) {
        UserOpenClawSkillDeploy row = line.deployed();
        if (row == null) {
            return;
        }
        row.setDeployStatus(OpenClawSkillDeployConstants.DEPLOY_STATUS_DELETED);
        row.setLastAction(OpenClawSkillDeployConstants.ACTION_DELETE);
        row.setLastSyncedAt(now);
        row.setLastErrorMessage("");
        upsertRow(row);
    }

    /** 按 id 是否存在选择 insert 或 update */
    private void upsertRow(UserOpenClawSkillDeploy row) {
        if (row.getId() == null) {
            userOpenClawSkillDeployDao.insertSelective(row);
        } else {
            userOpenClawSkillDeployDao.updateByPrimaryKeySelective(row);
        }
    }

    /**
     * 旁路会话间隔与用户 cooldown：POT 首就绪、存在 failed、catalog-rev 或 perm-hash 变更。
     */
    private boolean shouldBypassGates(SyncTrigger trigger, OpenClawSkillDeploySyncPayload payload) {
        if (trigger == SyncTrigger.POT_FIRST_READY) {
            return true;
        }
        if (userOpenClawSkillDeployDao.existsFailedByUserId(payload.getUserId())) {
            return true;
        }
        Long globalRev = readLong(redisService.get(OpenClawSkillDeployRedisKeys.CATALOG_REV));
        Long userRev = readLong(redisService.get(OpenClawSkillDeployRedisKeys.userCatalogRev(payload.getUserId())));
        if (globalRev != null && (userRev == null || globalRev > userRev)) {
            return true;
        }
        String currentPermHash = buildPermissionSnapshotHash(payload.getUserId(), payload.getGroupId());
        Object cachedPerm = redisService.get(OpenClawSkillDeployRedisKeys.permHash(
            payload.getUserId(), payload.getGroupId()));
        if (StringUtils.isNotBlank(currentPermHash) && !currentPermHash.equals(String.valueOf(cachedPerm))) {
            return true;
        }
        return false;
    }

    /** conv-sync key 存在则未到会话最小间隔 */
    private boolean shouldSkipByConversationInterval(String conversationId) {
        if (StringUtils.isBlank(conversationId)) {
            return false;
        }
        return redisService.exists(OpenClawSkillDeployRedisKeys.convSync(conversationId));
    }

    /** cooldown key 内且未过 cooldownSeconds 则跳过 */
    private boolean shouldSkipByUserCooldown(Long userId) {
        Object raw = redisService.get(OpenClawSkillDeployRedisKeys.cooldown(userId));
        if (raw == null) {
            return false;
        }
        try {
            long last = Long.parseLong(String.valueOf(raw));
            long elapsedMs = System.currentTimeMillis() - last;
            return elapsedMs < OpenClawSkillDeployConstants.COOLDOWN_SECONDS * 1000L;
        } catch (NumberFormatException ex) {
            return false;
        }
    }

    /**
     * sync 结束后写 user-catalog-rev、perm-hash；全 skip 且无失败时写 cooldown。
     */
    private void writeRedisSnapshots(OpenClawSkillDeploySyncPayload payload, SyncTrigger trigger,
        int addCount, int updateCount, int deleteCount, int failedCount) {
        Long globalRev = readLong(redisService.get(OpenClawSkillDeployRedisKeys.CATALOG_REV));
        if (globalRev != null) {
            redisService.set(OpenClawSkillDeployRedisKeys.userCatalogRev(payload.getUserId()), globalRev);
        }
        String permHash = buildPermissionSnapshotHash(payload.getUserId(), payload.getGroupId());
        if (StringUtils.isNotBlank(permHash)) {
            redisService.set(OpenClawSkillDeployRedisKeys.permHash(payload.getUserId(), payload.getGroupId()),
                permHash);
        }
        if (addCount + updateCount + deleteCount == 0 && failedCount == 0) {
            redisService.set(OpenClawSkillDeployRedisKeys.cooldown(payload.getUserId()),
                String.valueOf(System.currentTimeMillis()),
                (long) OpenClawSkillDeployConstants.COOLDOWN_SECONDS, TimeUnit.SECONDS);
        }
    }

    /** 权限 functionId 集合排序后 SHA-256，用于检测权限变更旁路 */
    private String buildPermissionSnapshotHash(Long userId, Long groupId) {
        if (userId == null || groupId == null) {
            return "";
        }
        Set<Long> permIds = functionAIBrainService.getPermissionFunctionIds(userId, groupId);
        if (CollectionUtils.isEmpty(permIds)) {
            return Sha256Utils.getSha256StrJava("");
        }
        List<Long> sorted = new ArrayList<>(permIds);
        Collections.sort(sorted);
        String joined = sorted.stream().map(String::valueOf).collect(Collectors.joining(","));
        return Sha256Utils.getSha256StrJava(joined);
    }

    /** payload.trigger 字符串 → 枚举 */
    private static SyncTrigger parseTrigger(String trigger) {
        if (SyncTrigger.POT_FIRST_READY.name().equals(trigger)) {
            return SyncTrigger.POT_FIRST_READY;
        }
        return SyncTrigger.CHAT_MESSAGE;
    }

    /** Redis 返回值 → Long */
    private static Long readLong(Object raw) {
        if (raw == null) {
            return null;
        }
        try {
            return Long.parseLong(String.valueOf(raw));
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    /** 日志脱敏截断 sha256 */
    private static String abbreviate(String text) {
        if (text == null || text.length() <= 8) {
            return text;
        }
        return text.substring(0, 8);
    }

    /** diff 期望侧单条：functionId、code、englishName、process_desc、来源时间快照 */
    private record DesiredSkill(Long functionId, String functionCode, String englishName, String processDesc,
        Date sourceUpdatedAt) {
    }

    /** diff 一行：operation + 期望/已下发引用（delete 时 desired 可为 null） */
    private record DiffLine(String operation, DesiredSkill desired, UserOpenClawSkillDeploy deployed) {
    }

    /** applyBatchResults 输出：失败条数 + add existed 后需立即 update 的行 */
    private record BatchApplyOutcome(int failed, List<DiffLine> immediateUpdates) {
    }
}
