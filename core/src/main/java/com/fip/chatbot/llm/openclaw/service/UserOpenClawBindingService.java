package com.nxin.chatbot.llm.openclaw.service;

import com.nxin.chatbot.llm.openclaw.domain.UserOpenClawBinding;
import com.nxin.chatbot.llm.openclaw.vo.OpenClawGatewayStatusResponse;

public interface UserOpenClawBindingService {

    UserOpenClawBinding getBySystemIdAndUserId(Integer systemId, Long userId);

    void saveOrUpdate(Integer systemId, Long userId, OpenClawGatewayStatusResponse status);

    OpenClawGatewayStatusResponse getBindingConfig(Integer systemId, Long userId);

    void setBindingCache(Integer systemId, Long userId, String baseUrl, String apiKey, Integer k8sState);

    void setDomainRuntimeCache(String userDomainKey, Integer k8sState);
}
