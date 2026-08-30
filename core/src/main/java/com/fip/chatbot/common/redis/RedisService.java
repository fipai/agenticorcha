package com.nxin.chatbot.common.redis;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * @author YanShuang
 * @since 2018/7/11 9:51
 */
public interface RedisService {
    /**
     * 写入缓存
     *
     * @param key   key
     * @param value value
     * @return boolean
     */
    public boolean set(final String key, Object value);

    /**
     * 写入缓存设置时效时间
     *
     * @param key
     * @param value
     * @param expireTime
     * @param timeUnit
     * @return
     */
    public boolean set(final String key, Object value, Long expireTime, TimeUnit timeUnit);

    /**
     * 批量删除对应的value
     *
     * @param keys
     */
    public void remove(final String... keys);

    /**
     * 批量删除key
     *
     * @param pattern
     */
    public void removePattern(final String pattern);

    /**
     * 删除对应的value
     *
     * @param key
     */
    public void remove(final String key);

    /**
     * 判断缓存中是否有对应的value
     *
     * @param key
     * @return
     */
    public boolean exists(final String key);

    /**
     * 读取缓存
     *
     * @param key
     * @return
     */
    public Object get(final String key);

    List<Object> multiGet(List<String> keys);

    /**
     * 哈希 添加
     *
     * @param key
     * @param hashKey
     * @param value
     */
    public void hashSet(String key, Object hashKey, Object value);

    /**
     * 哈希 添加
     *
     * @param key
     * @param mapValue
     */
    public void hashAllSet(String key, Map<?,?> mapValue);


    /**
     * hash map
     * @param key
     * @return
     */
    Map<Object, Object> hashEntries(String key);


    /**
     * 哈希获取数据
     *
     * @param key
     * @param hashKey
     * @return
     */
    public Object hashGet(String key, Object hashKey);


    /**
     * hash get
     * @param key
     * @return
     */
    Map<Object, Object> hashEntriesGet(String key);

    /**
     * 列表添加
     *
     * @param k
     * @param v
     */
    public void listAdd(String k, Object v);


    /**
     * 列表添加
     *
     * @param k
     * @param v
     */
    public void listLeftAdd(String k, Object v);


    /**
     * 尾插法
     * @param k
     * @param v
     */
    void listRightPush(String k, Object v);

    /**
     * 列表添加
     *
     * @param k
     * @param v
     */
    void listAllAdd(String k, Object ...values);
    /**
     * 列表获取
     *
     * @param k
     * @param l
     * @param l1
     * @return
     */
    <T> List<T> listGet(String k, long l, long l1);


    /**
     * 右侧获取
     * redis 版本太低 只支持单个获取
     * @param key
     * @return
     */
    Object listRightPopSingle(String key);


    /**
     * 从左侧获取一个数据（头）
     * @param key
     * @return
     */
    Object listLeftPopSingle(String key);


    /**
     * 集合添加
     *
     * @param key
     * @param value
     */
    public void setAdd(String key, Object value);

    /**
     * 集合获取
     *
     * @param key
     * @return
     */
    public Set<Object> setGet(String key);

    /**
     * 有序集合添加
     *
     * @param key
     * @param value
     * @param scoure
     */
    public void zSetAdd(String key, Object value, double scoure);

    /**
     * 有序集合获取(从小到大)
     *
     * @param key
     * @param scoure
     * @param scoure1
     * @return
     */
    public Set<Object> zSetGet(String key, double scoure, double scoure1);

    /**
     * 有序获取 按score从大到小排列的获取，index为0开始，先获取score大的，range有的获取方法，reversRange都有
     * @param key
     * @param start
     * @param end
     * @return
     */
    Set<Object> zSetReverseGet(String key, long start, long  end);

    boolean setNx(String key, String value);



    /**
     * +1
     * @param key
     * @return
     */
    Long increment(String key);

    /**
     * 通过key获取锁
     *
     * @param lockKey
     * @return com.nxin.etposvr.basic.common.redis.RedisLock
     * @author ZhuPengFei
     * @since 2018/8/17 13:27
     */
    RedisLock getRLock(String lockKey);

    /**
     * 统计一天内的次数并累计
     *
     * @param key
     * @return
     */
    long getDayTimes(String key);


    /**
     * 设置过期时间
     * @param cacheKey
     * @param expireTime
     * @param timeUnit
     * @return
     */
    Boolean  expire(String cacheKey, Long expireTime, TimeUnit timeUnit);


    Set<String> scan(String pattern);




}
