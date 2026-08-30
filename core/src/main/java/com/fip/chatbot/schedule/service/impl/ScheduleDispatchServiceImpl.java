package com.nxin.chatbot.schedule.service.impl;

import com.nxin.chatbot.schedule.config.ScheduleProperties;
import com.nxin.chatbot.schedule.dao.ScheduleTaskInstanceDao;
import com.nxin.chatbot.schedule.service.ScheduleDispatchService;
import com.nxin.chatbot.schedule.support.ScheduleRedisSupport;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.Date;
import java.util.List;

/**
 * 方案 <b>阶段 B（到期入队）</b>：仅在此类中完成「Redis → DB」的衔接。
 * <p>
 * <b>写序 MUST</b>：先 {@link com.nxin.chatbot.schedule.support.ScheduleRedisSupport#moveDueToReadyStream}（Lua 内原子
 * {@code ZRANGEBYSCORE}+{@code ZREM}+{@code XADD}，见 §5.2），再 {@code batchMarkReady(INIT→READY)}。
 * 若后者失败，Stream 中已有消息而 DB 仍为 INIT，由 Worker 的 INIT 修复分支闭合（§2.2.3 #1）。
 * </p>
 */
@Slf4j
@Service
public class ScheduleDispatchServiceImpl implements ScheduleDispatchService {

    @Resource
    private ScheduleRedisSupport scheduleRedisSupport;
    @Resource
    private ScheduleTaskInstanceDao scheduleTaskInstanceDao;
    @Resource
    private ScheduleProperties scheduleProperties;

    @Override
    public List<Long> dispatchDueTasks(long nowMs, int batchSize) {
        if (!scheduleProperties.isEnabled()) {
            return Collections.emptyList();
        }
        // 1) Lua 已保证：不会「只从 delayed 删而不入 Stream」
        List<Long> instanceIds = scheduleRedisSupport.moveDueToReadyStream(nowMs, batchSize);
        if (instanceIds.isEmpty()) {
            return instanceIds;
        }
        try {
            // 2) 非原子：与 Redis 间存在短窗；失败时抛出让调用方/指标感知，对应 §2.2.2 阶段 B
            scheduleTaskInstanceDao.batchMarkReady(instanceIds, new Date(nowMs));
        } catch (RuntimeException e) {
            log.error("batchMarkReady failed, instanceIds size={} : {}", instanceIds.size(), e.getMessage(), e);
            throw e;
        }
        return instanceIds;
    }
}
