package com.nxin.chatbot.schedule.dao;

import com.nxin.chatbot.schedule.domain.ScheduleTaskExecutor;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface ScheduleTaskExecutorDao {

    int insert(ScheduleTaskExecutor row);

    int deleteByTaskDefId(@Param("taskDefId") Long taskDefId);

    List<ScheduleTaskExecutor> listActiveByTaskDefId(@Param("taskDefId") Long taskDefId);

    int countActiveByTaskDefId(@Param("taskDefId") Long taskDefId);

    boolean existsActive(@Param("taskDefId") Long taskDefId, @Param("userId") Long userId);
}
