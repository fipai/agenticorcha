package com.nxin.chatbot.engram.service;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.engram.config.EngramProperties;
import org.springframework.stereotype.Service;

import java.util.concurrent.TimeUnit;

/**
 * 个人 soul / memory Redis 缓存（TTL 30 天，仅 AI 大脑 completeTurn 写入）。
 */
@Service
public class EngramUserCacheService {

    private final RedisCache redisCache;
    private final EngramProperties properties;

    public EngramUserCacheService(RedisCache redisCache, EngramProperties properties) {
        this.redisCache = redisCache;
        this.properties = properties;
    }

    public JSONObject getUserSoul(String boId) {
        return getJson(RedisConstants.getEngramSoulKey(boId));
    }

    public JSONObject getUserMemory(String boId) {
        return getJson(RedisConstants.getEngramMemoryKey(boId));
    }

    public void saveUserSoul(String boId, JSONObject userSoul) {
        if (StringUtils.isEmpty(boId) || userSoul == null || userSoul.isEmpty()) {
            return;
        }
        redisCache.setCacheObject(RedisConstants.getEngramSoulKey(boId), userSoul.toJSONString(),
            cacheTtlDays(), TimeUnit.DAYS);
    }

    public void saveUserMemory(String boId, JSONObject userMemory) {
        if (StringUtils.isEmpty(boId) || userMemory == null) {
            return;
        }
        redisCache.setCacheObject(RedisConstants.getEngramMemoryKey(boId), userMemory.toJSONString(),
            cacheTtlDays(), TimeUnit.DAYS);
    }

    private JSONObject getJson(String key) {
        String raw = redisCache.getCacheObject(key);
        if (StringUtils.isEmpty(raw)) {
            return null;
        }
        try {
            return JSONObject.parseObject(raw);
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private long cacheTtlDays() {
        int days = properties.getCache().getUserTtlDays();
        return days > 0 ? days : 30;
    }
}
