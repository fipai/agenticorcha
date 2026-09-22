package com.fip.chatbot.aliyun.nls.service;

import com.fip.common.entity.SysResult;

public interface AlibabaNLSService {
    SysResult<?> getToken(String appId);
}
