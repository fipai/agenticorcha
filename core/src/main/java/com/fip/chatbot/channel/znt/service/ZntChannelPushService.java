package com.nxin.chatbot.channel.znt.service;

import com.nxin.chatbot.channel.znt.domain.ZntProactivePushRequest;
import com.nxin.chatbot.channel.znt.domain.ZntProactivePushResult;

public interface ZntChannelPushService {

    ZntProactivePushResult pushProactive(ZntProactivePushRequest request);
}
