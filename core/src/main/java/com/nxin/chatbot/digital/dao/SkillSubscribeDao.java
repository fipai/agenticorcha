package com.nxin.chatbot.digital.dao;

import com.nxin.chatbot.digital.domain.function.SkillSubscribe;
import java.util.Collection;
import java.util.List;
import org.apache.ibatis.annotations.Param;

/**
 * 技能订阅明细 skill_subscribe。
 */
public interface SkillSubscribeDao {

    SkillSubscribe selectByUniqueKey(@Param("skillId") Long skillId, @Param("userId") Long userId,
        @Param("enterpriseId") Long enterpriseId, @Param("groupId") Long groupId);

    int insertSelective(SkillSubscribe row);

    int updateByPrimaryKeySelective(SkillSubscribe row);

    int countActiveBySkillIdAndUserId(@Param("skillId") Long skillId, @Param("userId") Long userId);

    boolean existsActiveAllContext(@Param("skillId") Long skillId, @Param("userId") Long userId,
        @Param("enterpriseId") Long enterpriseId, @Param("groupId") Long groupId);

    boolean existsActiveUserOnly(@Param("skillId") Long skillId, @Param("userId") Long userId);

    List<Long> selectActiveSkillIdsAllContext(@Param("userId") Long userId,
        @Param("enterpriseId") Long enterpriseId, @Param("groupId") Long groupId,
        @Param("skillIds") Collection<Long> skillIds);

    List<Long> selectActiveSkillIdsUserOnly(@Param("userId") Long userId,
        @Param("skillIds") Collection<Long> skillIds);

    /**
     * 用户在企业/集团上下文中全部有效订阅 skill_id（无候选过滤，供缓存后内存 intersect）。
     */
    List<Long> selectAllActiveSkillIdsAllContext(@Param("userId") Long userId,
        @Param("enterpriseId") Long enterpriseId, @Param("groupId") Long groupId);

    /**
     * 用户全部有效订阅 skill_id（仅 userId，无候选过滤）。
     */
    List<Long> selectAllActiveSkillIdsUserOnly(@Param("userId") Long userId);

    /**
     * 当前用户在企业/集团上下文中是否存在任意有效订阅（{@code status=1}）。
     */
    boolean existsAnyActiveAllContext(@Param("userId") Long userId, @Param("enterpriseId") Long enterpriseId,
        @Param("groupId") Long groupId);

    /**
     * 当前用户是否存在任意有效订阅（仅按 userId）。
     */
    boolean existsAnyActiveUserOnly(@Param("userId") Long userId);
}
