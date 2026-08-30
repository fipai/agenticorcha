package com.nxin.chatbot.llm.dao;

import com.nxin.chatbot.llm.kimi.tools.ChatCompletionMessage;
import com.nxin.chatbot.llm.domain.ChatHistory;
import org.apache.ibatis.annotations.Param;

import java.util.Date;
import java.util.List;

public interface ChatHistoryDao {
    int deleteByPrimaryKey(Long id);

    int insert(ChatHistory record);

    int insertSelective(ChatHistory record);

    ChatHistory selectByPrimaryKey(Long id);

    int updateByPrimaryKeySelective(ChatHistory record);

    int updateByPrimaryKey(ChatHistory record);

    /**
     * 获取大模型聊天记录
     * @param messageRound 对话轮次
     * @param time 时间规则
     * @param size 数量规则
     * @return
     */
    List<ChatHistory> getChatHistoryByMessageRound(@Param("messageRound") String messageRound, @Param("time") Date time, @Param("size") Integer size);

    List<ChatCompletionMessage> getChatHistoryByMessageRoundAndRoleType(@Param("messageRound") String messageRound, @Param("roleType") Byte roleType, @Param("time") Date time, @Param("size") Integer size);
}