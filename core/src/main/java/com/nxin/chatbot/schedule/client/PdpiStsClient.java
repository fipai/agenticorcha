package com.nxin.chatbot.schedule.client;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.schedule.config.ScheduleDatasetTokenProperties;
import com.nxin.chatbot.schedule.exception.NonRetryableScheduleException;
import com.nxin.chatbot.schedule.exception.RetryableScheduleException;
import com.nxin.common.utils.HttpClientService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

@Slf4j
@Component
public class PdpiStsClient {

    @Resource
    private ScheduleDatasetTokenProperties properties;

    public DatasetToken fetch(long userId, long enterpriseId, long groupId, String menuId) {
        return fetch(userId, enterpriseId, groupId, menuId, null);
    }

    public DatasetToken fetch(long userId, long enterpriseId, long groupId, String menuId, Long childEnterpriseId) {
        if (StringUtils.isBlank(properties.getHost())) {
            throw new NonRetryableScheduleException("dataset-token host 未配置");
        }
        if (StringUtils.isBlank(menuId)) {
            throw new NonRetryableScheduleException("menu_id 未配置");
        }
        if (StringUtils.isBlank(properties.getApiKey())) {
            throw new NonRetryableScheduleException("dataset-token api-key 未配置");
        }
        StringBuilder url = new StringBuilder(properties.getScheme())
                .append("://")
                .append(properties.getHost())
                .append("/sts?user_id=").append(userId)
                .append("&enterprise_id=").append(enterpriseId)
                .append("&group_id=").append(groupId)
                .append("&menu_id=").append(menuId);
        if (childEnterpriseId != null && childEnterpriseId > 0) {
            url.append("&child_enterprise_id=").append(childEnterpriseId);
        }
        long timeoutSec = Math.max(1, properties.getReadTimeoutMs() / 1000);
        Map<String, String> headers = new HashMap<>(1);
        headers.put("X-API-Key", properties.getApiKey().trim());
        String body;
        try {
            body = HttpClientService.doGet(url.toString(), headers, timeoutSec);
        } catch (RuntimeException ex) {
            log.warn("[schedule-sts] 请求异常 userId={} url={} : {}", userId, maskUrl(url.toString()), ex.getMessage());
            throw new RetryableScheduleException("STS 请求失败: " + ex.getMessage());
        }
        if (StringUtils.isBlank(body)) {
            log.warn("[schedule-sts] 响应为空 userId={} url={}（非 200 时 HttpClient 不返回 body，请检查 X-API-Key 与 STS 状态码）",
                    userId, maskUrl(url.toString()));
            throw new RetryableScheduleException("STS 响应为空");
        }
        JSONObject root;
        try {
            root = JSONObject.parseObject(body);
        } catch (RuntimeException ex) {
            throw new RetryableScheduleException("STS 响应非 JSON");
        }
        String message = root.getString("message");
        if (!"success".equalsIgnoreCase(message)) {
            throw new NonRetryableScheduleException("STS 返回失败: " + message);
        }
        JSONObject data = root.getJSONObject("data");
        if (data == null) {
            throw new RetryableScheduleException("STS data 为空");
        }
        String token = data.getString("token");
        if (StringUtils.isBlank(token)) {
            throw new NonRetryableScheduleException("STS token 为空");
        }
        long expiresIn = data.getLongValue("expires_in", 7200L);
        String tokenType = data.getString("token_type");
        log.debug("[schedule-sts] success userId={} menuId={}", userId, menuId);
        return new DatasetToken(tokenType, expiresIn, token);
    }

    private static String maskUrl(String url) {
        if (StringUtils.isBlank(url)) {
            return url;
        }
        int q = url.indexOf('?');
        return q > 0 ? url.substring(0, q) + "?..." : url;
    }
}
