package com.nxin.chatbot.digital.dao;


import com.nxin.chatbot.digital.domain.KnowledgeBase;
import com.nxin.chatbot.digital.vo.KnowledgeBaseVo;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface KnowledgeBaseDao {
    int deleteByPrimaryKey(Long knowledgeId);

    int insert(KnowledgeBase record);

    int insertSelective(KnowledgeBase record);

    KnowledgeBase selectByPrimaryKey(Long knowledgeId);

    int updateByPrimaryKeySelective(KnowledgeBase record);

    int updateByPrimaryKey(KnowledgeBase record);

    int selectTotalAmount(KnowledgeBase knowledgeBase);

    /**
     * 分页查询
     *
     * @param knowledgeBase
     * @return
     */
    List<KnowledgeBaseVo> selectPageList(KnowledgeBase knowledgeBase);


    /**
     * 查询数字人绑定的知识库列表
     *
     * @param humanId
     * @return
     */
    List<String> selectHumanBaseNameList(@Param("humanId") long humanId);


    /**
     * 查询数字人绑定的知识库列表
     *
     * @param humanId
     * @return
     */
    List<KnowledgeBase> selectHumanBaseList(@Param("humanId") long humanId);


    /**
     * 置为无效
     *
     * @param knowledgeId
     * @return
     */
    int invalidKnowledgeBase(@Param("knowledgeId") Long knowledgeId);


    /**
     * 通过名称查询
     *
     * @param knowledgeName
     * @return
     */
    KnowledgeBase selectByName(@Param("knowledgeName") String knowledgeName, @Param("status") boolean status);

    KnowledgeBase selectByBusinessId(@Param("businessId") String businessId,
                                     @Param("baseType") Integer baseType,
                                     @Param("status") Boolean status);

    List<KnowledgeBase> selectByBusinessIds(@Param("businessIds") List<String> businessIds,
                                            @Param("baseType") Integer baseType,
                                            @Param("status") Boolean status);

    /**
     * 已登记 ZSK 知识库的 business_id 列表
     */
    List<String> selectZskImportedBusinessIds(@Param("baseType") Integer baseType,
                                              @Param("status") Boolean status);

    /**
     * 按 business_id 或 knowledge_name 批量查询有效知识库（含企业归属）
     */
    List<KnowledgeBase> selectActiveByBusinessIds(@Param("businessIds") List<String> businessIds);
}