package com.nxin.chatbot.digital.service.impl;

import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.redis.RedisService;
import com.nxin.chatbot.digital.cache.CommandCacheService;
import com.nxin.chatbot.digital.dao.CommandDao;
import com.nxin.chatbot.digital.domain.Command;
import com.nxin.chatbot.digital.service.AsyncCommandService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Lazy;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import jakarta.annotation.Resource;


/**
 * 异步指令服务
 *
 * @author wenyongyuan
 * @date
 **/
@Service
@Async("asyncServiceExecutor")
@Slf4j
public class AsyncCommandServiceImpl implements AsyncCommandService {

    @Resource
    private RedisService redisService;
    @Resource
    private CommandDao commandDao;
    @Resource
    @Lazy
    private CommandCacheService commandCache;


    @Override
    public void addUseNum(Long commandId) {
        commandDao.updateUseNum(commandId, 1);
        // 随机更新指令排序
        Long increment = redisService.increment(RedisConstants.COMMAND_USE_TOTAL_NUM_INCREMENT);
        log.info("获取的指令累加数据：【{}】", increment);
        if (increment != null && increment % 10 == 1) {
            log.info("更新缓存数据,increment:【{}】", increment);
            Command command = commandDao.selectByPrimaryKey(commandId);
            if (null == command) {
                log.warn("指令：【{}】为空", commandId);
                return;
            }
            if (null == command.getUseNum()) {
                log.warn("指令：【{}】使用次数为空", commandId);
                return;
            }
            Long groupId = command.getGroupId();
            if (null == groupId) {
                log.warn("指令：【{}】的groupId为空", command);
                return;
            }
            commandCache.deleteSingleGroupCache(groupId);
        }

    }
}
