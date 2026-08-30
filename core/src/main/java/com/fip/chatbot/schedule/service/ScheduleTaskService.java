package com.nxin.chatbot.schedule.service;

import com.nxin.chatbot.schedule.domain.ScheduleTaskDef;
import com.nxin.chatbot.schedule.domain.ScheduleTaskInstance;
import com.nxin.chatbot.schedule.dto.ScheduleTaskCreateRequest;
import com.nxin.chatbot.schedule.dto.SchedulePageRequest;
import com.nxin.chatbot.schedule.dto.ScheduleTaskOperateRequest;
import com.nxin.chatbot.schedule.dto.ScheduleTaskUpdateRequest;
import com.alibaba.fastjson2.JSONObject;

/**
 * 任务创建、周期续约
 */
public interface ScheduleTaskService {

    long createTask(ScheduleTaskCreateRequest request);

    int updateTask(ScheduleTaskUpdateRequest request);

    int pauseTask(Long taskDefId, Long operatorUserId);

    int resumeTask(Long taskDefId, Long operatorUserId);

    int deleteTask(Long taskDefId, Long operatorUserId);

    long triggerNow(Long taskDefId, Long operatorUserId);

    long triggerNow(ScheduleTaskOperateRequest request, Long operatorUserId);

    int cancelInstance(Long taskInstanceId, Long operatorUserId);

    JSONObject listCreatedTasks(SchedulePageRequest request);

    JSONObject listMyTasks(SchedulePageRequest request);

    JSONObject listMyTaskInstances(SchedulePageRequest request);

    JSONObject listMyTaskConversations(SchedulePageRequest request);

    JSONObject listInstancesByTask(SchedulePageRequest request);

    void onInstanceSuccessForCron(ScheduleTaskDef def, ScheduleTaskInstance finishedInstance);

    /**
     * 取消同任务、同执行人下所有待执行实例（INIT/READY/RUNNING），并从 delayed 索引移除。
     */
    void clearPendingInstances(Long taskDefId, Long executorUserId, String reason);

    void clearAllPendingForTask(Long taskDefId, String reason);
}
