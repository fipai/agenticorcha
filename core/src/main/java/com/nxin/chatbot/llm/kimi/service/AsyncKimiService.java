package com.nxin.chatbot.llm.kimi.service;

import com.nxin.chatbot.digital.domain.DigitalHuman;

public interface AsyncKimiService {

    /**
     * kimi 删除数字人绑定的kimi文件
     *
     * @param digitalHuman 数字人
     */
    void  deleteHumanKimiFile(DigitalHuman digitalHuman);



}
