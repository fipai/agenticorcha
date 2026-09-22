package com.fip.chatbot.action.service;

import com.fip.chatbot.llm.domain.AlarmMessageParams;
import com.fip.common.entity.SysResult;

public interface PigFarmAlarmMsgService {


    /**
     * 发送预警信息
     *
     * @param alarmMessageParams
     * @return
     */
    SysResult<?> sendAlarmMessage(AlarmMessageParams alarmMessageParams);


     /**
     * 获取生产提示并创建任务
     *
     * @param alarmMessageParams
     * @return
     */
    SysResult<?> getProductPromptAndCreateTask(AlarmMessageParams alarmMessageParams);

}
