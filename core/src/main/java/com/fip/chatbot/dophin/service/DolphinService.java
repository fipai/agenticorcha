package com.nxin.chatbot.dophin.service;

import com.nxin.chatbot.digital.domain.arithmetic.ScriptInfo;
import com.nxin.chatbot.dophin.domain.ProcessDefinition;
import com.nxin.chatbot.dophin.domain.TaskDetail;

public interface DolphinService {


    /**
     * 创建定时任务
     * @param param
     * @return
     */
    ProcessDefinition reqCreateSchedule(ScriptInfo param, Long userId, Long scriptRecordId);


    /**
     * 创建定时任务
     * @param param
     * @return
     */
    TaskDetail create(ScriptInfo param, Long userId, Long id, String crontab);


    /**
     * 更新定时任务
     * @param param
     * @return
     */
    TaskDetail update(TaskDetail param, Long scriptRecordId, String crontab);


    /**
     * 删除definition
     * @param definitionCode
     * @param scriptRecordId
     * @param definitionName
     */
    void delete(String definitionCode, Long scriptRecordId, String definitionName);




}
