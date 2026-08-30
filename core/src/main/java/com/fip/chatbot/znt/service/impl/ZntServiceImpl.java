package com.nxin.chatbot.znt.service.impl;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.properties.ZntChatProperties;
import com.nxin.chatbot.znt.service.ZntService;
import jakarta.annotation.Resource;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

/**
 * 智农通服务
 *
 * @author slj
 * @date 2023/08/24 11:10
 **/
@Service
public class ZntServiceImpl implements ZntService {

    @Resource
    private ZntChatProperties zntChatProperties;

    /**
     * znt_web 服务
     *
     * @param params  会话ID 用户id
     */
    @Async
    @Override
    public void clearUnReadNum(JSONObject params) {
        zntChatProperties.clearAsyncReplyUnReadNum(params);
    }
}
