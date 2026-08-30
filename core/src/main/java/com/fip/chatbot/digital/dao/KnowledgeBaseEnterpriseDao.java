package com.nxin.chatbot.digital.dao;

import com.nxin.chatbot.digital.domain.KnowledgeBaseEnterprise;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface KnowledgeBaseEnterpriseDao {

    int insertSelective(KnowledgeBaseEnterprise record);

    int insertIgnore(@Param("knowledgeId") Long knowledgeId,
                     @Param("enterpriseId") Long enterpriseId,
                     @Param("enterpriseName") String enterpriseName);

    int deleteByKnowledgeId(@Param("knowledgeId") Long knowledgeId);

    List<Long> selectEnterpriseIdsByKnowledgeId(@Param("knowledgeId") Long knowledgeId);

    List<KnowledgeBaseEnterprise> selectByKnowledgeIds(@Param("knowledgeIds") List<Long> knowledgeIds);
}
