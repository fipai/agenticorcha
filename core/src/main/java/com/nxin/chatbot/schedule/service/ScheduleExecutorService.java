package com.nxin.chatbot.schedule.service;

import com.nxin.chatbot.schedule.domain.ScheduleTaskDef;
import com.nxin.chatbot.schedule.domain.ScheduleTaskExecutor;
import com.nxin.chatbot.schedule.enums.ExecutorRouteStrategyEnum;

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
