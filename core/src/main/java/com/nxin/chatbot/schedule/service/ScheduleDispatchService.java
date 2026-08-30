package com.nxin.chatbot.schedule.service;

import java.util.List;

/**
 * 阶段 B：Lua 迁 ready + DB INIT→READY
 */
public interface ScheduleDispatchService {

    List<Long> dispatchDueTasks(long nowMs, int batchSize);
}
