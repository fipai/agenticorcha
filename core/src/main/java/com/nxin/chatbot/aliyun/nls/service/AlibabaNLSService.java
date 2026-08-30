package com.nxin.chatbot.aliyun.nls.service;

import com.nxin.common.entity.SysResult;

public interface AlibabaNLSService {
    SysResult<?> getToken(String appId);
}
