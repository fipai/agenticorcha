package com.fip.chatbot.schedule.service;

import com.fip.chatbot.schedule.domain.ScheduleTaskInstance;

/**
 * 公司任务 Outbox 入队（不阻塞主链路 HTTP）
 */
public interface CompanyTaskSyncService {

    void enqueueAfterInit(ScheduleTaskInstance instance);

    void enqueueInProgress(ScheduleTaskInstance instance);

    void enqueueTerminal(ScheduleTaskInstance instance, String terminalCode);
}
