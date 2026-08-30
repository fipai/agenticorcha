package com.nxin.chatbot.digital.dao;

import com.nxin.chatbot.digital.domain.function.SkillSubscribeStat;
import java.util.Collection;
import java.util.List;
import org.apache.ibatis.annotations.Param;

/**
 * 技能订阅数汇总 skill_subscribe_stat。
 */
public interface SkillSubscribeStatDao {

    SkillSubscribeStat selectBySkillId(@Param("skillId") Long skillId);

    List<SkillSubscribeStat> selectBySkillIds(@Param("skillIds") Collection<Long> skillIds);

    int insertSelective(SkillSubscribeStat row);

    int incrementCounts(@Param("skillId") Long skillId, @Param("userDedupDelta") int userDedupDelta,
        @Param("rowDelta") int rowDelta);
}
