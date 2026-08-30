package com.nxin.chatbot.schedule.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.redis.RedisLock;
import com.nxin.chatbot.common.redis.RedisService;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.schedule.client.DatasetToken;
import com.nxin.chatbot.schedule.client.PdpiStsClient;
import com.nxin.chatbot.schedule.config.ScheduleConstants;
import com.nxin.chatbot.schedule.config.ScheduleDatasetTokenProperties;
import com.nxin.chatbot.schedule.domain.ScheduleTaskInstance;
import com.nxin.chatbot.schedule.exception.NonRetryableScheduleException;
import com.nxin.chatbot.schedule.exception.RetryableScheduleException;
import com.nxin.chatbot.schedule.service.ScheduleDatasetTokenService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.concurrent.TimeUnit;

@Slf4j
@Service
public class ScheduleDatasetTokenServiceImpl implements ScheduleDatasetTokenService {

    private static final long MIN_CACHE_TTL_SECONDS = 60L;

    @Resource
    private ScheduleDatasetTokenProperties properties;
    @Resource
    private PdpiStsClient pdpiStsClient;
    @Resource
    private RedisService redisService;

    @Override
    public String resolveForInstance(ScheduleTaskInstance instance) {
        if (!properties.isEnabled()) {
            return null;
        }
        if (instance == null || instance.getExecutorUserId() == null) {
            throw new NonRetryableScheduleException("执行人为空，无法换取 dataset-token");
        }
        JSONObject payload = enrichPayloadContext(parsePayload(instance.getPayloadJson()));
        String enterpriseId = payload.getString("enterpriseId");
        String groupId = payload.getString("groupId");
        if (StringUtils.isBlank(enterpriseId) || StringUtils.isBlank(groupId)) {
            throw new NonRetryableScheduleException("payload 缺少 enterpriseId 或 groupId");
        }
        String menuId = resolveMenuId(payload);
        Long childEnterpriseId = resolveChildEnterpriseId(payload);
        long userId = instance.getExecutorUserId();
        String cacheKey = buildCacheKey(userId, enterpriseId, groupId, menuId, childEnterpriseId);
        if (properties.isCacheEnabled()) {
            String cached = readValidCache(cacheKey);
            if (cached != null) {
                return cached;
            }
        }
        return fetchWithLock(userId, enterpriseId, groupId, menuId, childEnterpriseId, cacheKey);
    }

    private String fetchWithLock(long userId, String enterpriseId, String groupId, String menuId,
                                 Long childEnterpriseId, String cacheKey) {
        if (!properties.isCacheEnabled()) {
            return fetchFresh(userId, enterpriseId, groupId, menuId, childEnterpriseId, cacheKey);
        }
        String lockKey = ScheduleConstants.KEY_DATASET_TOKEN_LOCK_PREFIX + userId + ":" + enterpriseId + ":" + groupId
                + ":" + menuId + ":" + cacheChildSegment(childEnterpriseId);
        RedisLock lock = redisService.getRLock(lockKey);
        boolean acquired = false;
        try {
            try {
                acquired = lock.lock();
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
            if (acquired) {
                String cached = readValidCache(cacheKey);
                if (cached != null) {
                    return cached;
                }
                return fetchFresh(userId, enterpriseId, groupId, menuId, childEnterpriseId, cacheKey);
            }
        } finally {
            if (acquired) {
                lock.unlock();
            }
        }
        for (int i = 0; i < 20; i++) {
            String cached = readValidCache(cacheKey);
            if (cached != null) {
                return cached;
            }
            try {
                TimeUnit.MILLISECONDS.sleep(50L);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        return fetchFresh(userId, enterpriseId, groupId, menuId, childEnterpriseId, cacheKey);
    }

    private String fetchFresh(long userId, String enterpriseId, String groupId, String menuId,
                              Long childEnterpriseId, String cacheKey) {
        DatasetToken token = pdpiStsClient.fetch(userId, Long.parseLong(enterpriseId), Long.parseLong(groupId), menuId,
                childEnterpriseId);
        long expiresAt = System.currentTimeMillis() + token.expiresIn() * 1000L;
        if (properties.isCacheEnabled()) {
            JSONObject cacheValue = new JSONObject();
            cacheValue.put("token", token.token());
            cacheValue.put("tokenType", token.tokenType());
            cacheValue.put("expiresAt", expiresAt);
            long ttl = Math.max(MIN_CACHE_TTL_SECONDS, token.expiresIn() - properties.getRefreshAheadSeconds());
            redisService.set(cacheKey, cacheValue.toJSONString(), ttl, TimeUnit.SECONDS);
        }
        log.debug("[schedule-dataset-token] refreshed userId={} menuId={} token={}", userId, menuId, mask(token.token()));
        return token.token();
    }

    private String readValidCache(String cacheKey) {
        Object raw = redisService.get(cacheKey);
        if (raw == null) {
            return null;
        }
        try {
            JSONObject o = JSON.parseObject(String.valueOf(raw));
            long expiresAt = o.getLongValue("expiresAt");
            long refreshBefore = properties.getRefreshAheadSeconds() * 1000L;
            if (System.currentTimeMillis() < expiresAt - refreshBefore) {
                return o.getString("token");
            }
        } catch (RuntimeException ex) {
            log.warn("[schedule-dataset-token] cache parse error key={}", cacheKey);
        }
        return null;
    }

    private String resolveMenuId(JSONObject payload) {
        String fromPayload = payload.getString("menuId");
        if (StringUtils.isNotBlank(fromPayload)) {
            return fromPayload.trim();
        }
        String configured = properties.resolveConfiguredMenuId();
        if (configured != null) {
            return configured;
        }
        throw new NonRetryableScheduleException("menu_id 未配置");
    }

    /** payload 根级缺省时，从嵌套 {@code msgInput} 补齐 enterpriseId / groupId。 */
    private static JSONObject enrichPayloadContext(JSONObject payload) {
        if (payload == null) {
            return new JSONObject();
        }
        JSONObject msgInput = payload.getJSONObject("msgInput");
        if (msgInput == null) {
            return payload;
        }
        if (StringUtils.isBlank(payload.getString("enterpriseId")) && StringUtils.isNotBlank(msgInput.getString("enterpriseId"))) {
            payload.put("enterpriseId", msgInput.getString("enterpriseId"));
        }
        if (StringUtils.isBlank(payload.getString("groupId")) && StringUtils.isNotBlank(msgInput.getString("groupId"))) {
            payload.put("groupId", msgInput.getString("groupId"));
        }
        if (StringUtils.isBlank(payload.getString("factoryId")) && StringUtils.isNotBlank(msgInput.getString("factoryId"))) {
            payload.put("factoryId", msgInput.getString("factoryId"));
        }
        return payload;
    }

    /**
     * STS {@code child_enterprise_id}：业务环境 {@code factoryId}（猪场等子企业/场 ID）。
     */
    private static Long resolveChildEnterpriseId(JSONObject payload) {
        if (payload == null) {
            return null;
        }
        String factoryId = payload.getString("factoryId");
        if (StringUtils.isBlank(factoryId)) {
            JSONObject msgInput = payload.getJSONObject("msgInput");
            if (msgInput != null) {
                factoryId = msgInput.getString("factoryId");
                if (StringUtils.isBlank(factoryId)) {
                    factoryId = firstNonBlank(
                            msgInput.getString("pigFarmId"),
                            msgInput.getString("chickenFarmId"),
                            msgInput.getString("sheepFarmId"),
                            msgInput.getString("rabbitFarmId"),
                            msgInput.getString("duckFarmId"));
                }
            }
        }
        if (StringUtils.isBlank(factoryId)) {
            return null;
        }
        try {
            long id = Long.parseLong(factoryId.trim());
            return id > 0 ? id : null;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static String firstNonBlank(String... values) {
        if (values == null) {
            return null;
        }
        for (String value : values) {
            if (StringUtils.isNotBlank(value)) {
                return value;
            }
        }
        return null;
    }

    private static String cacheChildSegment(Long childEnterpriseId) {
        return childEnterpriseId == null ? "0" : String.valueOf(childEnterpriseId);
    }

    private static JSONObject parsePayload(String payloadJson) {
        if (StringUtils.isBlank(payloadJson)) {
            return new JSONObject();
        }
        try {
            return JSON.parseObject(payloadJson);
        } catch (RuntimeException ex) {
            throw new NonRetryableScheduleException("payload_json 非合法 JSON");
        }
    }

    private static String buildCacheKey(long userId, String enterpriseId, String groupId, String menuId,
                                        Long childEnterpriseId) {
        return ScheduleConstants.KEY_DATASET_TOKEN_PREFIX + userId + ":" + enterpriseId + ":" + groupId + ":" + menuId
                + ":" + cacheChildSegment(childEnterpriseId);
    }

    static String mask(String token) {
        if (StringUtils.isBlank(token) || token.length() <= 12) {
            return "***";
        }
        return token.substring(0, 8) + "..." + token.substring(token.length() - 4);
    }
}
