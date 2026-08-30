package com.nxin.chatbot.digital.service.impl.function;

import com.alibaba.fastjson2.JSON;
import com.nxin.chatbot.common.redis.RedisService;
import com.nxin.chatbot.digital.dao.HomepageFunctionBindingDao;
import com.nxin.chatbot.digital.domain.function.HomepageFunctionBindType;
import com.nxin.chatbot.digital.service.function.HomepageFunctionBindingService;
import jakarta.annotation.Resource;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * 首页功能分类扩展绑定服务实现
 */
@Service
public class HomepageFunctionBindingServiceImpl implements HomepageFunctionBindingService {

    private static final Logger logger = LoggerFactory.getLogger(HomepageFunctionBindingServiceImpl.class);

    private static final String REDIS_KEY_PREFIX = "chatbot:digital:hp_func_binding:distinct:";

    @Resource
    private RedisService redisService;

    @Resource
    private HomepageFunctionBindingDao homepageFunctionBindingDao;

    /**
     * 全库去重 bind_value 列表在 Redis 中的过期时间（秒）
     */
    @Value("${digital.homepage-function-binding.distinct-redis-ttl-seconds:600}")
    private long distinctRedisTtlSeconds;

    @Override
    public List<String> getDistinctBindValues(int bindType) {
        String key = buildDistinctRedisKey(bindType);
        Object cached = redisService.get(key);
        if (cached != null) {
            List<String> fromCache = convertCachedToStringList(cached);
            if (fromCache != null) {
                return fromCache;
            }
        }
        List<String> fromDb = homepageFunctionBindingDao.selectDistinctBindValuesByBindType(bindType);
        if (fromDb == null) {
            fromDb = Collections.emptyList();
        }
        try {
            String jsonPayload = JSON.toJSONString(fromDb);
            redisService.set(key, jsonPayload, distinctRedisTtlSeconds, TimeUnit.SECONDS);
        } catch (RuntimeException e) {
            logger.warn("写入 Redis 失败, key:{}, bindType:{}", key, bindType, e);
        }
        return new ArrayList<>(fromDb);
    }

    @Override
    public void evictDistinctBindValues(int bindType) {
        redisService.remove(buildDistinctRedisKey(bindType));
    }

    @Override
    public void evictDistinctBindValuesForAllTrackedTypes() {
        for (int bindType : HomepageFunctionBindType.BIND_TYPES_FOR_DISTINCT_AGGREGATE) {
            evictDistinctBindValues(bindType);
        }
    }

    private static String buildDistinctRedisKey(int bindType) {
        return REDIS_KEY_PREFIX + bindType;
    }

    /**
     * 将 Redis 中的 JSON 数组字符串解析为字符串列表
     *
     * @param cached 缓存对象（须为 JSON 数组字符串）
     * @return 列表；非字符串或解析失败时返回 null，由调用方回源数据库
     */
    private static List<String> convertCachedToStringList(Object cached) {
        if (!(cached instanceof String str)) {
            return null;
        }
        String trimmed = str.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        try {
            List<String> parsed = JSON.parseArray(trimmed, String.class);
            return parsed != null ? new ArrayList<>(parsed) : new ArrayList<>();
        } catch (RuntimeException e) {
            return null;
        }
    }
}
