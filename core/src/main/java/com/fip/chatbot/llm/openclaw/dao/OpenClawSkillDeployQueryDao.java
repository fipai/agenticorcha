package com.nxin.chatbot.llm.openclaw.dao;

import com.nxin.chatbot.llm.openclaw.vo.OpenClawSkillDeployCandidateRow;
import java.util.List;
import org.apache.ibatis.annotations.Param;
import org.springframework.stereotype.Repository;

/**
 * OpenClaw 可下发标准技能批量查询（期望集合明细）。
 */
@Repository
public interface OpenClawSkillDeployQueryDao {

    /**
     * 按 functionId 批量查可下发技能：version_type=2、state=1、english_name 与 process_desc 非空。
     */
    List<OpenClawSkillDeployCandidateRow> selectDeployCandidatesByFunctionIds(
        @Param("functionIds") List<Long> functionIds);
}
