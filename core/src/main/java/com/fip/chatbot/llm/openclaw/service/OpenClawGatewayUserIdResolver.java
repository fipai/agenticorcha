package com.nxin.chatbot.llm.openclaw.service;

public interface OpenClawGatewayUserIdResolver {

    String resolveGatewayUserId(String systemId, String userId);

    boolean shouldCompose(String systemId);
}
