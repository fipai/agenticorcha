package com.nxin.chatbot.action.service;

import com.nxin.chatbot.action.domain.ZxzParams;
import com.nxin.common.entity.SysResult;

import java.net.URISyntaxException;

public interface ZxzService {


    /**
     * 获取异常人员
     * @param zxzParams 参数
     * @return 异常人员
     */
    SysResult<?> getExceptionPerson(ZxzParams zxzParams);


    /**
     * 预警转任务
     * @param zxzParams 参数
     * @return 预警转任务
     */
    SysResult<?> saveWarningTask(ZxzParams zxzParams);


    /**
     * 获取猪场或者栋舍的负责人
     * @param zxzParams 参数
     * @return 猪场或者栋舍的负责人
     */
    SysResult<?> getFieldPrincipals(ZxzParams zxzParams) throws URISyntaxException;
}
