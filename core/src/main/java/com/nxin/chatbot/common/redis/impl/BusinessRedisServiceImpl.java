package com.nxin.chatbot.common.redis.impl;

import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.redis.BusinessRedisService;
import com.nxin.chatbot.common.redis.RedisCache;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * @Description:
 * @Author: wenyongyuan
 * @Date: 2025/11/22
 **/
@Service
@Slf4j
@Async
public class BusinessRedisServiceImpl implements BusinessRedisService {
    @Resource
    private RedisCache redisCache;


    @Override
    public void removeFunctionSkillMetaInfoCache(List<Long> functionIdList) {
        if (CollectionUtils.isEmpty(functionIdList)) {
            return;
        }
        functionIdList.forEach(functionId -> {
            redisCache.deleteObject(RedisConstants.getFunctionSkillMetaCacheKey(functionId));
        });
    }
}
