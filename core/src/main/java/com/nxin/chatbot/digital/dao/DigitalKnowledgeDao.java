package com.nxin.chatbot.digital.dao;


import com.nxin.chatbot.digital.domain.DigitalKnowledge;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface DigitalKnowledgeDao {
    int deleteByPrimaryKey(Long id);

    int insert(DigitalKnowledge record);

    int insertSelective(DigitalKnowledge record);

    DigitalKnowledge selectByPrimaryKey(Long id);

    int updateByPrimaryKeySelective(DigitalKnowledge record);

    int updateByPrimaryKey(DigitalKnowledge record);


    /**
     * 查询数字人的知识库集合
     *
     * @param humanId
     * @param knowledgeId
     * @return
     */
    List<DigitalKnowledge> selectHumanKnowledgeList(@Param("humanId") Long humanId, @Param("knowledgeId") Long knowledgeId);


    /**
     * 将数字人知识库置为无效
     *
     * @param humanId
     * @param knowledgeId
     * @return
     */
    int deleteHumanKnowledge(@Param("humanId") Long humanId, @Param("knowledgeId") Long knowledgeId);


    /**
     * 查询知识库绑定的数字人id 列表
     *
     * @param knowledgeId
     * @return
     */
    List<Long> selectHumanIdList(@Param("knowledgeId") Long knowledgeId);


    /**
     * 根据knowledgeId删除
     *
     * @param knowledgeId
     * @return
     */
    int deleteByKnowledgeId(@Param("knowledgeId") Long knowledgeId);


    /**
     * 通过knowledgeId查询关联的数字人名称
     *
     * @param knowledgeId
     * @return
     */
    String selectHumanNameStr(@Param("knowledgeId") Long knowledgeId);

}