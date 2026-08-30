package com.nxin.chatbot.usagequota.support;

import jakarta.annotation.Resource;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Component;

/**
 * 包级用量读写（Redis）。关闭包不删 key，历史可查。
 */
@Component
public class UsageQuotaUsageStore {

    @Resource
    private RedisTemplate redisTemplate;

    public long getUsed(Long packageId, String metricType) {
        if (packageId == null || metricType == null) {
            return 0L;
        }
        Object raw = redisTemplate.opsForValue().get(UsageQuotaRedisKeys.packageUsedKey(packageId, metricType));
        if (raw == null) {
            return 0L;
        }
        if (raw instanceof Number) {
            return ((Number) raw).longValue();
        }
        try {
            return Long.parseLong(String.valueOf(raw));
        } catch (RuntimeException e) {
            return 0L;
        }
    }

    public long incrBy(Long packageId, String metricType, long delta) {
        if (packageId == null || metricType == null || delta == 0L) {
            return getUsed(packageId, metricType);
        }
        Long after = redisTemplate.opsForValue().increment(
            UsageQuotaRedisKeys.packageUsedKey(packageId, metricType), delta);
        return after == null ? 0L : after;
    }

    public void decrBy(Long packageId, String metricType, long delta) {
        if (delta <= 0) {
            return;
        }
        incrBy(packageId, metricType, -delta);
    }
}
