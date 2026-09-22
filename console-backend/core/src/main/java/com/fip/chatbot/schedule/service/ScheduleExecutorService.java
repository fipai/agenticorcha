package com.fip.chatbot.schedule.service;

import com.fip.chatbot.schedule.domain.ScheduleTaskDef;
import com.fip.chatbot.schedule.domain.ScheduleTaskExecutor;
import com.fip.chatbot.schedule.enums.ExecutorRouteStrategyEnum;

import java.util.List;

public interface ScheduleExecutorService {

    void replaceExecutors(Long taskDefId, List<Long> userIds, List<String> userNames);

    List<ScheduleTaskExecutor> listActiveExecutors(Long taskDefId);

    List<Long> listActiveUserIds(Long taskDefId);

    boolean isActiveExecutor(Long taskDefId, Long userId);

    Long pickRoundRobin(ScheduleTaskDef def, List<Long> userIds);

    Long pickRandom(List<Long> userIds);

    ExecutorRouteStrategyEnum resolveStrategy(ScheduleTaskDef def);
}
