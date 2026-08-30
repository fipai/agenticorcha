package com.nxin.chatbot.message.service;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.llm.domain.SmsMessageParams;
import com.nxin.chatbot.llm.domain.ZntAccountMessageParams;
import com.nxin.chatbot.llm.dto.message.AlarmMsgResultDto;
import com.nxin.common.entity.SysResult;

import java.util.HashMap;
import java.util.List;
import java.util.Set;

public interface MessageService {

    /**
     * 发送智农通和短信信息
     * @param pigFarmName
     * @param alarmMsgResultDto
     */
    void sendZntAndSmsMessage(String pigFarmName, AlarmMsgResultDto alarmMsgResultDto);


    /**
     * 创建oa任务
     * @param pigFarmName
     * @param alarmMsgResultDto
     */
    JSONObject createTaskForProductionPrompt(String pigFarmName, AlarmMsgResultDto alarmMsgResultDto, HashMap<Long, JSONObject> userInfoMap, Long enterpriseId, String pigFarmId);


    /**
     * 发送智农通消息
     * @param title
     * @param content
     * @param ids
     */
    String sendZntHtmlMessage(String title,String content, List<String> ids, Long accountId);


    /**
     * 发送短信
     * @param phones
     * @param content
     * @return
     */
    void sendSmsWithGroup(Set<String> phones, String content);


    /**
     * 发送短信
     * @param smsMessageParams
     * @return
     */
    SysResult<?> sendSmsWithNameOrPhone(SmsMessageParams smsMessageParams);



    /**
     * 发送短信
     * @param zntAccountMessageParams
     * @return
     */
    SysResult<?> sendZntAccountMsgWithName(ZntAccountMessageParams zntAccountMessageParams);
}
