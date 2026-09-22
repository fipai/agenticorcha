package com.fip.chatbot.digital.service.impl;

import com.alibaba.fastjson2.JSONObject;
import com.fip.chatbot.common.constants.RedisConstants;
import com.fip.chatbot.common.redis.RedisService;
import com.fip.chatbot.digital.controller.DigitalHumanSkillsManageController;
import com.fip.chatbot.digital.dao.DigitalHumanDataDao;
import com.fip.chatbot.digital.domain.DigitalHuman;
import com.fip.chatbot.digital.domain.DigitalHumanData;
import com.fip.chatbot.digital.service.AsyncDigitalHumanService;
import com.fip.chatbot.llm.domain.LLMCallback;
import com.fip.chatbot.rasa.vo.WebhookVo;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Lazy;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import jakarta.annotation.Resource;

import java.util.concurrent.TimeUnit;

/**
 * 异步数字人服务
 *
 * @author slj
 * @date 2023/08/31 15:07
 **/
@Service
public class AsyncDigitalHumanServiceImpl implements AsyncDigitalHumanService {


    private static final Logger logger = LoggerFactory.getLogger(DigitalHumanSkillsManageController.class);

    @Resource
    private DigitalHumanDataDao digitalHumanDataDao;

    @Resource
    @Lazy
    private RedisService redisService;

    /**
     * 1、增加聊天计数
     * @param digitalHumanData 参数
     */
    @Async("asyncServiceExecutor")
    @Override
    public void addChatNumByHumanId(DigitalHumanData digitalHumanData) {
        digitalHumanDataDao.insertOrUpdateChatNum(digitalHumanData);
    }

    @Async("asyncServiceExecutor")
    @Override
    public void cacheUserChatDigitalHuman(WebhookVo webhookVo, DigitalHuman digitalHuman) {
        if (null == webhookVo || null == digitalHuman) {
            return;
        }
        try {
            String boId = webhookVo.getBoId();
            if (StringUtils.isBlank(boId)) {
                return;
            }
            redisService.set(RedisConstants.BO_ID_DIGITAL_HUMAN + boId, JSONObject.toJSONString(digitalHuman), 1L, TimeUnit.HOURS);
        } catch (RuntimeException e) {
            logger.error("cacheUserChatDigitalHuman() error msg:【{}】", e.getMessage());
        }
    }
}
