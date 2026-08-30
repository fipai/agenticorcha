package com.nxin.chatbot.llm.openclaw.service;

import com.nxin.chatbot.llm.openclaw.vo.OpenClawGatewayStatusResponse;

/**
 * K8S 网关：查询实例状态；请求体含 user_id、back_url（本服务回调地址），网关以 POST JSON 回传状态。
 */
public interface OpenClawGatewayService {

    boolean isGatewayEnabled();

    OpenClawGatewayStatusResponse queryStatus(String gatewayUserId);
}
