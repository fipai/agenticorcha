package com.nxin.chatbot.llm.openclaw.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.ctrip.framework.apollo.ConfigService;
import com.nxin.chatbot.llm.openclaw.service.OpenClawGatewayService;
import com.nxin.chatbot.llm.openclaw.vo.OpenClawGatewayStatusResponse;
import com.nxin.common.utils.HttpClientService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.HashMap;

/**
 * K8S 网关状态查询：POST JSON，body 含 user_id、back_url（Apollo openclaw.gateway.back-url，供网关在就绪后回调本服务）。
 * 响应约定为 JSON（含 data 包裹或直接平铺），字段兼容 k8s_state / base_url / api_key / task_id 等。
 */
@Service
@Slf4j
public class OpenClawGatewayServiceImpl implements OpenClawGatewayService {
    private static final String ENABLED_KEY = "openclaw.k8s-gateway.enabled";
    private static final String STATUS_URL_KEY = "openclaw.gateway.status-url";
    /** 本服务对网关暴露的回调完整 URL（POST JSON），网关异步就绪后回推状态 */
    private static final String BACK_URL_KEY = "openclaw.gateway.back-url";

    @Override
    public boolean isGatewayEnabled() {
        return ConfigService.getAppConfig().getBooleanProperty(ENABLED_KEY, false);
    }

    @Override
    public OpenClawGatewayStatusResponse queryStatus(String gatewayUserId) {
        if (!isGatewayEnabled()) {
            return null;
        }
        String statusUrl = ConfigService.getAppConfig().getProperty(STATUS_URL_KEY, "http://10.100.22.23:8083/api/openclaw/v1/gateway/runtime");
        if (statusUrl == null || statusUrl.isBlank()) {
            log.warn("[openclaw] gateway状态地址未配置, key={}", STATUS_URL_KEY);
            return null;
        }
        String backUrl = ConfigService.getAppConfig().getProperty(BACK_URL_KEY, "");
        if (backUrl != null) {
            backUrl = backUrl.trim();
        }
        if (backUrl == null || backUrl.isBlank()) {
//            log.warn("[openclaw] 网关回调地址未配置, key={}, 请配置为 chatbot 对外可访问的 /api/openclaw/v1/gateway/callback 完整 URL", BACK_URL_KEY);
            backUrl = "";
        }
        JSONObject req = new JSONObject();
        req.put("user_id", gatewayUserId);
        req.put("back_url", backUrl);
        try {
            String raw = HttpClientService.doPostJson(statusUrl, new HashMap<>(), req.toJSONString());
            if (raw == null || raw.isBlank()) {
                return null;
            }
            JSONObject json = JSONObject.parseObject(raw);
            JSONObject data = json;
            if (json.containsKey("data") && json.get("data") instanceof JSONObject) {
                data = json.getJSONObject("data");
            }
            OpenClawGatewayStatusResponse status = new OpenClawGatewayStatusResponse();
            status.setK8sState(data.getInteger("k8s_state"));
            if (status.getK8sState() == null) {
                status.setK8sState(data.getInteger("k8sState"));
            }
            status.setBaseUrl(data.getString("base_url"));
            if (status.getBaseUrl() == null) {
                status.setBaseUrl(data.getString("baseUrl"));
            }
            status.setApiKey(data.getString("api_key"));
            if (status.getApiKey() == null) {
                status.setApiKey(data.getString("apiKey"));
            }
            status.setTaskId(data.getString("task_id"));
            if (status.getTaskId() == null) {
                status.setTaskId(data.getString("taskId"));
            }
            status.setMessage(data.getString("message"));
            log.info("[openclaw] gateway状态查询结果: gatewayUserId={}, res={}", gatewayUserId, JSON.toJSONString(status));
            return status;
        } catch (RuntimeException e) {
            log.warn("[openclaw] gateway状态查询异常, gatewayUserId={}, msg={}", gatewayUserId, e.getMessage());
            return null;
        }
    }
}
