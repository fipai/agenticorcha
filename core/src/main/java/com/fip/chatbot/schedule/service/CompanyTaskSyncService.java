package com.nxin.chatbot.schedule.service;

import com.nxin.chatbot.schedule.domain.ScheduleTaskInstance;

/**
 * 公司任务 Outbox 入队（不阻塞主链路 HTTP）
 */
public interface CompanyTaskSyncService {

    void enqueueAfterInit(ScheduleTaskInstance instance);

    void enqueueInProgress(ScheduleTaskInstance instance);

    void enqueueTerminal(ScheduleTaskInstance instance, String terminalCode);
}
