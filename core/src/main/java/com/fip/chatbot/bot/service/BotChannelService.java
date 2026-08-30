package com.nxin.chatbot.bot.service;

import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.common.entity.SysResult;

import java.util.List;

public interface BotChannelService {
    /**
     * 1、管理：列表查询接口
     *
     * @param botChannel 模型通道参数
     * @return 模型通道列表
     */
    SysResult<?> getBotChannelList(BotChannel botChannel);

    /**
     * 2、管理：新增接口
     *
     * @param botChannel 模型通道参数
     * @return 模型通道
     */
    SysResult<?> addBotChannel(BotChannel botChannel);

    /**
     * 3、管理：编辑接口
     *
     * @param botChannel 模型通道参数
     * @return 模型通道
     */
    SysResult<?> updateBotChannel(BotChannel botChannel);

    /**
     * 4、管理：删除接口
     *
     * @param ids 模型通道id 列表
     * @return 模型通道
     */
    SysResult<?> deleteBotChannel(List<Long> ids, Long boId, String userName);

    /**
     * 5、管理 详情
     *
     * @param id id
     * @return 详情
     */
    BotChannel getBotChannelCache(Long id);

    /**
     * 6、管理：列表查询接口 -不分页 简单返回
     *
     * @param botChannel 模型通道参数
     * @return 模型通道列表
     */
    SysResult<?> getBotChannelSampleList(BotChannel botChannel);
    /**
     * 7、管理：获取默认通道列表
     */
    List<BotChannel> getDefaultBotChannelList(BotChannel botChannel);

    /**
     * 仅更新通道备注
     */
    SysResult<?> updateBotChannelRemark(BotChannel botChannel);
}
