package com.fip.chatbot.channel.znt.service;

import com.fip.chatbot.channel.znt.domain.ZntProactivePushRequest;
import com.fip.chatbot.channel.znt.domain.ZntProactivePushResult;

public interface ZntChannelPushService {

    ZntProactivePushResult pushProactive(ZntProactivePushRequest request);
}
