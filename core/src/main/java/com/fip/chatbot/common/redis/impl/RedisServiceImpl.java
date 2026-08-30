package com.nxin.chatbot.common.redis.impl;


import com.nxin.chatbot.common.redis.RedisLock;
import com.nxin.chatbot.common.redis.RedisService;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.data.redis.core.*;
import org.springframework.data.redis.support.atomic.RedisAtomicLong;
import org.springframework.stereotype.Service;

import jakarta.annotation.Resource;

import java.io.Serializable;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.TimeUnit;

/**
 * @author sunlingjun
 * @explain redis
 * @since 2021/09/18 15:50
 */
@Service
@Slf4j
public class RedisServiceImpl implements RedisService {

    @Resource
    RedisTemplate redisTemplate;

    /**
     * 写入缓存
     *
     * @param key   key
     * @param value value
     * @return true/false
     */
    @Override
    public boolean set(final String key, Object value) {
        boolean result = false;
        try {
            ValueOperations<Serializable, Object> operations = redisTemplate.opsForValue();
            operations.set(key, value);
            result = true;
        } catch (RuntimeException e) {
            log.error("Redis set 失败,key:{}", key, e);
        }
        return result;
    }

    /**
     * 写入缓存设置时效时间
     *
     * @param key   key
     * @param value value
     * @return true/false
     */
    @Override
    public boolean set(final String key, Object value, Long expireTime, TimeUnit timeUnit) {
        boolean result = false;
        try {
            ValueOperations operations = redisTemplate.opsForValue();
            operations.set(key, value);
            redisTemplate.expire(key, expireTime, timeUnit);
            result = true;
        } catch (RuntimeException e) {
            log.error("Redis set+expire 失败,key:{}, expireTime:{}, timeUnit:{}", key, expireTime, timeUnit, e);
        }
        return result;
    }

    /**
     * 批量删除对应的value
     *
     * @param keys keys
     */
    @Override
    public void remove(final String... keys) {
        for (String key : keys) {
            remove(key);
        }
    }

    /**
     * 批量删除key
     *
     * @param pattern 正则
     */
    @Override
    public void removePattern(final String pattern) {
        Set<Serializable> keys = redisTemplate.keys(pattern);
        if (keys.size() > 0) {
            redisTemplate.delete(keys);
        }
    }

    /**
     * 删除对应的value
     *
     * @param key key
     */
    @Override
    public void remove(final String key) {
        if (exists(key)) {
            redisTemplate.delete(key);
        }
    }

    /**
     * 判断缓存中是否有对应的value
     *
     * @param key key
     * @return true/false
     */
    @Override
    public boolean exists(final String key) {
        return redisTemplate.hasKey(key);
    }

    /**
     * 读取缓存
     *
     * @param key key
     * @return 数据
     */
    @Override
    public Object get(final String key) {
        Object result = null;
        ValueOperations<Serializable, Object> operations = redisTemplate.opsForValue();
        result = operations.get(key);
        return result;
    }

    /**
     * String 批量获取
     *
     * @param keys keys
     * @return
     */
    @Override
    public List<Object> multiGet(List<String> keys) {

        return redisTemplate.opsForValue().multiGet(keys);
    }

    /**
     * 哈希 添加
     *
     * @param key     key
     * @param hashKey hashKey
     * @param value   value
     */
    @Override
    public void hashSet(String key, Object hashKey, Object value) {
        HashOperations<String, Object, Object> hash = redisTemplate.opsForHash();
        hash.put(key, hashKey, value);
    }
    /**
     * 哈希 添加
     *
     * @param key     key
     * @param mapValue mapValue
     */
    @Override
    public void hashAllSet(String key, Map<?,?> mapValue) {
        HashOperations<String, Object, Object> hash = redisTemplate.opsForHash();
        hash.putAll(key, mapValue);
    }

    /**
     * 哈希获取数据(map)
     *
     * @param key     key
     * @return 数据
     */
    @Override
    public Map<Object, Object> hashEntries(String key) {
        HashOperations<String, Object, Object> hash = redisTemplate.opsForHash();
        return hash.entries(key);
    }
    /**
     * 哈希获取数据
     *
     * @param key     key
     * @param hashKey hashKey
     * @return 数据
     */
    @Override
    public Object hashGet(String key, Object hashKey) {
        HashOperations<String, Object, Object> hash = redisTemplate.opsForHash();
        return hash.get(key, hashKey);
    }
    @Override
    public Map<Object, Object> hashEntriesGet(String key) {
        HashOperations<String, Object, Object> hash = redisTemplate.opsForHash();
        return hash.entries(key);
    }

    /**
     * 列表添加 ()
     *
     * @param k key
     * @param v value
     */
    @Override
    public void listAdd(String k, Object v) {
        ListOperations<String, Object> list = redisTemplate.opsForList();
        list.rightPush(k, v);
    }

    /**
     * 列表添加 (最新的在最上面) 头插法
     *
     * @param k key
     * @param v value
     */
    @Override
    public void listLeftAdd(String k, Object v) {
        ListOperations<String, Object> list = redisTemplate.opsForList();
        list.leftPush(k, v);
    }

    @Override
    public void listRightPush(String k, Object v) {
        ListOperations<String, Object> list = redisTemplate.opsForList();
        list.rightPush(k, v);
    }

    /**
     * 列表添加
     *
     * @param k key
     * @param values
     */
    @Override
    public void listAllAdd(String k, Object ...values) {
        ListOperations<String, Object> list = redisTemplate.opsForList();
        list.rightPushAll(k, values);
    }

    /**
     * 列表获取
     *
     * @param key   value
     * @param start start index
     * @param end   end index
     * @return 数据
     */
    @Override
    public <T> List<T> listGet(String key, long start, long end) {
        ListOperations<String, T> list = redisTemplate.opsForList();
        return list.range(key, start, end);
    }

    @Override
    public Object listRightPopSingle(String key) {
        ListOperations<String, Object> list = redisTemplate.opsForList();
        return list.rightPop(key);
    }

    @Override
    public Object listLeftPopSingle(String key) {
        ListOperations<String, Object> list = redisTemplate.opsForList();
        return list.leftPop(key);
    }

    /**
     * 集合添加
     *
     * @param key   key
     * @param value value
     */
    @Override
    public void setAdd(String key, Object value) {
        SetOperations<String, Object> set = redisTemplate.opsForSet();
        set.add(key, value);
    }

    /**
     * 集合获取
     *
     * @param key key
     * @return 数据
     */
    @Override
    public Set<Object> setGet(String key) {
        SetOperations<String, Object> set = redisTemplate.opsForSet();
        return set.members(key);
    }

    /**
     * 有序集合添加
     *
     * @param key    key
     * @param value  value
     * @param scoure scoure
     */
    @Override
    public void zSetAdd(String key, Object value, double scoure) {
        ZSetOperations<String, Object> zset = redisTemplate.opsForZSet();
        zset.add(key, value, scoure);
    }

    /**
     * 有序集合获取
     *
     * @param key key
     * @param mix mix
     * @param max max
     * @return 数据
     */
    @Override
    public Set<Object> zSetGet(String key, double mix, double max) {
        ZSetOperations<String, Object> zset = redisTemplate.opsForZSet();
        return zset.rangeByScore(key, mix, max);
    }


    @Override
    public Set<Object> zSetReverseGet(String key, long start, long  end) {
        ZSetOperations<String, Object> zset = redisTemplate.opsForZSet();
        return zset.reverseRange(key, start, end);
    }

    /**
     *
     * @param key
     * @param value
     * @return
     */
    @Override
    public boolean setNx(String key, String value) {
        return redisTemplate.getConnectionFactory().getConnection().setNX(key.getBytes(), value.getBytes());
    }

    @Override
    public Long increment(String key){
        return redisTemplate.opsForValue().increment(key);
    }

    @Override
    public long getDayTimes(String key) {
        if (StringUtils.isBlank(key)) {
            return 0;
        }
        SimpleDateFormat sdf = new SimpleDateFormat("yyyyMMdd");
        Date date = new Date();
        String formatDate = sdf.format(date);
        key = formatDate + ":" + key;
        Long incr = getIncr(key, getEndMillisTime());
        if (incr == 0) {
            incr = getIncr(key, getEndMillisTime());
        }
        if (incr == null) {
            return 0;
        }
        return incr;
    }

    public Long getIncr(String key, long liveTime) {
        RedisAtomicLong entityIdCounter = new RedisAtomicLong(key, Objects.requireNonNull(redisTemplate.getConnectionFactory()));
        long increment = entityIdCounter.getAndIncrement();
        if (increment == 0 && liveTime > 0) {//初始设置过期时间
            entityIdCounter.expire(liveTime, TimeUnit.MILLISECONDS);//单位毫秒
        }
        return increment;
    }

    //现在到今天结束的毫秒数
    private Long getEndMillisTime() {
        Calendar todayEnd = Calendar.getInstance();
        // Calendar.HOUR 12小时制
        // HOUR_OF_DAY 24小时制
        todayEnd.set(Calendar.HOUR_OF_DAY, 23);
        todayEnd.set(Calendar.MINUTE, 59);
        todayEnd.set(Calendar.SECOND, 59);
        todayEnd.set(Calendar.MILLISECOND, 999);
        return todayEnd.getTimeInMillis() - System.currentTimeMillis();
    }

    /**
     * 通过key获取锁
     *
     * @param lockKey
     * @return com.nxin.etposvr.basic.common.redis.RedisLock
     * @author ZhuPengFei
     * @since 2018/8/17 13:27
     */
    @Override
    public RedisLock getRLock(String lockKey) {
        return new RedisLock(redisTemplate, lockKey);
    }


    @Override
    public Boolean  expire(String cacheKey, Long expireTime, TimeUnit timeUnit) {
        return redisTemplate.expire(cacheKey, expireTime, timeUnit);
    }


    /**
     * scan 方法
     * @param pattern
     * @return
     */
    public Set<String> scan(String pattern) {
        return (Set<String>) redisTemplate.execute((RedisCallback<Set<String>>) connection -> {
            Set<String> keysTmp = new HashSet<>();
            Cursor<byte[]> cursor = connection.scan(ScanOptions.scanOptions().match(pattern).count(1000).build());
            while (cursor.hasNext()) {
                keysTmp.add(new String(cursor.next()));
            }
            return keysTmp;
        });
    }

}
