package com.nxin.chatbot.digital.service;

/**
 * 异步指令服务
 *
 * @author wenyongyuan
 * @date 2023/08/31 15:06
 **/

public interface AsyncCommandService {

    /**
     * 增加指令使用次数
     * @param commandId
     */
    void  addUseNum(Long commandId);


}
