package com.nxin.chatbot.digital.dao;

import com.nxin.chatbot.digital.domain.DigitalHumanChannel;
import com.nxin.chatbot.digital.vo.DigitalHumanChannelVo;
import com.nxin.chatbot.digital.vo.HumanChannelCountRow;
import java.util.List;
import org.apache.ibatis.annotations.Param;

public interface DigitalHumanChannelDao {

    int insertSelective(DigitalHumanChannel row);

    int softDeleteByHumanId(@Param("humanId") Long humanId, @Param("updateBy") Long updateBy);

    List<DigitalHumanChannelVo> selectVoListByHumanId(@Param("humanId") Long humanId);

    int countActiveByBotId(@Param("botId") Long botId);

    int existsActiveBinding(@Param("humanId") Long humanId, @Param("botId") Long botId);

    Long selectDefaultBotIdByHumanId(@Param("humanId") Long humanId);

    List<HumanChannelCountRow> selectChannelCountByHumanIds(@Param("humanIds") List<Long> humanIds);
}
