package com.nxin.chatbot.digital.cache.impl;

import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.redis.RedisService;
import com.nxin.chatbot.digital.cache.CommandCacheService;
import com.nxin.chatbot.digital.dao.DigitalHumanCommandGroupDao;
import com.nxin.chatbot.digital.dao.DigitalHumanDao;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.domain.DigitalHumanCommandGroup;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

import jakarta.annotation.Resource;

import java.util.List;
import java.util.Set;

/**
 * @Description: 指令缓存
 * @Author: wenyongyuan
 * @Date: 2023/9/18
 **/
@Component
@Slf4j
public class CommandCacheServiceImpl implements CommandCacheService {

    @Resource
    private RedisService redisService;
    @Resource
    private DigitalHumanDao digitalHumanDao;
    @Resource
    private DigitalHumanCommandGroupDao digitalHumanCommandGroupDao;


    @Override
    public void deleteSingleGroupCache(Long groupId) {
        if (groupId != null) {
            redisService.remove(RedisConstants.COMMAND_LIST_BY_GROUP_ID + groupId);
            Set<String> keys = redisService.scan(RedisConstants.COMMAND_LIST_BY_GROUP_ID_WITH_GROUP + "*");
            if (!CollectionUtils.isEmpty(keys)) {
                for (Object key : keys) {
                    redisService.remove(key.toString());
                }
            }
            // 分类对应的数字人列表
            List<DigitalHuman> list = digitalHumanDao.getDigitalHumanByCommandGroup(groupId);
            if (!CollectionUtils.isEmpty(list)) {
                list.forEach(this::deleteCacheByHuman);
            }
        }
    }

    /**
     * 删除指令分类缓存
     */
    @Override
    public void deleteAllGroupCache() {
        redisService.remove(RedisConstants.COMMAND_GROUP_ALL_LIST);
    }

    @Override
    public void deleteAllCommandCache() {
        redisService.remove(RedisConstants.COMMAND_ALL_LIST);
    }

    @Override
    public void deleteCacheByHuman(DigitalHuman digitalHuman) {
        String humanCode = digitalHuman.getCode();
        redisService.remove(RedisConstants.COMMAND_LIST_BY_HUMAN_ID + digitalHuman.getId());
        redisService.remove(RedisConstants.HUMAN_DEFAULT_CARD_LIST + humanCode);
        // 人员的卡片设置
        Set<String> userKeys = redisService.scan(RedisConstants.USER_CARD_LIST + humanCode + "*");
        if (!CollectionUtils.isEmpty(userKeys)) {
            for (String key : userKeys) {
                redisService.remove(key);
            }
        }
    }

    @Override
    public void deleteCacheByAffiliate(String mainHumanCode) {
        // 查询数字人是否绑定了附属数字人类型的技能
        List<DigitalHumanCommandGroup> digitalHumanCommandGroups = digitalHumanCommandGroupDao.selectHumanCommandGroupByPropertyType(mainHumanCode, 2);
        if (CollectionUtils.isEmpty(digitalHumanCommandGroups)) {
            log.info("数字人未绑定附属数字人类型的技能，mainHumanCode:{}", mainHumanCode);
            return;
        }
        // 删除数字人对应的指令缓存
        redisService.remove(RedisConstants.HUMAN_DEFAULT_CARD_LIST + mainHumanCode);
        // 人员的卡片设置
        Set<String> userKeys = redisService.scan(RedisConstants.USER_CARD_LIST + mainHumanCode + "*");
        if (!CollectionUtils.isEmpty(userKeys)) {
            for (String key : userKeys) {
                redisService.remove(key);
            }
        }
    }
}
