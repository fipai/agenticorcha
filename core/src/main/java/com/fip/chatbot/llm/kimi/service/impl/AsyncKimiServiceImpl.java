package com.nxin.chatbot.llm.kimi.service.impl;

import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.llm.kimi.dao.DigitalHumanKimiFileDao;
import com.nxin.chatbot.llm.kimi.domain.DigitalHumanKimiFile;
import com.nxin.chatbot.llm.kimi.service.AsyncKimiService;
import com.nxin.chatbot.llm.kimi.tools.*;
import com.nxin.chatbot.llm.kimi.tools.KimiClient;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

/**
 * kimi  moonshot 模型通道服务
 */
@Slf4j
@Service
public class AsyncKimiServiceImpl implements AsyncKimiService {
    @Resource
    private RedisCache redisCache;
    @Resource
    private DigitalHumanKimiFileDao digitalHumanKimiFileDao;

    /**
     * kimi 删除数字人绑定的kimi文件
     *
     * @param digitalHuman 数字人
     */
    @Override
    @Async("asyncServiceExecutor")
    public void deleteHumanKimiFile(DigitalHuman digitalHuman) {
        DigitalHumanKimiFile exist = digitalHumanKimiFileDao.selectByPrimaryKey(digitalHuman.getCode());
        if (null != exist) {
            //先删除业务库
            digitalHumanKimiFileDao.deleteByPrimaryKey(exist.getCode());
            if (null != exist.getId()) {
                redisCache.deleteObject(RedisConstants.getKimiFileContentKey(exist.getId()));
                //再删除kimi 及 缓存
                KimiClient client = new KimiClient(digitalHuman.getAppKey());
                client.deleteFile(exist.getId());
            }
        }
    }

}
