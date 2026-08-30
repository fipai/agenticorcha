package com.fip.chatbot.digital.service;

import com.fip.chatbot.bot.domain.BotChannel;
import com.fip.chatbot.digital.domain.DigitalHuman;
import com.fip.chatbot.digital.domain.param.DigitalHumanChannelSaveParam;
import com.fip.chatbot.digital.vo.DigitalHumanChannelVo;
import com.fip.common.entity.SysResult;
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
