package com.fip.chatbot.action.service;

import com.fip.chatbot.action.vo.GatewayQueryParam;
import com.fip.chatbot.action.vo.UserQueryParamRecord;
import com.fip.chatbot.action.vo.WorkTaskParamRecord;
import com.fip.common.entity.SysResult;

import java.net.URISyntaxException;


public interface GatewayService {


    /**
     * 获取天气
     *
     * @param gatewayQueryParam
     * @return
     */
    SysResult getWeatherByName(GatewayQueryParam gatewayQueryParam);


    /**
     * 查询用户
     *
     * @param userQueryParamRecord
     * @return
     * @throws URISyntaxException
     */
    SysResult searchUser(UserQueryParamRecord userQueryParamRecord) throws URISyntaxException;



     /**
     * 创建OA任务
     *
     * @param workTaskParamRecord
     * @return
     */
    String createWorkTask(WorkTaskParamRecord workTaskParamRecord, Long ownerId);


}
