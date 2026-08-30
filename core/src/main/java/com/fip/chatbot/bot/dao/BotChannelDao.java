package com.nxin.chatbot.bot.dao;

import com.nxin.chatbot.bot.domain.BotChannel;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface BotChannelDao {
    int deleteByPrimaryKey(Long botId);

    int insert(BotChannel record);

    int insertSelective(BotChannel record);

    BotChannel selectByPrimaryKey(Long botId);

    int updateByPrimaryKeySelective(BotChannel record);

    int updateByPrimaryKey(BotChannel record);

    int getBotChannelListCountTotal(BotChannel botChannel);

    List<BotChannel> getBotChannelList(BotChannel botChannel);

    int deleteByIds(@Param("ids") List<Long> ids, @Param("boId") Long boId, @Param("userName") String userName);

    /**
     * 获取设置默认的通道 id 集合
     * @return
     */
    List<Long> getDefaultBotChannel();

    List<BotChannel> getBotChannelSampleList(BotChannel botChannel);

    /**
     * 获取默认的通道列表
     */
    List<BotChannel> getDefaultBotChannelList();
}