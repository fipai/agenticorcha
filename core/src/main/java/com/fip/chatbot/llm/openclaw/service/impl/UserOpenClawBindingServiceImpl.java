package com.nxin.chatbot.llm.openclaw.service.impl;

import com.ctrip.framework.apollo.ConfigService;
import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.llm.openclaw.dao.UserOpenClawBindingDao;
import com.nxin.chatbot.llm.openclaw.domain.UserOpenClawBinding;
import com.nxin.chatbot.llm.openclaw.service.UserOpenClawBindingService;
import com.nxin.chatbot.llm.openclaw.util.OpenClawCryptoUtil;
import com.nxin.chatbot.llm.openclaw.vo.OpenClawGatewayStatusResponse;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;

import java.util.Date;
import java.util.concurrent.TimeUnit;

@Service
public class UserOpenClawBindingServiceImpl implements UserOpenClawBindingService {
    /** binding / heartbeat / ready Redis 存活天数，Apollo：openclaw.binding.cache-ttl-days */
    private static final String BINDING_CACHE_TTL_DAYS_KEY = "openclaw.binding.cache-ttl-days";
    private static final long DEFAULT_BINDING_CACHE_TTL_DAYS = 5L;

    @Resource
    private UserOpenClawBindingDao userOpenClawBindingDao;
    @Resource
    private OpenClawCryptoUtil openClawCryptoUtil;
    @Resource
    private RedisCache redisCache;

    @Override
    public UserOpenClawBinding getBySystemIdAndUserId(Integer systemId, Long userId) {
        return userOpenClawBindingDao.selectBySystemIdAndUserId(systemId, userId);
    }

    @Override
    public void saveOrUpdate(Integer systemId, Long userId, OpenClawGatewayStatusResponse status) {
        if (systemId == null || userId == null || status == null || status.getBaseUrl() == null || status.getApiKey() == null) {
            return;
        }
        UserOpenClawBinding exist = getBySystemIdAndUserId(systemId, userId);
        Date now = new Date();
        if (exist == null) {
            UserOpenClawBinding binding = new UserOpenClawBinding();
            binding.setSystemId(systemId);
            binding.setUserId(userId);
            binding.setBaseUrl(status.getBaseUrl());
            binding.setApiKeyEnc(openClawCryptoUtil.encrypt(status.getApiKey()));
            binding.setApiKeyDigest(openClawCryptoUtil.digest(status.getApiKey()));
            binding.setK8sState(status.getK8sState());
            binding.setLastTime(now);
            binding.setStatus(1);
            binding.setCreateTime(now);
            binding.setUpdateTime(now);
            userOpenClawBindingDao.insertSelective(binding);
        } else {
            exist.setBaseUrl(status.getBaseUrl());
            exist.setApiKeyEnc(openClawCryptoUtil.encrypt(status.getApiKey()));
            exist.setApiKeyDigest(openClawCryptoUtil.digest(status.getApiKey()));
            exist.setK8sState(status.getK8sState());
            exist.setLastTime(now);
            exist.setStatus(1);
            exist.setUpdateTime(now);
            userOpenClawBindingDao.updateByPrimaryKeySelective(exist);
        }
        setBindingCache(systemId, userId, status.getBaseUrl(), status.getApiKey(), status.getK8sState());
    }

    @Override
    public OpenClawGatewayStatusResponse getBindingConfig(Integer systemId, Long userId) {
        String cacheKey = RedisConstants.getOpenClawUserBindingKey(systemId, userId);
        OpenClawGatewayStatusResponse cacheObj = redisCache.getCacheObject(cacheKey);
        if (cacheObj != null && cacheObj.getBaseUrl() != null && cacheObj.getApiKey() != null) {
            return cacheObj;
        }
        UserOpenClawBinding exist = getBySystemIdAndUserId(systemId, userId);
        if (exist == null || exist.getStatus() == null || exist.getStatus() != 1) {
            return null;
        }
        OpenClawGatewayStatusResponse res = new OpenClawGatewayStatusResponse();
        res.setBaseUrl(exist.getBaseUrl());
        res.setApiKey(openClawCryptoUtil.decrypt(exist.getApiKeyEnc()));
        res.setK8sState(exist.getK8sState());
        setBindingCache(systemId, userId, res.getBaseUrl(), res.getApiKey(), res.getK8sState());
        return res;
    }

    @Override
    public void setBindingCache(Integer systemId, Long userId, String baseUrl, String apiKey, Integer k8sState) {
        OpenClawGatewayStatusResponse res = new OpenClawGatewayStatusResponse();
        res.setBaseUrl(baseUrl);
        res.setApiKey(apiKey);
        res.setK8sState(k8sState);
        long cacheTtlDays = resolveBindingCacheTtlDays();
        redisCache.setCacheObject(RedisConstants.getOpenClawUserBindingKey(systemId, userId), res, cacheTtlDays, TimeUnit.DAYS);
        // 心跳缓存：供网关判断实例回收策略（最近活跃时间）
        redisCache.setCacheObject(RedisConstants.getOpenClawUserHeartbeatKey(userId), System.currentTimeMillis(), cacheTtlDays, TimeUnit.DAYS);
        // 就绪缓存：仅 k8s_state=2 置 ready；其他状态移除 ready
        String readyKey = RedisConstants.getOpenClawUserReadyKey(systemId, userId);
        if (k8sState != null && k8sState == 2) {
            redisCache.setCacheObject(readyKey, 1, cacheTtlDays, TimeUnit.DAYS);
        } else {
            redisCache.deleteObject(readyKey);
        }
    }

    @Override
    public void setDomainRuntimeCache(String userDomainKey, Integer k8sState) {
        if (userDomainKey == null || userDomainKey.isBlank()) {
            return;
        }
        long cacheTtlDays = resolveBindingCacheTtlDays();
        redisCache.setCacheObject(RedisConstants.getOpenClawUserHeartbeatKey(userDomainKey), System.currentTimeMillis(), cacheTtlDays, TimeUnit.DAYS);
        String readyKey = RedisConstants.getOpenClawUserReadyKey(userDomainKey);
        if (k8sState != null && k8sState == 2) {
            redisCache.setCacheObject(readyKey, 1, cacheTtlDays, TimeUnit.DAYS);
        } else {
            redisCache.deleteObject(readyKey);
        }
    }

    private long resolveBindingCacheTtlDays() {
        long days = ConfigService.getAppConfig().getLongProperty(BINDING_CACHE_TTL_DAYS_KEY, DEFAULT_BINDING_CACHE_TTL_DAYS);
        return days > 0 ? days : DEFAULT_BINDING_CACHE_TTL_DAYS;
    }
}
