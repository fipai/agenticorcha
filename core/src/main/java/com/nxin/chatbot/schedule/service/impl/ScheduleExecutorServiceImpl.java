package com.nxin.chatbot.schedule.service.impl;

import com.nxin.chatbot.schedule.config.ScheduleConstants;
import com.nxin.chatbot.schedule.dao.ScheduleTaskExecutorDao;
import com.nxin.chatbot.schedule.domain.ScheduleTaskDef;
import com.nxin.chatbot.schedule.domain.ScheduleTaskExecutor;
import com.nxin.chatbot.schedule.enums.ExecutorRouteStrategyEnum;
import com.nxin.chatbot.schedule.exception.NonRetryableScheduleException;
import com.nxin.chatbot.schedule.service.ScheduleExecutorService;
import jakarta.annotation.Resource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

@Service
public class ScheduleExecutorServiceImpl implements ScheduleExecutorService {

    @Resource
    private ScheduleTaskExecutorDao scheduleTaskExecutorDao;
    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void replaceExecutors(Long taskDefId, List<Long> userIds, List<String> userNames) {
        if (taskDefId == null) {
            throw new NonRetryableScheduleException("taskDefId 不能为空");
        }
        scheduleTaskExecutorDao.deleteByTaskDefId(taskDefId);
        if (userIds == null || userIds.isEmpty()) {
            return;
        }
        int order = 0;
        for (int i = 0; i < userIds.size(); i++) {
            Long userId = userIds.get(i);
            if (userId == null) {
                continue;
            }
            String userName = "";
            if (userNames != null && i < userNames.size() && userNames.get(i) != null) {
                userName = userNames.get(i).trim();
            }
            ScheduleTaskExecutor row = new ScheduleTaskExecutor();
            row.setTaskDefId(taskDefId);
            row.setUserId(userId);
            row.setUserName(userName);
            row.setSortOrder(order++);
            row.setStatus(1);
            scheduleTaskExecutorDao.insert(row);
        }
    }

    @Override
    public List<ScheduleTaskExecutor> listActiveExecutors(Long taskDefId) {
        if (taskDefId == null) {
            return List.of();
        }
        List<ScheduleTaskExecutor> list = scheduleTaskExecutorDao.listActiveByTaskDefId(taskDefId);
        return list == null ? List.of() : list;
    }

    @Override
    public List<Long> listActiveUserIds(Long taskDefId) {
        List<ScheduleTaskExecutor> executors = listActiveExecutors(taskDefId);
        List<Long> ids = new ArrayList<>(executors.size());
        for (ScheduleTaskExecutor e : executors) {
            ids.add(e.getUserId());
        }
        return ids;
    }

    @Override
    public boolean isActiveExecutor(Long taskDefId, Long userId) {
        if (taskDefId == null || userId == null) {
            return false;
        }
        return scheduleTaskExecutorDao.existsActive(taskDefId, userId);
    }

    @Override
    public Long pickRoundRobin(ScheduleTaskDef def, List<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return def == null ? null : def.getExecutorUserId();
        }
        if (userIds.size() == 1) {
            return userIds.get(0);
        }
        String key = ScheduleConstants.KEY_EXECUTOR_RR_PREFIX + def.getId();
        int size = userIds.size();
        Long raw = stringRedisTemplate.opsForValue().increment(key);
        long seq = raw == null ? 0L : raw - 1L;
        int index = (int) Math.floorMod(seq, size);
        return userIds.get(index);
    }

    @Override
    public Long pickRandom(List<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return null;
        }
        return userIds.get(ThreadLocalRandom.current().nextInt(userIds.size()));
    }

    @Override
    public ExecutorRouteStrategyEnum resolveStrategy(ScheduleTaskDef def) {
        if (def == null) {
            return ExecutorRouteStrategyEnum.ALL;
        }
        return ExecutorRouteStrategyEnum.from(def.getExecutorRouteStrategy());
    }
}
