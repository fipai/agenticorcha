package com.nxin.chatbot.digital.dao;

import com.nxin.chatbot.digital.domain.function.FunctionSkillSyncMapping;
import org.apache.ibatis.annotations.Param;
import org.springframework.stereotype.Repository;

/**
 * 技能同步第三方映射表 function_skill_sync_mapping
 */
@Repository
public interface FunctionSkillSyncMappingDao {

    /**
     * 按来源系统 + 功能 code 查询映射行。
     */
    FunctionSkillSyncMapping selectBySourceSystemAndCode(@Param("sourceSystem") String sourceSystem,
        @Param("functionCode") String functionCode);

    /**
     * 选择性插入映射行。
     */
    int insertSelective(FunctionSkillSyncMapping row);

    /**
     * 按主键选择性更新映射行。
     */
    int updateByPrimaryKeySelective(FunctionSkillSyncMapping row);
}
