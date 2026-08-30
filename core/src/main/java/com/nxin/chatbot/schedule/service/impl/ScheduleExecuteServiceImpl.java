package com.nxin.chatbot.schedule.service.impl;

import com.nxin.chatbot.schedule.config.ScheduleProperties;
import com.nxin.chatbot.schedule.dao.ScheduleTaskDefDao;
import com.nxin.chatbot.schedule.dao.ScheduleTaskInstanceDao;
import com.nxin.chatbot.schedule.domain.ScheduleTaskDef;
import com.nxin.chatbot.schedule.domain.ScheduleTaskInstance;
import com.nxin.chatbot.schedule.domain.TaskExecutionResult;
import com.nxin.chatbot.schedule.enums.TaskStatusEnum;
import com.nxin.chatbot.schedule.exception.NonRetryableScheduleException;
import com.nxin.chatbot.schedule.exception.RetryableScheduleException;
import com.nxin.chatbot.schedule.service.CompanyTaskSyncService;
import com.nxin.chatbot.schedule.service.ExecutionChannelService;
import com.nxin.chatbot.schedule.service.ScheduleExecuteService;
import com.nxin.chatbot.schedule.service.ScheduleTaskService;
import com.nxin.chatbot.schedule.support.ScheduleRedisSupport;
import com.nxin.chatbot.schedule.support.ScheduleStreamSupport;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.stereotype.Service;

import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 方案 <b>阶段 C（执行）</b> 主实现，与 §2.1、§2.2.3、§5.3、伪代码 12.8 对齐。
 * <p>
 * <b>消费与确认 MUST</b>：仅当「可安全结束本条消息处理」时 {@link com.nxin.chatbot.schedule.support.ScheduleStreamSupport#acknowledge}（成功、
 * 他节点已抢占、DB 已终态等）；<b>禁止</b>先 XACK 再执行业务。若实例仍为 INIT 且 INIT→READY 修复失败，<b>不</b> XACK，留 PEL/巡检（§2.2.3 #1）。
 * </p>
 * <p>
 * <b>CAS 顺序</b>：先 {@code READY→RUNNING}；若失败且读到的状态为 INIT，则一次 {@code INIT→READY} 再重试抢占（修复调度落库失败）。
 * </p>
 */
@Slf4j
@Service
public class ScheduleExecuteServiceImpl implements ScheduleExecuteService {

    @Resource
    private ScheduleTaskInstanceDao scheduleTaskInstanceDao;
    @Resource
    private ScheduleTaskDefDao scheduleTaskDefDao;
    @Resource
    private ExecutionChannelService executionChannelService;
    @Resource
    private CompanyTaskSyncService companyTaskSyncService;
    @Resource
    private ScheduleStreamSupport scheduleStreamSupport;
    @Resource
    private ScheduleProperties scheduleProperties;
    @Resource
    private ScheduleTaskService scheduleTaskService;
    @Resource
    private ScheduleRedisSupport scheduleRedisSupport;

    /**
     * 从 ready stream 拉取一批后逐条处理；单条异常不阻塞同批其他条目的尝试（与 job 调用的容忍度一致）。
     */
    @Override
    public void pollAndExecute() {
        if (!scheduleProperties.isEnabled()) {
            return;
        }
        if (scheduleProperties.isListReadyQueueMode()) {
            List<Long> ids = scheduleRedisSupport.popReadyListBatch(scheduleProperties.getWorkerReadCount());
            for (Long id : ids) {
                try {
                    consumeAndExecuteOne(id);
                } catch (RuntimeException e) {
                    log.error("schedule poll(list) error taskInstanceId={} : {}", id, e.getMessage(), e);
                }
            }
            return;
        }
        List<MapRecord<String, String, String>> records = scheduleStreamSupport.readBatch();
        for (MapRecord<String, String, String> record : records) {
            try {
                consumeAndExecuteOne(record);
            } catch (RuntimeException e) {
                log.error("schedule poll error recordId={} : {}", record.getId(), e.getMessage(), e);
            }
        }
    }

    /**
     * 单条消息闭环：解析 taskInstanceId → 读 DB → 抢占 RUNNING（含 INIT 修复）→ 执行业务 → 终态 → <b>最后</b> XACK。
     */
    @Override
    public void consumeAndExecuteOne(MapRecord<String, String, String> record) {
        Map<String, String> map = record.getValue();
        if (map == null) {
            scheduleStreamSupport.acknowledge(record);
            return;
        }
        String raw = map.get("taskInstanceId");
        if (raw == null) {
            scheduleStreamSupport.acknowledge(record);
            return;
        }
        long instanceId;
        try {
            instanceId = Long.parseLong(raw);
        } catch (NumberFormatException e) {
            log.warn("invalid taskInstanceId in stream: {}", raw);
            scheduleStreamSupport.acknowledge(record);
            return;
        }
        executeByInstanceId(instanceId, () -> scheduleStreamSupport.acknowledge(record), true);
    }

    @Override
    public void consumeAndExecuteOne(long taskInstanceId) {
        executeByInstanceId(taskInstanceId, () -> {
        }, false);
    }

    private void executeByInstanceId(long instanceId, Runnable ackAction, boolean streamMode) {
        Date now = new Date();
        ScheduleTaskInstance inst = scheduleTaskInstanceDao.selectByPrimaryKey(instanceId);
        if (inst == null) {
            log.warn("instance not found id={}", instanceId);
            ackAction.run();
            return;
        }
        if (inst.getStatus() == null) {
            log.warn("instance status null id={}", instanceId);
            ackAction.run();
            return;
        }
        // 终态（含 CANCELLED）：可安全 XACK，不再执行业务
        if (TaskStatusEnum.fromCode(inst.getStatus()).isTerminal()) {
            ackAction.run();
            return;
        }
        String workerId = scheduleStreamSupport.getConsumerName();
        // 主抢占：READY → RUNNING（§5.3.1 第 2 层）
        int ok = scheduleTaskInstanceDao.casUpdateStatus(instanceId, TaskStatusEnum.READY.getCode(),
                TaskStatusEnum.RUNNING.getCode(), now, workerId);
        // §2.2.3 #1 / §2.2.5：Lua 已入队但 batchMarkReady 未落库时，DB 可能仍为 INIT → 条件修复为 READY 后再抢占
        if (ok == 0 && inst.getStatus() != null && inst.getStatus() == TaskStatusEnum.INIT.getCode()) {
            int repaired = scheduleTaskInstanceDao.casUpdateStatus(instanceId, TaskStatusEnum.INIT.getCode(),
                    TaskStatusEnum.READY.getCode(), now, null);
            if (repaired == 1) {
                ok = scheduleTaskInstanceDao.casUpdateStatus(instanceId, TaskStatusEnum.READY.getCode(),
                        TaskStatusEnum.RUNNING.getCode(), now, workerId);
            }
        }
        if (ok == 0) {
            inst = scheduleTaskInstanceDao.selectByPrimaryKey(instanceId);
            if (inst == null) {
                ackAction.run();
                return;
            }
            if (TaskStatusEnum.fromCode(inst.getStatus()).isTerminal()) {
                ackAction.run();
                return;
            }
            if (inst.getStatus() == TaskStatusEnum.RUNNING.getCode()) {
                ackAction.run();
                return;
            }
            if (inst.getStatus() == TaskStatusEnum.READY.getCode()) {
                ackAction.run();
                return;
            }
            if (streamMode) {
                // stream 模式仍交给 PEL 回收
                log.warn("taskInstanceId={} still INIT after repair, not XACK", instanceId);
                return;
            }
            // list 模式消息已 pop，无 PEL；回推准备队列重试
            scheduleRedisSupport.pushReadyList(instanceId);
            log.warn("taskInstanceId={} still INIT after repair, requeue to ready list", instanceId);
            return;
        }
        // 本节点已获 RUNNING，重读以带最新行执行
        inst = scheduleTaskInstanceDao.selectByPrimaryKey(instanceId);
        ScheduleTaskDef def = scheduleTaskDefDao.selectByPrimaryKey(inst.getTaskDefId());
        if (def == null) {
            scheduleTaskInstanceDao.markFailed(instanceId, "NO_DEF", "任务定义不存在", 0L, new Date());
            companyTaskSyncService.enqueueTerminal(inst, "NO_DEF");
            ackAction.run();
            return;
        }
        long t0 = System.currentTimeMillis();
        // Outbox 异步队列，失败不回滚本地终态（§2.1 E、§12.7）
        companyTaskSyncService.enqueueInProgress(inst);
        try {
            TaskExecutionResult r = executionChannelService.execute(inst, def);
            long cost = System.currentTimeMillis() - t0;
            if (r.isSuccess()) {
                // 当前 Agent 路径的 success 表示“触发调用成功”（webhookChatChannel 已发起），非模型最终业务结果
                // mark* SQL 以「当前仍为 RUNNING」为条件，避免并发乱写
                scheduleTaskInstanceDao.markSuccess(instanceId, r.getResultCode() == null ? "OK" : r.getResultCode(),
                        r.getResultMessage(), cost, r.getResultConversationId(), new Date());
                companyTaskSyncService.enqueueTerminal(inst, "OK");
                scheduleTaskService.onInstanceSuccessForCron(def, inst);
            } else {
                scheduleTaskInstanceDao.markFailed(instanceId, r.getResultCode(), r.getResultMessage(), cost, new Date());
                companyTaskSyncService.enqueueTerminal(inst, "FAIL");
            }
            ackAction.run();
        } catch (NonRetryableScheduleException ex) {
            long cost = System.currentTimeMillis() - t0;
            scheduleTaskInstanceDao.markFailed(instanceId, "NRE", ex.getMessage(), cost, new Date());
            companyTaskSyncService.enqueueTerminal(inst, "NRE");
            ackAction.run();
        } catch (RetryableScheduleException ex) {
            long cost = System.currentTimeMillis() - t0;
            scheduleTaskInstanceDao.markFailed(instanceId, "RE", ex.getMessage(), cost, new Date());
            companyTaskSyncService.enqueueTerminal(inst, "RE");
            scheduleRetryIfNeeded(inst, def, ex.getMessage());
            ackAction.run();
        } catch (RuntimeException ex) {
            long cost = System.currentTimeMillis() - t0;
            log.error("taskInstanceId={} execute error", instanceId, ex);
            scheduleTaskInstanceDao.markFailed(instanceId, "EX", ex.getClass().getSimpleName() + ":" + ex.getMessage(), cost, new Date());
            companyTaskSyncService.enqueueTerminal(inst, "EX");
            // 未识别异常按可重试处理：先尝试重试，不满足条件则入 DLQ
            scheduleRetryIfNeeded(inst, def, ex.getMessage());
            ackAction.run();
        }
    }

    private void scheduleRetryIfNeeded(ScheduleTaskInstance failedInstance, ScheduleTaskDef def, String reason) {
        if (failedInstance == null || def == null) {
            return;
        }
        int currentRetry = failedInstance.getRetryCount() == null ? 0 : failedInstance.getRetryCount();
        int retryMax = def.getRetryMax() == null ? 0 : Math.max(def.getRetryMax(), 0);
        if (currentRetry >= retryMax) {
            scheduleRedisSupport.addToDlq(failedInstance.getId(), "retry_exhausted:" + safeReason(reason), 0L);
            return;
        }
        long delayMs = parseBackoffDelay(def.getRetryBackoff(), currentRetry);
        Date plan = new Date(System.currentTimeMillis() + delayMs);
        Long executorUserId = failedInstance.getExecutorUserId() != null
                ? failedInstance.getExecutorUserId()
                : def.getExecutorUserId();
        if (executorUserId != null) {
            scheduleTaskService.clearPendingInstances(def.getId(), executorUserId, "失败重试重排");
        }
        ScheduleTaskInstance retry = new ScheduleTaskInstance();
        retry.setTaskDefId(def.getId());
        retry.setPlanTriggerTime(plan);
        retry.setStatus(TaskStatusEnum.INIT.getCode());
        retry.setRetryCount(currentRetry + 1);
        retry.setExecutorUserId(failedInstance.getExecutorUserId());
        retry.setStaggerIndex(failedInstance.getStaggerIndex());
        retry.setSkillId(failedInstance.getSkillId());
        retry.setPushType(failedInstance.getPushType());
        retry.setEmailTo(failedInstance.getEmailTo());
        retry.setPayloadJson(failedInstance.getPayloadJson());
        retry.setExecuteMode(failedInstance.getExecuteMode());
        retry.setTaskSource(failedInstance.getTaskSource());
        retry.setDigitalHumanCode(failedInstance.getDigitalHumanCode());
        retry.setTraceId("t-" + def.getId() + "-retry-" + System.currentTimeMillis()
                + "-" + ThreadLocalRandom.current().nextInt(1000));
        scheduleTaskInstanceDao.insertSelective(retry);
        Long retryId = retry.getId();
        if (retryId == null) {
            log.error("schedule retry insert missing generated id taskDefId={} traceId={}",
                    def.getId(), retry.getTraceId());
            return;
        }
        scheduleRedisSupport.zaddDelayed(retryId, plan.getTime());
        companyTaskSyncService.enqueueAfterInit(retry);
        log.info("schedule retry instance created oldId={} newId={} retryCount={}",
                failedInstance.getId(), retryId, retry.getRetryCount());
    }

    private static long parseBackoffDelay(String backoff, int currentRetry) {
        if (backoff == null || backoff.isBlank()) {
            return 5000L;
        }
        String[] arr = backoff.split(",");
        int idx = Math.min(Math.max(currentRetry, 0), arr.length - 1);
        String item = arr[idx].trim().toLowerCase();
        try {
            if (item.endsWith("ms")) {
                return Long.parseLong(item.substring(0, item.length() - 2));
            }
            if (item.endsWith("s")) {
                return Long.parseLong(item.substring(0, item.length() - 1)) * 1000L;
            }
            if (item.endsWith("m")) {
                return Long.parseLong(item.substring(0, item.length() - 1)) * 60_000L;
            }
            return Long.parseLong(item);
        } catch (RuntimeException e) {
            return 5000L;
        }
    }

    private static String safeReason(String reason) {
        if (reason == null) {
            return "unknown";
        }
        return reason.length() > 200 ? reason.substring(0, 200) : reason;
    }
}
