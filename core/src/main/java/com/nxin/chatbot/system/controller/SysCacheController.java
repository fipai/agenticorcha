package com.nxin.chatbot.system.controller;

import com.alibaba.fastjson2.JSON;
import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.system.domain.SysCache;
import com.nxin.common.entity.SysResult;

import com.nxin.common.enums.CacheType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.util.CollectionUtils;
import org.springframework.web.bind.annotation.*;

import jakarta.annotation.Resource;
import java.util.*;

import static com.nxin.chatbot.common.constants.RedisConstants.PLAT_PREFIX;

/**
 * 缓存监控
 *
 * @author slj
 * @date 2022/09/28 14:14
 **/
@RestController
@RequestMapping("/api/monitor/v1/cache")
public class SysCacheController extends BaseController {

    private static final Logger log = LoggerFactory.getLogger(SysCacheController.class);

    @Resource
    private RedisTemplate<String, String> redisTemplate;

    private final static List<SysCache> caches = new ArrayList<SysCache>();
    {
        caches.add(new SysCache(RedisConstants.SYS_DICT_KEY, "字典类型", CacheType.STRING.getType()));
        caches.add(new SysCache(RedisConstants.HUMAN_CACHE, "数字人account_id", CacheType.STRING.getType()));
        caches.add(new SysCache(RedisConstants.HUMAN_CODE_CACHE, "数字人code", CacheType.STRING.getType()));
        caches.add(new SysCache(RedisConstants.HUMAN_CACHE_ACCOUNT_ID, "数字人公众号", CacheType.STRING.getType()));
        caches.add(new SysCache(RedisConstants.BOT_CHANNEL, "机器人通道", CacheType.STRING.getType()));
        caches.add(new SysCache(RedisConstants.OPEN_PLAT_TOKEN, "token", CacheType.STRING.getType()));
        caches.add(new SysCache(RedisConstants.LABEL_BY_FIRST_CATEGORY_ID, "category 分类(一级)缓存 key", CacheType.LIST.getType()));
        caches.add(new SysCache(RedisConstants.COMMAND_ALL_LIST, "所有指令集合", CacheType.SORT_SET.getType()));
        caches.add(new SysCache(RedisConstants.COMMAND_LIST_BY_GROUP_ID, "根据groupId分类缓存指令", CacheType.SORT_SET.getType()));
        caches.add(new SysCache(RedisConstants.COMMAND_LIST_BY_GROUP_ID_WITH_GROUP, "根据groupId分类多分类一起缓存指令", CacheType.SORT_SET.getType()));
        caches.add(new SysCache(RedisConstants.LABEL_INFO_BY_ID, "通过id查询的label详情", CacheType.STRING.getType()));
        caches.add(new SysCache(RedisConstants.SKILLS_API_META, "数字人技能metabase接口元数据信息", CacheType.STRING.getType()));
        caches.add(new SysCache(RedisConstants.SKILLS_API_META_V2, "(V2)数字人技能metabase接口元数据信息", CacheType.STRING.getType()));
        caches.add(new SysCache(RedisConstants.SKILLS_API, "数字人技能metabase接口信息", CacheType.STRING.getType()));
        caches.add(new SysCache(RedisConstants.QA_MODEL_20231020, "答复模板缓存数据20231020", CacheType.STRING.getType()));
        caches.add(new SysCache(RedisConstants.KNOWLEDGE_API, "数字人绑定知识库列表", CacheType.STRING.getType()));
        caches.add(new SysCache(RedisConstants.KNOWLEDGE_API_V3, "数字人绑定知识库列表V3", CacheType.STRING.getType()));
        caches.add(new SysCache(RedisConstants.GPT_HANDLEPARAMS, "返回给大模型的数据", CacheType.STRING.getType()));
        caches.add(new SysCache(RedisConstants.WORKFLOW_DETAIL, "数字人绑定的专家分析", CacheType.STRING.getType()));
        caches.add(new SysCache(RedisConstants.APISET_DATASET_META_SKILL_METABASE_ITEM, "接口集元信息", CacheType.STRING.getType()));
    }
    //code:cache
    private final static Map<String, List<SysCache>> cacheCodeMap = new HashMap<>() {{
        put("BMS", caches);
    }};

    @GetMapping("/cache")
    public SysResult<?> getInfo() throws Exception {
        Properties info = (Properties) redisTemplate.execute((RedisCallback<Object>) connection -> connection.info());
        Properties commandStats = (Properties) redisTemplate.execute((RedisCallback<Object>) connection -> connection.info("commandstats"));
        Object dbSize = redisTemplate.execute((RedisCallback<Object>) connection -> connection.dbSize());

        Map<String, Object> result = new HashMap<>(3);
        result.put("info", info);
        result.put("dbSize", dbSize);

        List<Map<String, String>> pieList = new ArrayList<>();
        commandStats.stringPropertyNames().forEach(key -> {
            Map<String, String> data = new HashMap<>(2);
            String property = commandStats.getProperty(key);
            data.put("name", StringUtils.removeStart(key, "cmdstat_"));
            data.put("value", StringUtils.substringBetween(property, "calls=", ",usec"));
            pieList.add(data);
        });
        result.put("commandStats", pieList);
        return SysResult.success(result);
    }

    @GetMapping("/getNames")
    public SysResult<?> cache(@RequestParam(required = false) String cacheName, @RequestParam("platformCode") String platformCode) {
        List<SysCache> cacheList = new ArrayList<>();
        List<SysCache> sysCaches = cacheCodeMap.get(platformCode);
        if (CollectionUtils.isEmpty(sysCaches)){
            return SysResult.success(cacheList);
        }
        if (StringUtils.isNotBlank(cacheName)) {
            for (SysCache cach : sysCaches) {
                if (cach.getCacheName().contains(cacheName)) {
                    cacheList.add(cach);
                }
            }
        } else {
            cacheList.addAll(sysCaches);
        }
        for (SysCache cach : cacheList) {
            cach.setCacheTypeName(CacheType.getNameByType(cach.getCacheType()));
        }
        return SysResult.success(cacheList);
    }

    @GetMapping("/getKeys/{cacheName}")
    public SysResult<?> getCacheKeys(@PathVariable String cacheName) {
        Set<String> cacheKeys = redisTemplate.keys(cacheName + "*");
        return SysResult.success(cacheKeys);
    }

    @GetMapping("/getValue/{cacheType}/{cacheName}/{cacheKey}")
    public SysResult<?> getCacheValue(@PathVariable String cacheName, @PathVariable String cacheKey, @PathVariable int cacheType) {
        SysCache sysCache = null;
        try {
            if (cacheType == CacheType.STRING.getType()) {
                Object cacheValue = redisTemplate.opsForValue().get(cacheKey);
                sysCache = new SysCache(cacheName, cacheKey, JSON.toJSONString(cacheValue));
            } else if (cacheType == CacheType.LIST.getType()) {
                Object range = redisTemplate.opsForList().range(cacheKey, 0, -1);
                sysCache = new SysCache(cacheName, cacheKey, JSON.toJSONString(range));
            } else if (cacheType == CacheType.HASH.getType()) {
                Object entries = redisTemplate.opsForHash().entries(cacheKey);
                sysCache = new SysCache(cacheName, cacheKey, JSON.toJSONString(entries));
            } else if (cacheType == CacheType.SET.getType()) {
                Object members = redisTemplate.opsForSet().members(cacheKey);
                sysCache = new SysCache(cacheName, cacheKey, JSON.toJSONString(members));
            } else if (cacheType == CacheType.SORT_SET.getType()) {
                Object strings = redisTemplate.opsForZSet().reverseRange(cacheKey, 0, -1);
                sysCache = new SysCache(cacheName, cacheKey, JSON.toJSONString(strings));
            } else {
                log.warn("类型异常:【{}】", cacheType);
            }
        } catch (RuntimeException e) {
            log.error("获取失败", e);
            return SysResult.fail("获取失败！");
        }
        return SysResult.success(sysCache);
    }

    @DeleteMapping("/clearCacheName/{cacheName}")
    public SysResult<?> clearCacheName(@PathVariable String cacheName) {
        Collection<String> cacheKeys = redisTemplate.keys(cacheName + "*");
        redisTemplate.delete(cacheKeys);
        return SysResult.success();
    }

    @DeleteMapping("/clearCacheKey/{cacheKey}")
    public SysResult<?> clearCacheKey(@PathVariable String cacheKey) {
        redisTemplate.delete(cacheKey);
        return SysResult.success();
    }

    @DeleteMapping("/clearCacheAll")
    public SysResult<?> clearCacheAll() {
        Collection<String> cacheKeys = redisTemplate.keys(PLAT_PREFIX +"*");
        redisTemplate.delete(cacheKeys);
        return SysResult.success();
    }
}
