package com.nxin.chatbot.schedule.service;

import com.nxin.chatbot.schedule.domain.ScheduleTaskInstance;

public interface ScheduleDatasetTokenService {

    /**
     * 为任务实例解析 dataset-token；未启用时返回 null（不阻断执行）。
     */
    String resolveForInstance(ScheduleTaskInstance instance);
}
