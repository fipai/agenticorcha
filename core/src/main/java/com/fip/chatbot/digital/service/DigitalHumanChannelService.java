package com.nxin.chatbot.digital.service;

import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.domain.param.DigitalHumanChannelSaveParam;
import com.nxin.chatbot.digital.vo.DigitalHumanChannelVo;
import com.nxin.common.entity.SysResult;
import java.util.List;

public interface DigitalHumanChannelService {

    List<DigitalHumanChannelVo> listByHumanId(Long humanId);

    List<DigitalHumanChannelVo> listPortalByHumanId(Long humanId);

    SysResult<?> saveChannels(Long humanId, DigitalHumanChannelSaveParam param, Long operatorBoId);

    boolean isBound(Long humanId, Long botId);

    Long resolveDefaultBotId(Long humanId, Long fallbackBotId);

    void deleteChannelCache(Long humanId);

    int countActiveByBotId(Long botId);

    /**
     * 将数字人-通道绑定上的模型/AppKey/场景覆盖应用到运行时对象。
     */
    void applyRouteConfig(Long humanId, Long botId, DigitalHuman human, BotChannel botChannel);
}
