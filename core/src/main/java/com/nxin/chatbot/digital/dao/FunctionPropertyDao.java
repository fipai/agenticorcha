package com.nxin.chatbot.digital.dao;

import com.nxin.chatbot.digital.domain.function.FunctionProperty;
import com.nxin.chatbot.digital.vo.SkillMdDescriptionBackfillCandidateVo;
import org.apache.ibatis.annotations.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface FunctionPropertyDao {
    int deleteByPrimaryKey(Long id);

    int insert(FunctionProperty record);

    int insertSelective(FunctionProperty record);

    FunctionProperty selectByPrimaryKey(Long id);

    int updateByPrimaryKeySelective(FunctionProperty record);

    int updateByPrimaryKey(FunctionProperty record);

    FunctionProperty selectByFunctionId(Long functionId);

    /**
     * 按功能 id 批量查询属性（用于批量组装 meta，避免 N 次单条查询）。
     */
    List<FunctionProperty> selectByFunctionIds(@Param("functionIds") List<Long> functionIds);

    int deleteByFunctionId(Long functionId);

    /**
     * 回填 skill_md_description 候选：version_type=2 且 process_desc 非空。
     */
    List<SkillMdDescriptionBackfillCandidateVo> selectSkillMdDescriptionBackfillCandidates(
        @Param("functionId") Long functionId,
        @Param("code") String code,
        @Param("force") boolean force);

}
