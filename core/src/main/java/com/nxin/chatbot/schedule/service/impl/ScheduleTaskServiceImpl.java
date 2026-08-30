package com.nxin.chatbot.schedule.service.impl;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.digital.domain.function.FunctionDetail;
import com.nxin.chatbot.digital.service.function.FunctionDetailService;
import com.nxin.chatbot.schedule.config.ScheduleProperties;
import com.nxin.chatbot.schedule.dao.ScheduleTaskDefDao;
import com.nxin.chatbot.schedule.dao.ScheduleTaskInstanceDao;
import com.nxin.chatbot.schedule.domain.*;
import com.nxin.chatbot.schedule.dto.ScheduleTaskCreateRequest;
import com.nxin.chatbot.schedule.dto.SchedulePageRequest;
import com.nxin.chatbot.schedule.dto.ScheduleTaskOperateRequest;
import com.nxin.chatbot.schedule.dto.ScheduleTaskUpdateRequest;
import com.nxin.chatbot.schedule.enums.ExecuteModeEnum;
import com.nxin.chatbot.schedule.enums.PushTypeEnum;
import com.nxin.chatbot.schedule.enums.TaskSourceEnum;
import com.nxin.chatbot.schedule.enums.TaskStatusEnum;
import com.nxin.chatbot.schedule.exception.NonRetryableScheduleException;
import com.nxin.chatbot.schedule.exception.RetryableScheduleException;
import com.nxin.chatbot.schedule.service.CompanyTaskSyncService;
import com.nxin.chatbot.schedule.service.ExecutionChannelService;
import com.nxin.chatbot.schedule.service.ScheduleTaskService;
import com.nxin.chatbot.schedule.enums.ExecutorRouteStrategyEnum;
import com.nxin.chatbot.schedule.service.ScheduleExecutorService;
import com.nxin.chatbot.schedule.support.ScheduleExecutorUserIdsResolver;
import com.nxin.chatbot.schedule.support.ScheduleExecutorUserNamesResolver;
import com.nxin.chatbot.schedule.support.ScheduleStaggerPlanner;
import com.nxin.chatbot.schedule.support.ScheduleTaskFailureMessages;
import com.nxin.chatbot.schedule.support.ScheduleTaskSseNotifier;
import org.springframework.data.redis.core.StringRedisTemplate;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import com.nxin.chatbot.schedule.support.ScheduleCronPlanner;
import com.nxin.chatbot.schedule.support.ScheduleRedisSupport;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

/**
 * 方案 <b>阶段 A（注册）</b> 与 <b>阶段 D（Cron 续约）</b> 落点。
 * <p>
 * <b>写序 MUST</b>（与 §2.2.2 一致）：先在同一事务内提交 {@code schedule_task_def} 与首条 {@code schedule_task_instance}（INIT、快照），
 * 事务成功后再 {@link com.nxin.chatbot.schedule.support.ScheduleRedisSupport#zaddDelayed}。若 ZADD 失败，库内已有实例但可能永不入队，须依赖日志/监控与补偿（见 {@code ScheduleConfig} 模块说明）。
 * </p>
 * <p>
 * <b>快照</b>：{@link #newInstanceFromDef} 从定义拷贝执行相关字段，已生成实例不受后续改定义影响（与 §4.2 说明一致）。
 * </p>
 */
@Slf4j
@Service
public class ScheduleTaskServiceImpl implements ScheduleTaskService {
    private static final int DEFAULT_SYSTEM_ID = 1;

    @Resource
    private ScheduleTaskDefDao scheduleTaskDefDao;
    @Resource
    private ScheduleTaskInstanceDao scheduleTaskInstanceDao;
    @Resource
    private ScheduleRedisSupport scheduleRedisSupport;
    @Resource
    private CompanyTaskSyncService companyTaskSyncService;
    @Resource
    private ScheduleProperties scheduleProperties;
    @Resource
    private FunctionDetailService functionDetailService;
    @Resource
    private ExecutionChannelService executionChannelService;
    @Resource
    private ScheduleExecutorService scheduleExecutorService;
    @Resource
    private StringRedisTemplate stringRedisTemplate;
    @Resource
    private ScheduleTaskSseNotifier scheduleTaskSseNotifier;

    private static final String KEY_CRON_RENEW_PREFIX = "chatbot:schedule:cron-renew:";

    /**
     * 阶段 A：校验 → 写任务定义 → 算 {@code plan_trigger_time} → 写 INIT 实例 → 事务外 ZADD({@code instanceId}→score=触发时刻毫秒)。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public long createTask(ScheduleTaskCreateRequest request) {
        normalizeCreateExecutors(request);
        validate(request);
        ScheduleTaskDef def = new ScheduleTaskDef();
        def.setTaskCode("ST-" + System.currentTimeMillis() + "-" + ThreadLocalRandom.current().nextInt(1_000_000));
        def.setTaskName(request.getTaskName());
        def.setTaskDescMd(request.getTaskDescMd());
        def.setExecuteMode(StringUtils.isBlank(request.getExecuteMode()) ? ExecuteModeEnum.AGENT : request.getExecuteMode().trim().toUpperCase());
        def.setTaskSource(StringUtils.isBlank(request.getTaskSource()) ? TaskSourceEnum.MANUAL_CREATED : request.getTaskSource().trim());
        def.setDigitalHumanCode(request.getDigitalHumanCode());
        def.setTaskType(request.getTaskType());
        def.setSystemId(request.getSystemId() == null ? DEFAULT_SYSTEM_ID : request.getSystemId());
        def.setCronExpr(request.getCronExpr());
        def.setOnceTriggerTime(request.getOnceTriggerTime());
        def.setPayloadJson(request.getPayloadJson());
        List<Long> executorUserIds = ScheduleExecutorUserIdsResolver.resolve(request.getExecutorUserIds(), request.getExecutorUserId());
        List<String> executorUserNames = ScheduleExecutorUserNamesResolver.resolve(
                request.getExecutorUserNames(),
                request.getExecutorUserName(),
                request.getExecutorUserIds(),
                request.getExecutorUserId(),
                executorUserIds);
        def.setExecutorUserId(executorUserIds.get(0));
        def.setExecutorUserName(primaryExecutorName(executorUserNames));
        def.setExecutorRouteStrategy(normalizeRouteStrategy(request.getExecutorRouteStrategy()));
        def.setExecutorStaggerSeconds(resolveStaggerSeconds(request.getExecutorStaggerSeconds()));
        validateExecutorSpan(executorUserIds.size(), def.getExecutorStaggerSeconds(), def.getExecutorRouteStrategy());
        validatePayloadContext(request.getPayloadJson());
        def.setSkillId(request.getSkillId());
        int pt = request.getPushType() == null ? PushTypeEnum.CHAT.getCode() : request.getPushType();
        def.setPushType(pt);
        def.setEmailTo(request.getEmailTo());
        def.setRetryMax(3);
        def.setRetryBackoff("5s,30s,120s");
        def.setStatus(1);
        def.setIsDeleted(0);
        def.setTenantId(StringUtils.isBlank(request.getTenantId()) ? scheduleProperties.getDefaultTenant() : request.getTenantId());
        def.setCreatedBy(request.getOperatorUserId());
        def.setCreatedTime(new Date());
        scheduleTaskDefDao.insertSelective(def);
        scheduleExecutorService.replaceExecutors(def.getId(), executorUserIds, executorUserNames);
        Date plan = ScheduleCronPlanner.firstTrigger(def);
        if (plan == null) {
            throw new NonRetryableScheduleException("无法计算 plan_trigger_time（请检查 cron 或 once_trigger_time）");
        }
        enqueuePendingInstancesForDef(def, plan, "t-" + def.getId() + "-" + System.nanoTime());
        return def.getId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int updateTask(ScheduleTaskUpdateRequest request) {
        if (request == null || request.getTaskDefId() == null) {
            throw new NonRetryableScheduleException("taskDefId 不能为空");
        }
        ScheduleTaskDef current = mustGetDef(request.getTaskDefId());
        checkOperator(current, request.getOperatorUserId());
        if (current.getIsDeleted() != null && current.getIsDeleted() == 1) {
            throw new NonRetryableScheduleException("已删除任务不可编辑");
        }

        normalizeUpdateExecutors(request);
        ScheduleTaskDef merged = mergeForValidate(current, request);
        validateMerged(merged, request);

        ScheduleTaskDef update = new ScheduleTaskDef();
        update.setId(current.getId());
        update.setTaskName(request.getTaskName());
        update.setTaskDescMd(request.getTaskDescMd());
        update.setExecuteMode(normalizeNullable(request.getExecuteMode()));
        update.setTaskSource(normalizeNullable(request.getTaskSource()));
        update.setDigitalHumanCode(request.getDigitalHumanCode());
        update.setTaskType(request.getTaskType());
        update.setSystemId(request.getSystemId());
        update.setCronExpr(request.getCronExpr());
        update.setOnceTriggerTime(request.getOnceTriggerTime());
        update.setPayloadJson(request.getPayloadJson());
        if (request.getExecutorUserIds() != null || request.getExecutorUserId() != null) {
            List<Long> executorUserIds = ScheduleExecutorUserIdsResolver.resolve(request.getExecutorUserIds(), request.getExecutorUserId());
            List<String> executorUserNames = ScheduleExecutorUserNamesResolver.resolve(
                    request.getExecutorUserNames(),
                    request.getExecutorUserName(),
                    request.getExecutorUserIds(),
                    request.getExecutorUserId(),
                    executorUserIds);
            update.setExecutorUserId(executorUserIds.get(0));
            update.setExecutorUserName(primaryExecutorName(executorUserNames));
        }
        if (request.getExecutorRouteStrategy() != null) {
            update.setExecutorRouteStrategy(normalizeRouteStrategy(request.getExecutorRouteStrategy()));
        }
        if (request.getExecutorStaggerSeconds() != null) {
            update.setExecutorStaggerSeconds(request.getExecutorStaggerSeconds());
        }
        update.setSkillId(request.getSkillId());
        update.setPushType(request.getPushType());
        update.setEmailTo(request.getEmailTo());
        update.setTenantId(request.getTenantId());
        update.setUpdatedBy(request.getOperatorUserId());
        int n = scheduleTaskDefDao.updateByPrimaryKeySelective(update);
        if (n > 0) {
            ScheduleTaskDef latestDef = mustGetDef(current.getId());
            if (request.getExecutorUserIds() != null || request.getExecutorUserId() != null) {
                List<Long> executorUserIds = ScheduleExecutorUserIdsResolver.resolve(
                        request.getExecutorUserIds(),
                        request.getExecutorUserId() != null ? request.getExecutorUserId() : latestDef.getExecutorUserId());
                List<String> executorUserNames = ScheduleExecutorUserNamesResolver.resolve(
                        request.getExecutorUserNames(),
                        request.getExecutorUserName(),
                        request.getExecutorUserIds(),
                        request.getExecutorUserId(),
                        executorUserIds);
                scheduleExecutorService.replaceExecutors(latestDef.getId(), executorUserIds, executorUserNames);
                latestDef = mustGetDef(current.getId());
            }
            validateExecutorSpan(
                    scheduleExecutorService.listActiveUserIds(latestDef.getId()).size(),
                    latestDef.getExecutorStaggerSeconds(),
                    latestDef.getExecutorRouteStrategy());
            validatePayloadContext(latestDef.getPayloadJson());
            rescheduleAfterDefChange(latestDef, "任务已编辑重排");
        }
        return n;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int pauseTask(Long taskDefId, Long operatorUserId) {
        ScheduleTaskDef def = mustGetDef(taskDefId);
        checkOperator(def, operatorUserId);
        int n = scheduleTaskDefDao.updateStatusById(taskDefId, 0, operatorUserId, new Date());
        if (n > 0) {
            clearAllPendingForTask(taskDefId, "任务已暂停");
        }
        return n;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int resumeTask(Long taskDefId, Long operatorUserId) {
        ScheduleTaskDef def = mustGetDef(taskDefId);
        checkOperator(def, operatorUserId);
        if (def.getIsDeleted() != null && def.getIsDeleted() == 1) {
            throw new NonRetryableScheduleException("已删除任务不可恢复");
        }
        int n = scheduleTaskDefDao.updateStatusById(taskDefId, 1, operatorUserId, new Date());
        if (n > 0) {
            ScheduleTaskDef latestDef = mustGetDef(taskDefId);
            rescheduleAfterDefChange(latestDef, "任务已恢复重排");
        }
        return n;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int deleteTask(Long taskDefId, Long operatorUserId) {
        ScheduleTaskDef def = mustGetDef(taskDefId);
        checkOperator(def, operatorUserId);
        int n = scheduleTaskDefDao.softDeleteById(taskDefId, operatorUserId, new Date());
        if (n > 0) {
            clearAllPendingForTask(taskDefId, "任务已删除");
        }
        return n;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public long triggerNow(Long taskDefId, Long operatorUserId) {
        ScheduleTaskOperateRequest req = new ScheduleTaskOperateRequest();
        req.setTaskDefId(taskDefId);
        return triggerNow(req, operatorUserId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public long triggerNow(ScheduleTaskOperateRequest request, Long operatorUserId) {
        Long taskDefId = request == null ? null : request.getTaskDefId();
        ScheduleTaskDef def = mustGetDef(taskDefId);
        checkOperator(def, operatorUserId);
        if (def.getIsDeleted() != null && def.getIsDeleted() == 1) {
            throw new NonRetryableScheduleException("已删除任务不可立即执行");
        }
        if (def.getStatus() == null || def.getStatus() == 0) {
            throw new NonRetryableScheduleException("任务已暂停，不允许立即执行");
        }
        List<Long> executorUserIds = scheduleExecutorService.listActiveUserIds(def.getId());
        if (executorUserIds.isEmpty()) {
            executorUserIds = List.of(def.getExecutorUserId());
        }
        ExecutorRouteStrategyEnum strategy = scheduleExecutorService.resolveStrategy(def);
        if (strategy == ExecutorRouteStrategyEnum.ALL && executorUserIds.size() > 1) {
            long firstId = -1L;
            for (Long userId : executorUserIds) {
                long id = triggerNowForExecutor(def, request, operatorUserId, userId, 0);
                if (firstId < 0) {
                    firstId = id;
                }
            }
            return firstId;
        }
        Long userId = strategy == ExecutorRouteStrategyEnum.ROUND_ROBIN
                ? scheduleExecutorService.pickRoundRobin(def, executorUserIds)
                : strategy == ExecutorRouteStrategyEnum.RANDOM
                ? scheduleExecutorService.pickRandom(executorUserIds)
                : executorUserIds.get(0);
        return triggerNowForExecutor(def, request, operatorUserId, userId, 0);
    }

    private long triggerNowForExecutor(ScheduleTaskDef def, ScheduleTaskOperateRequest request, Long operatorUserId,
                                       Long executorUserId, int staggerIndex) {
        ScheduleTaskInstance inst = newInstanceFromDef(def, new Date(), executorUserId, staggerIndex);
        String traceId = request == null ? null : request.getTraceId();
        String finalTraceId;
        if (traceId == null || traceId.isBlank()) {
            finalTraceId = "t-" + def.getId() + "-now-" + System.currentTimeMillis();
        } else {
            finalTraceId = traceId.trim();
        }
        inst.setTraceId(finalTraceId);
        if (request != null && StringUtils.isNotBlank(request.getResultConversationId())) {
            inst.setResultConversationId(request.getResultConversationId().trim());
        }
        scheduleTaskInstanceDao.insertSelective(inst);
        TaskExecutionResult result = executeNowWithChannel(inst, def);
        if (result == null || !result.isSuccess()) {
            String hint = result != null && StringUtils.isNotBlank(result.getResultMessage())
                    ? result.getResultMessage()
                    : ScheduleTaskFailureMessages.DEFAULT_HINT;
            throw new NonRetryableScheduleException(hint);
        }
        return inst.getId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int cancelInstance(Long taskInstanceId, Long operatorUserId) {
        ScheduleTaskInstance inst = scheduleTaskInstanceDao.selectByPrimaryKey(taskInstanceId);
        if (inst == null) {
            throw new NonRetryableScheduleException("任务实例不存在: " + taskInstanceId);
        }
        if (operatorUserId == null) {
            throw new NonRetryableScheduleException("operatorUserId 不能为空");
        }
        if (inst.getExecutorUserId() == null) {
            throw new NonRetryableScheduleException("任务实例执行人为空，禁止取消");
        }
        ScheduleTaskDef def = mustGetDef(inst.getTaskDefId());
        boolean isExecutor = operatorUserId.equals(inst.getExecutorUserId());
        boolean isCreator = def.getCreatedBy() != null && operatorUserId.equals(def.getCreatedBy());
        if (!isExecutor && !isCreator) {
            throw new NonRetryableScheduleException("仅执行人或创建人可取消实例");
        }
        scheduleRedisSupport.zremDelayed(taskInstanceId);
        return scheduleTaskInstanceDao.markCancelledByStatuses(taskInstanceId, new Date(), "用户取消",
                TaskStatusEnum.INIT.getCode(), TaskStatusEnum.READY.getCode(), TaskStatusEnum.RUNNING.getCode());
    }

    @Override
    public JSONObject listCreatedTasks(SchedulePageRequest request) {
        JSONObject result = emptyPageResult(request);
        if (request == null || request.getUserId() == null) {
            return result;
        }
        normalizePageInfo(request);
        int total = scheduleTaskDefDao.countByCreatedBy(request);
        result.put("total", total);
        if (total > 0) {
            result.put("list", enrichExecutorDisplayList(scheduleTaskDefDao.listByCreatedBy(request)));
        }
        return result;
    }

    @Override
    public JSONObject listMyTasks(SchedulePageRequest request) {
        JSONObject result = emptyPageResult(request);
        if (request == null || request.getUserId() == null) {
            return result;
        }
        normalizePageInfo(request);
        int total = scheduleTaskDefDao.countByExecutorUserId(request);
        result.put("total", total);
        if (total > 0) {
            result.put("list", enrichExecutorDisplayList(scheduleTaskDefDao.listByExecutorUserId(request)));
        }
        return result;
    }

    @Override
    public JSONObject listMyTaskInstances(SchedulePageRequest request) {
        JSONObject result = emptyPageResult(request);
        if (request == null || request.getUserId() == null) {
            return result;
        }
        normalizePageInfo(request);
        int total = scheduleTaskInstanceDao.countAllByExecutorUserId(request);
        result.put("total", total);
        if (total > 0) {
            result.put("list", scheduleTaskInstanceDao.listAllByExecutorUserId(request));
        }
        return result;
    }

    @Override
    public JSONObject listMyTaskConversations(SchedulePageRequest request) {
        JSONObject result = emptyPageResult(request);
        if (request == null || request.getUserId() == null) {
            return result;
        }
        normalizePageInfo(request);
        int total = scheduleTaskInstanceDao.countByExecutorUserIdWithConversation(request);
        result.put("total", total);
        if (total > 0) {
            List<ScheduleTaskInstance> instances = scheduleTaskInstanceDao.listByExecutorUserId(request);
            result.put("list", enrichConversationItems(instances));
        }
        return result;
    }

    @Override
    public JSONObject listInstancesByTask(SchedulePageRequest request) {
        JSONObject result = emptyPageResult(request);
        if (request == null || request.getUserId() == null || request.getTaskDefId() == null) {
            return result;
        }
        normalizePageInfo(request);
        ScheduleTaskDef def = mustGetDef(request.getTaskDefId());
        result.put("taskDefId", request.getTaskDefId());
        boolean isCreator = request.getUserId().equals(def.getCreatedBy());
        boolean isExecutor = scheduleExecutorService.isActiveExecutor(def.getId(), request.getUserId())
                || request.getUserId().equals(def.getExecutorUserId());
        if (!isCreator && !isExecutor) {
            throw new NonRetryableScheduleException("无权查看该任务实例");
        }
        int total;
        if (isCreator) {
            total = scheduleTaskInstanceDao.countByTaskDefId(request);
            if (total > 0) {
                result.put("list", scheduleTaskInstanceDao.listByTaskDefId(request));
            }
        } else {
            request.setUserId(request.getUserId());
            total = scheduleTaskInstanceDao.countByTaskDefIdAndExecutor(request);
            if (total > 0) {
                result.put("list", scheduleTaskInstanceDao.listByTaskDefIdAndExecutor(request));
            }
        }
        result.put("total", total);
        return result;
    }

    private void validateExecutorList(ScheduleTaskCreateRequest r) {
        requireExecutorIds(r.getExecutorUserIds(), r.getExecutorUserId());
    }

    private void requireExecutorIds(List<Long> executorUserIds, Long executorUserId) {
        List<Long> ids = ScheduleExecutorUserIdsResolver.resolve(executorUserIds, executorUserId);
        if (ids.isEmpty()) {
            throw new NonRetryableScheduleException("executorUserId 或 executorUserIds 不能为空");
        }
    }

    private void normalizeCreateExecutors(ScheduleTaskCreateRequest r) {
        if (r == null) {
            return;
        }
        List<Long> ids = ScheduleExecutorUserIdsResolver.resolve(r.getExecutorUserIds(), r.getExecutorUserId());
        if (ids.isEmpty()) {
            return;
        }
        r.setExecutorUserIds(ids);
        if (r.getExecutorUserId() == null) {
            r.setExecutorUserId(ids.get(0));
        }
    }

    private void normalizeUpdateExecutors(ScheduleTaskUpdateRequest r) {
        if (r == null) {
            return;
        }
        List<Long> ids = ScheduleExecutorUserIdsResolver.resolve(r.getExecutorUserIds(), r.getExecutorUserId());
        if (ids.isEmpty()) {
            return;
        }
        r.setExecutorUserIds(ids);
        if (r.getExecutorUserId() == null) {
            r.setExecutorUserId(ids.get(0));
        }
    }

    private void validate(ScheduleTaskCreateRequest r) {
        if (r == null || StringUtils.isBlank(r.getTaskName())) {
            throw new NonRetryableScheduleException("taskName 必填");
        }
        if (StringUtils.isBlank(r.getCronExpr()) && r.getOnceTriggerTime() == null) {
            throw new NonRetryableScheduleException("cron_expr 与 once_trigger_time 至少填一个");
        }
        if (StringUtils.isBlank(r.getCronExpr()) && r.getOnceTriggerTime() != null
                && r.getOnceTriggerTime().before(new Date())) {
            throw new NonRetryableScheduleException("once_trigger_time 不能早于当前时间");
        }
        validateExecutorList(r);
        if (r.getSystemId() != null && r.getSystemId() <= 0) {
            throw new NonRetryableScheduleException("system_id 必须为正整数");
        }
        int pt = r.getPushType() == null ? PushTypeEnum.CHAT.getCode() : r.getPushType();
        if (pt == PushTypeEnum.EMAIL.getCode() && StringUtils.isBlank(r.getEmailTo())) {
            throw new NonRetryableScheduleException("push_type=邮件时 email_to 必填");
        }
        if (StringUtils.isNotBlank(r.getSkillId())) {
            FunctionDetail fd = functionDetailService.selectByCode(r.getSkillId());
            if (fd == null) {
                throw new NonRetryableScheduleException("技能不存在: " + r.getSkillId());
            }
        }
    }

    private void validateMerged(ScheduleTaskDef d, ScheduleTaskUpdateRequest request) {
        if (d == null || StringUtils.isBlank(d.getTaskName())) {
            throw new NonRetryableScheduleException("taskName 必填");
        }
        if (StringUtils.isBlank(d.getCronExpr()) && d.getOnceTriggerTime() == null) {
            throw new NonRetryableScheduleException("cron_expr 与 once_trigger_time 至少填一个");
        }
        if (StringUtils.isBlank(d.getCronExpr()) && d.getOnceTriggerTime() != null
                && d.getOnceTriggerTime().before(new Date())) {
            throw new NonRetryableScheduleException("once_trigger_time 不能早于当前时间");
        }
        if (request != null && (request.getExecutorUserIds() != null || request.getExecutorUserId() != null)) {
            requireExecutorIds(request.getExecutorUserIds(), request.getExecutorUserId());
        } else {
            requireExecutorIds(null, d.getExecutorUserId());
        }
        validatePayloadContext(d.getPayloadJson());
        if (d.getSystemId() != null && d.getSystemId() <= 0) {
            throw new NonRetryableScheduleException("system_id 必须为正整数");
        }
        int pt = d.getPushType() == null ? PushTypeEnum.CHAT.getCode() : d.getPushType();
        if (pt == PushTypeEnum.EMAIL.getCode() && StringUtils.isBlank(d.getEmailTo())) {
            throw new NonRetryableScheduleException("push_type=邮件时 email_to 必填");
        }
        if (StringUtils.isNotBlank(d.getSkillId())) {
            FunctionDetail fd = functionDetailService.selectByCode(d.getSkillId());
            if (fd == null) {
                throw new NonRetryableScheduleException("技能不存在: " + d.getSkillId());
            }
        }
    }

    private ScheduleTaskDef mergeForValidate(ScheduleTaskDef current, ScheduleTaskUpdateRequest request) {
        ScheduleTaskDef d = new ScheduleTaskDef();
        d.setTaskName(request.getTaskName() != null ? request.getTaskName() : current.getTaskName());
        d.setTaskDescMd(request.getTaskDescMd() != null ? request.getTaskDescMd() : current.getTaskDescMd());
        d.setExecuteMode(request.getExecuteMode() != null ? normalizeNullable(request.getExecuteMode()) : current.getExecuteMode());
        d.setTaskSource(request.getTaskSource() != null ? normalizeNullable(request.getTaskSource()) : current.getTaskSource());
        d.setDigitalHumanCode(request.getDigitalHumanCode() != null ? request.getDigitalHumanCode() : current.getDigitalHumanCode());
        d.setTaskType(request.getTaskType() != null ? request.getTaskType() : current.getTaskType());
        d.setSystemId(request.getSystemId() != null ? request.getSystemId() : current.getSystemId());
        d.setCronExpr(request.getCronExpr() != null ? request.getCronExpr() : current.getCronExpr());
        d.setOnceTriggerTime(request.getOnceTriggerTime() != null ? request.getOnceTriggerTime() : current.getOnceTriggerTime());
        d.setPayloadJson(request.getPayloadJson() != null ? request.getPayloadJson() : current.getPayloadJson());
        if (request.getExecutorUserIds() != null || request.getExecutorUserId() != null) {
            List<Long> ids = ScheduleExecutorUserIdsResolver.resolve(request.getExecutorUserIds(), request.getExecutorUserId());
            d.setExecutorUserId(ids.isEmpty() ? current.getExecutorUserId() : ids.get(0));
        } else {
            d.setExecutorUserId(current.getExecutorUserId());
        }
        d.setExecutorRouteStrategy(request.getExecutorRouteStrategy() != null
                ? normalizeRouteStrategy(request.getExecutorRouteStrategy())
                : current.getExecutorRouteStrategy());
        d.setExecutorStaggerSeconds(request.getExecutorStaggerSeconds() != null
                ? request.getExecutorStaggerSeconds()
                : current.getExecutorStaggerSeconds());
        d.setSkillId(request.getSkillId() != null ? request.getSkillId() : current.getSkillId());
        d.setPushType(request.getPushType() != null ? request.getPushType() : current.getPushType());
        d.setEmailTo(request.getEmailTo() != null ? request.getEmailTo() : current.getEmailTo());
        d.setTenantId(request.getTenantId() != null ? request.getTenantId() : current.getTenantId());
        return d;
    }

    private static String normalizeNullable(String value) {
        if (value == null) {
            return null;
        }
        return value.trim().toUpperCase();
    }

    private static ScheduleTaskInstance newInstanceFromDef(ScheduleTaskDef def, Date plan, Long executorUserId, int staggerIndex) {
        ScheduleTaskInstance n = new ScheduleTaskInstance();
        n.setTaskDefId(def.getId());
        n.setPlanTriggerTime(plan);
        n.setStatus(TaskStatusEnum.INIT.getCode());
        n.setRetryCount(0);
        n.setExecutorUserId(executorUserId != null ? executorUserId : def.getExecutorUserId());
        n.setStaggerIndex(staggerIndex);
        n.setSkillId(def.getSkillId());
        n.setPushType(def.getPushType());
        n.setEmailTo(def.getEmailTo());
        n.setPayloadJson(def.getPayloadJson());
        n.setExecuteMode(def.getExecuteMode());
        n.setTaskSource(def.getTaskSource());
        n.setDigitalHumanCode(def.getDigitalHumanCode());
        n.setSystemId(def.getSystemId());
        return n;
    }

    /**
     * 立即执行路径：不再入 delayed 队列，实例落库后直接使用执行通道触发。
     */
    private TaskExecutionResult executeNowWithChannel(ScheduleTaskInstance inst, ScheduleTaskDef def) {
        Date now = new Date();
        int ok = scheduleTaskInstanceDao.casUpdateStatus(
                inst.getId(), TaskStatusEnum.INIT.getCode(), TaskStatusEnum.RUNNING.getCode(), now, "trigger-now");
        if (ok == 0) {
            throw new NonRetryableScheduleException("立即执行状态抢占失败");
        }
        long t0 = System.currentTimeMillis();
        companyTaskSyncService.enqueueInProgress(inst);
        try {
            TaskExecutionResult r = executionChannelService.execute(inst, def);
            long cost = System.currentTimeMillis() - t0;
            if (r != null && r.isSuccess()) {
                scheduleTaskInstanceDao.markSuccess(inst.getId(), r.getResultCode() == null ? "OK" : r.getResultCode(),
                        r.getResultMessage(), cost, r.getResultConversationId(), new Date());
                companyTaskSyncService.enqueueTerminal(inst, "OK");
                onInstanceSuccessForCron(def, inst);
                return r;
            }
            String code = r == null ? "FAIL" : r.getResultCode();
            String msg = r == null ? "执行失败" : r.getResultMessage();
            String hint = ScheduleTaskFailureMessages.toUserHint(code, msg);
            scheduleTaskInstanceDao.markFailed(inst.getId(), code, msg, cost, new Date());
            companyTaskSyncService.enqueueTerminal(inst, "FAIL");
            notifyImmediateFailure(inst, def, hint);
            return TaskExecutionResult.builder().success(false).resultCode(code).resultMessage(hint).build();
        } catch (NonRetryableScheduleException ex) {
            long cost = System.currentTimeMillis() - t0;
            String hint = ScheduleTaskFailureMessages.toUserHint("NRE", ex.getMessage());
            scheduleTaskInstanceDao.markFailed(inst.getId(), "NRE", ex.getMessage(), cost, new Date());
            companyTaskSyncService.enqueueTerminal(inst, "NRE");
            notifyImmediateFailure(inst, def, hint);
            return TaskExecutionResult.builder().success(false).resultCode("NRE").resultMessage(hint).build();
        } catch (RetryableScheduleException ex) {
            long cost = System.currentTimeMillis() - t0;
            String hint = ScheduleTaskFailureMessages.toUserHint("RE", ex.getMessage());
            scheduleTaskInstanceDao.markFailed(inst.getId(), "RE", ex.getMessage(), cost, new Date());
            companyTaskSyncService.enqueueTerminal(inst, "RE");
            notifyImmediateFailure(inst, def, hint);
            return TaskExecutionResult.builder().success(false).resultCode("RE").resultMessage(hint).build();
        } catch (RuntimeException ex) {
            long cost = System.currentTimeMillis() - t0;
            scheduleTaskInstanceDao.markFailed(inst.getId(), "EX", ex.getClass().getSimpleName() + ":" + ex.getMessage(), cost, new Date());
            companyTaskSyncService.enqueueTerminal(inst, "EX");
            notifyImmediateFailure(inst, def, ScheduleTaskFailureMessages.DEFAULT_HINT);
            return TaskExecutionResult.builder().success(false).resultCode("EX")
                    .resultMessage(ScheduleTaskFailureMessages.DEFAULT_HINT).build();
        }
    }

    private void notifyImmediateFailure(ScheduleTaskInstance inst, ScheduleTaskDef def, String hint) {
        if (inst == null || StringUtils.isBlank(inst.getTraceId())) {
            return;
        }
        String humanCode = StringUtils.isNotBlank(inst.getDigitalHumanCode())
                ? inst.getDigitalHumanCode()
                : (def == null ? null : def.getDigitalHumanCode());
        scheduleTaskSseNotifier.pushImmediateFailure(
                inst.getTraceId(), inst.getResultConversationId(), humanCode, hint);
    }

    /**
     * 阶段 D：仅当本实例 SUCCESS 且定义为 Cron 时，用<strong>当前定义行</strong>再快照一条 INIT 并 ZADD 下一触发点（不覆写历史实例行）。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void onInstanceSuccessForCron(ScheduleTaskDef def, ScheduleTaskInstance finished) {
        if (def == null || finished == null) {
            return;
        }
        if (def.getIsDeleted() != null && def.getIsDeleted() == 1) {
            return;
        }
        if (def.getStatus() == null || def.getStatus() == 0) {
            return;
        }
        if (StringUtils.isBlank(def.getCronExpr())) {
            return;
        }
        def = scheduleTaskDefDao.selectByPrimaryKey(def.getId());
        if (def == null) {
            return;
        }
        Date next = ScheduleCronPlanner.nextAfterCron(def, resolveCronBaseTime(finished, def));
        if (next == null) {
            return;
        }
        if (shouldDeferCronRenewForMultiExecutorBatch(def, finished)) {
            log.info("Cron 续约延后：同批次仍有待执行实例 taskDefId={} finishedInstanceId={}",
                    def.getId(), finished.getId());
            return;
        }
        if (!tryAcquireCronRenew(def, finished)) {
            return;
        }
        enqueuePendingInstancesForDef(def, next, "t-" + def.getId() + "-next-" + System.currentTimeMillis());
    }

    /**
     * ALL 策略多执行人：须等同批次全部实例执行完毕后再 Cron 续约，否则 enqueue 下一周期时会
     * clearPendingInstances 误取消本周期尚未触发的错位实例（生产 taskDefId=44 即此问题）。
     */
    private boolean shouldDeferCronRenewForMultiExecutorBatch(ScheduleTaskDef def, ScheduleTaskInstance finished) {
        if (def == null || finished == null || finished.getId() == null) {
            return false;
        }
        if (scheduleExecutorService.resolveStrategy(def) != ExecutorRouteStrategyEnum.ALL) {
            return false;
        }
        List<Long> userIds = scheduleExecutorService.listActiveUserIds(def.getId());
        if (userIds.size() <= 1) {
            return false;
        }
        Date base = resolveCronBaseTime(finished, def);
        int batchSpanSeconds = resolveStaggerSeconds(def.getExecutorStaggerSeconds());
        long batchEndMs = base.getTime() + ScheduleStaggerPlanner.batchSpanMs(batchSpanSeconds, userIds.size());
        List<ScheduleTaskInstance> pending = scheduleTaskInstanceDao.listPendingByTaskDefId(def.getId());
        if (pending == null || pending.isEmpty()) {
            return false;
        }
        for (ScheduleTaskInstance inst : pending) {
            if (finished.getId().equals(inst.getId())) {
                continue;
            }
            Date plan = inst.getPlanTriggerTime();
            if (plan == null) {
                return true;
            }
            long t = plan.getTime();
            if (t >= base.getTime() && t <= batchEndMs) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void clearAllPendingForTask(Long taskDefId, String reason) {
        if (taskDefId == null) {
            return;
        }
        List<ScheduleTaskInstance> list = scheduleTaskInstanceDao.listPendingByTaskDefId(taskDefId);
        for (ScheduleTaskInstance i : list) {
            scheduleRedisSupport.zremDelayed(i.getId());
            scheduleTaskInstanceDao.markCancelledByStatuses(i.getId(), new Date(), reason,
                    TaskStatusEnum.INIT.getCode(), TaskStatusEnum.READY.getCode(), TaskStatusEnum.RUNNING.getCode());
        }
    }

    @Override
    public void clearPendingInstances(Long taskDefId, Long executorUserId, String reason) {
        if (taskDefId == null || executorUserId == null) {
            return;
        }
        List<ScheduleTaskInstance> list = scheduleTaskInstanceDao.listPendingByTaskDefIdAndExecutor(taskDefId, executorUserId);
        for (ScheduleTaskInstance i : list) {
            scheduleRedisSupport.zremDelayed(i.getId());
            scheduleTaskInstanceDao.markCancelledByStatuses(i.getId(), new Date(), reason,
                    TaskStatusEnum.INIT.getCode(), TaskStatusEnum.READY.getCode(), TaskStatusEnum.RUNNING.getCode());
        }
    }

    private void enqueuePendingInstancesForDef(ScheduleTaskDef def, Date basePlan, String tracePrefix) {
        if (def.getId() == null) {
            throw new NonRetryableScheduleException("任务定义缺少 id");
        }
        List<Long> userIds = scheduleExecutorService.listActiveUserIds(def.getId());
        if (userIds.isEmpty()) {
            if (def.getExecutorUserId() == null) {
                throw new NonRetryableScheduleException("任务定义缺少执行人");
            }
            userIds = List.of(def.getExecutorUserId());
        }
        ExecutorRouteStrategyEnum strategy = scheduleExecutorService.resolveStrategy(def);
        int batchSpanSeconds = resolveStaggerSeconds(def.getExecutorStaggerSeconds());
        if (strategy != ExecutorRouteStrategyEnum.ALL) {
            clearAllPendingForTask(def.getId(), "登记唯一待执行实例");
            Long userId = strategy == ExecutorRouteStrategyEnum.ROUND_ROBIN
                    ? scheduleExecutorService.pickRoundRobin(def, userIds)
                    : scheduleExecutorService.pickRandom(userIds);
            enqueueSinglePendingInstance(def, basePlan, userId, 0, tracePrefix + "-" + userId);
            return;
        }
        for (int i = 0; i < userIds.size(); i++) {
            Long userId = userIds.get(i);
            Date plan = ScheduleStaggerPlanner.applyStagger(basePlan, i, userIds.size(), batchSpanSeconds);
            enqueueSinglePendingInstance(def, plan, userId, i, tracePrefix + "-" + userId);
        }
    }

    /**
     * 同任务、同执行人仅保留一条待执行实例：先清理 DB 待执行行与 delayed，再落库并入队。
     */
    private void enqueueSinglePendingInstance(ScheduleTaskDef def, Date plan, Long executorUserId, int staggerIndex, String traceId) {
        if (def.getId() == null || executorUserId == null) {
            throw new NonRetryableScheduleException("任务定义缺少 id 或 executor_user_id");
        }
        clearPendingInstances(def.getId(), executorUserId, "登记唯一待执行实例");
        ScheduleTaskInstance inst = newInstanceFromDef(def, plan, executorUserId, staggerIndex);
        inst.setTraceId(traceId);
        scheduleTaskInstanceDao.insertSelective(inst);
        try {
            scheduleRedisSupport.zaddDelayed(inst.getId(), plan.getTime());
        } catch (RuntimeException e) {
            log.error("ZADD delayed failed after DB commit instanceId={} : {}", inst.getId(), e.getMessage(), e);
        }
        if (!scheduleProperties.isEnabled()) {
            log.warn("schedule module is disabled, task will stay INIT until enabled. taskDefId={}, instanceId={}, planTriggerTime={}",
                    def.getId(), inst.getId(), plan);
        }
        companyTaskSyncService.enqueueAfterInit(inst);
    }

    private void rescheduleAfterDefChange(ScheduleTaskDef latestDef, String reason) {
        if (latestDef == null || latestDef.getId() == null) {
            return;
        }
        clearAllPendingForTask(latestDef.getId(), reason);
        if (latestDef.getStatus() != null && latestDef.getStatus() == 1) {
            Date next = ScheduleCronPlanner.firstTrigger(latestDef);
            if (next != null) {
                enqueuePendingInstancesForDef(latestDef, next, "t-" + latestDef.getId() + "-reschedule-" + System.currentTimeMillis());
            }
        }
    }

    private boolean tryAcquireCronRenew(ScheduleTaskDef def, ScheduleTaskInstance finished) {
        if (scheduleExecutorService.resolveStrategy(def) != ExecutorRouteStrategyEnum.ALL) {
            return true;
        }
        Date base = resolveCronBaseTime(finished, def);
        String key = KEY_CRON_RENEW_PREFIX + def.getId() + ":" + base.getTime();
        Boolean ok = stringRedisTemplate.opsForValue().setIfAbsent(key, "1", 7, TimeUnit.DAYS);
        return Boolean.TRUE.equals(ok);
    }

    private Date resolveCronBaseTime(ScheduleTaskInstance finished, ScheduleTaskDef def) {
        if (finished == null || finished.getPlanTriggerTime() == null) {
            return new Date();
        }
        int staggerIndex = finished.getStaggerIndex() == null ? 0 : finished.getStaggerIndex();
        int batchSpanSeconds = resolveStaggerSeconds(def.getExecutorStaggerSeconds());
        int executorCount = Math.max(1, scheduleExecutorService.listActiveUserIds(def.getId()).size());
        if (staggerIndex <= 0 || batchSpanSeconds <= 0 || executorCount <= 1) {
            return finished.getPlanTriggerTime();
        }
        long offsetMs = ScheduleStaggerPlanner.offsetMs(staggerIndex, executorCount, batchSpanSeconds);
        return new Date(finished.getPlanTriggerTime().getTime() - offsetMs);
    }

    private int resolveStaggerSeconds(Integer staggerSeconds) {
        return staggerSeconds == null ? scheduleProperties.getExecutorStaggerDefaultSeconds() : staggerSeconds;
    }

    private static String normalizeRouteStrategy(String raw) {
        return ExecutorRouteStrategyEnum.from(raw).name();
    }

    private void validateExecutorSpan(int executorCount, Integer staggerSeconds, String routeStrategy) {
        if (ExecutorRouteStrategyEnum.from(routeStrategy) != ExecutorRouteStrategyEnum.ALL) {
            return;
        }
        ScheduleStaggerPlanner.validateSpan(
                executorCount,
                resolveStaggerSecondsForValidate(staggerSeconds),
                scheduleProperties.getExecutorStaggerMaxSpanSeconds(),
                scheduleProperties.getExecutorStaggerMaxIntervalSeconds());
    }

    private int resolveStaggerSecondsForValidate(Integer staggerSeconds) {
        return staggerSeconds == null ? scheduleProperties.getExecutorStaggerDefaultSeconds() : staggerSeconds;
    }

    private static void validatePayloadContext(String payloadJson) {
        if (StringUtils.isBlank(payloadJson)) {
            return;
        }
        try {
            JSONObject o = JSONObject.parseObject(payloadJson);
            if (StringUtils.isBlank(o.getString("groupId")) || StringUtils.isBlank(o.getString("enterpriseId"))) {
                throw new NonRetryableScheduleException("payload_json 须包含 groupId 与 enterpriseId");
            }
        } catch (NonRetryableScheduleException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            throw new NonRetryableScheduleException("payload_json 非合法 JSON");
        }
    }

    private ScheduleTaskDef mustGetDef(Long taskDefId) {
        if (taskDefId == null) {
            throw new NonRetryableScheduleException("taskDefId 不能为空");
        }
        ScheduleTaskDef def = scheduleTaskDefDao.selectByPrimaryKey(taskDefId);
        if (def == null) {
            throw new NonRetryableScheduleException("任务不存在: " + taskDefId);
        }
        return def;
    }

    private void checkOperator(ScheduleTaskDef def, Long operatorUserId) {
        if (operatorUserId == null) {
            throw new NonRetryableScheduleException("operatorUserId 不能为空");
        }
        if (def.getCreatedBy() == null) {
            throw new NonRetryableScheduleException("任务创建人为空，禁止操作");
        }
        if (!operatorUserId.equals(def.getCreatedBy())) {
            throw new NonRetryableScheduleException("仅创建人可操作任务");
        }
    }

    private static JSONObject emptyPageResult(SchedulePageRequest request) {
        JSONObject r = new JSONObject();
        r.put("total", 0);
        r.put("list", List.of());
        return r;
    }

    private static void normalizePageInfo(SchedulePageRequest request) {
        if (request == null) {
            return;
        }
        Integer pageSize = request.getPageSize();
        int safePageSize = pageSize == null || pageSize < 1 ? 20 : Math.min(pageSize, 200);
        request.setPageSize(safePageSize);
    }

    private List<JSONObject> enrichConversationItems(List<ScheduleTaskInstance> instances) {
        if (instances == null || instances.isEmpty()) {
            return List.of();
        }
        Map<Long, ScheduleTaskDef> defMap = new HashMap<>();
        List<Long> taskDefIds = instances.stream()
                .map(ScheduleTaskInstance::getTaskDefId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (!taskDefIds.isEmpty()) {
            List<ScheduleTaskDef> defs = scheduleTaskDefDao.selectByIds(taskDefIds);
            if (defs != null) {
                for (ScheduleTaskDef def : defs) {
                    if (def.getId() != null) {
                        defMap.put(def.getId(), def);
                    }
                }
            }
        }
        List<JSONObject> items = new ArrayList<>(instances.size());
        for (ScheduleTaskInstance instance : instances) {
            ScheduleTaskDef def = instance.getTaskDefId() == null ? null : defMap.get(instance.getTaskDefId());
            JSONObject item = new JSONObject();
            item.put("taskInstanceId", instance.getId());
            item.put("taskDefId", instance.getTaskDefId());
            item.put("resultConversationId", instance.getResultConversationId());
            item.put("traceId", instance.getTraceId());
            item.put("instanceStatus", instance.getStatus());
            item.put("planTriggerTime", instance.getPlanTriggerTime());
            item.put("actualTriggerTime", instance.getActualTriggerTime());
            item.put("resultCode", instance.getResultCode());
            item.put("resultMsg", instance.getResultMsg());
            item.put("costMs", instance.getCostMs());
            item.put("createdTime", instance.getCreatedTime());
            item.put("updatedTime", instance.getUpdatedTime());
            if (def != null) {
                item.put("taskName", def.getTaskName());
                item.put("taskStatus", def.getStatus());
                item.put("taskDeleted", def.getIsDeleted());
                item.put("taskDisplayStatus", resolveTaskDisplayStatus(def));
            } else {
                item.put("taskName", null);
                item.put("taskStatus", null);
                item.put("taskDeleted", null);
                item.put("taskDisplayStatus", "UNKNOWN");
            }
            items.add(item);
        }
        return items;
    }

    private String resolveTaskDisplayStatus(ScheduleTaskDef def) {
        if (def.getIsDeleted() != null && def.getIsDeleted() == 1) {
            return "DELETED";
        }
        Integer status = def.getStatus();
        if (status == null) {
            return "UNKNOWN";
        }
        if (status == 1) {
            return "ENABLED";
        }
        if (status == 0) {
            return "PAUSED";
        }
        return "UNKNOWN";
    }

    private static String primaryExecutorName(List<String> executorUserNames) {
        if (executorUserNames == null || executorUserNames.isEmpty()) {
            return "";
        }
        String name = executorUserNames.get(0);
        return name == null ? "" : name;
    }

    private List<ScheduleTaskDef> enrichExecutorDisplayList(List<ScheduleTaskDef> list) {
        if (list == null || list.isEmpty()) {
            return list;
        }
        for (ScheduleTaskDef def : list) {
            enrichExecutorDisplay(def);
        }
        return list;
    }

    private void enrichExecutorDisplay(ScheduleTaskDef def) {
        if (def == null || def.getId() == null) {
            return;
        }
        List<ScheduleTaskExecutor> executors = scheduleExecutorService.listActiveExecutors(def.getId());
        if (!executors.isEmpty()) {
            List<Long> ids = new ArrayList<>(executors.size());
            List<String> names = new ArrayList<>(executors.size());
            for (ScheduleTaskExecutor executor : executors) {
                ids.add(executor.getUserId());
                names.add(executor.getUserName() == null ? "" : executor.getUserName());
            }
            def.setExecutorUserIds(ids);
            def.setExecutorUserNames(names);
            if (StringUtils.isBlank(def.getExecutorUserName()) && !names.isEmpty()) {
                def.setExecutorUserName(names.get(0));
            }
            return;
        }
        if (def.getExecutorUserId() != null) {
            def.setExecutorUserIds(List.of(def.getExecutorUserId()));
            if (StringUtils.isNotBlank(def.getExecutorUserName())) {
                def.setExecutorUserNames(List.of(def.getExecutorUserName()));
            } else {
                def.setExecutorUserNames(List.of());
            }
        }
    }
}
