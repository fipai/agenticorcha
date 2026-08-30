package com.nxin.chatbot.llm.service.impl;

import com.alibaba.fastjson2.JSONArray;
import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.llm.kimi.tools.ChatCompletionMessage;
import com.nxin.chatbot.llm.dao.ChatHistoryDao;
import com.nxin.chatbot.llm.domain.ChatHistory;
import com.nxin.chatbot.llm.service.ChatHistoryService;
import com.nxin.common.utils.DateUtils;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import jakarta.annotation.Resource;
import java.util.Date;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * 大模型聊天记录服务
 *
 * @author slj
 * @date 2023/09/14 10:02
 **/
@Service
@Slf4j
public class ChatHistoryServiceImpl implements ChatHistoryService {

    @Resource
    private ChatHistoryDao chatHistoryDao;
    @Resource
    private RedisCache redisCache;

    /**
     * 1、增加聊天记录
     *
     * @param chatHistory 记录
     */
    @Async("asyncServiceExecutor")
    @Override
    public void addChatHistory(ChatHistory chatHistory) {
        int num = chatHistoryDao.insertSelective(chatHistory);
        LoggerFactory.getLogger("BusinessLog").info("【模型聊天记录】新增记录：{},变更数量：{}", chatHistory.getMessageRound(), num);
    }

    /**
     * 2、获取分析通道模型聊天记录
     *
     * @param messageRound 轮次
     * @return 聊天记录
     */
    @Override
    public JSONArray getAnalysisChatHistoryByMessageRound(String messageRound) {
        ChatHistory chatHistory = redisCache.getCacheObject(RedisConstants.getAnalysisRoundKey(messageRound));
        if (null == chatHistory) {
            //时间规则 1个小时前
            Date time = DateUtils.addHours(new Date(), -1);
            //数量规则 1个问答历史
            int size = 1;
            List<ChatHistory> list = chatHistoryDao.getChatHistoryByMessageRound(messageRound, time, size);
            if (null != list && !list.isEmpty()) {
                redisCache.setCacheObject(RedisConstants.getAnalysisRoundKey(messageRound), list.getFirst(),1L, TimeUnit.HOURS);
            }
        }
        JSONArray res = new JSONArray();
        if (null != chatHistory) {
            res.addAll(JSONArray.parseArray(chatHistory.getContent()));
        }
        return res;
    }

    /**
     * 聊天记录 2024-06-14
     * @param messageRound 轮次
     * @param roleType 通道类型
     * @return 聊天记录
     */
    @Override
    public List<ChatCompletionMessage> getChatHistoryByMessageRoundAndRoleType(String messageRound, Byte roleType) {
        //时间规则 2个小时前
        Date time = DateUtils.addMinutes(new Date(), -5);
        //数量规则 1个问答历史
        int size = 10;
        return chatHistoryDao.getChatHistoryByMessageRoundAndRoleType(messageRound, roleType, time, size);

    }
}
