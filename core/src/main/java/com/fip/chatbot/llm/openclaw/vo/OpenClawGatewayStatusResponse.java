package com.nxin.chatbot.llm.openclaw.vo;

import lombok.Data;

@Data
public class OpenClawGatewayStatusResponse {
    private Integer k8sState;
    private String baseUrl;
    private String apiKey;
    private String message;
    private String taskId;

    public boolean isReady() {
        return k8sState != null && k8sState == 2 && baseUrl != null && !baseUrl.isBlank() && apiKey != null && !apiKey.isBlank();
    }
}

