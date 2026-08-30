package com.nxin.chatbot.llm.openclaw.dao;

import com.nxin.chatbot.llm.openclaw.domain.UserOpenClawSkillDeploy;
import java.util.List;
import org.apache.ibatis.annotations.Param;
import org.springframework.stereotype.Repository;

/**
 * user_openclaw_skill_deploy 映射表访问。
 */
@Repository
public interface UserOpenClawSkillDeployDao {

    /**
     * 插入下发记录（首次 add 或尚无 id 的 failed）。
     */
    int insertSelective(UserOpenClawSkillDeploy row);

    /**
     * 按主键选择性更新（成功/失败/删除写回）。
     */
    int updateByPrimaryKeySelective(UserOpenClawSkillDeploy row);

    /**
     * 查询用户全部下发历史（含 ready / deleted / failed），供 diff 使用。
     */
    List<UserOpenClawSkillDeploy> selectByUserId(@Param("userId") Long userId);

    /**
     * 是否存在 failed 记录，用于旁路会话间隔与用户 cooldown。
     */
    boolean existsFailedByUserId(@Param("userId") Long userId);
}
