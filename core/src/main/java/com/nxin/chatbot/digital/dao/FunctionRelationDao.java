package com.nxin.chatbot.digital.dao;

import com.nxin.chatbot.digital.domain.function.FunctionRelation;
import org.apache.ibatis.annotations.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface FunctionRelationDao {
    int deleteByPrimaryKey(Long id);

    int insert(FunctionRelation record);

    int insertSelective(FunctionRelation record);

    FunctionRelation selectByPrimaryKey(Long id);

    int updateByPrimaryKeySelective(FunctionRelation record);

    int updateByPrimaryKey(FunctionRelation record);


    /**
     * 根据功能id和关联关系类型删除关联关系
     * @param functionId 功能id
     * @param relationType 关联关系类型
     * @return 删除的行数
     */
    int deleteByFunctionIdAndRelationType(@Param("functionId") Long functionId, @Param("relationType") Integer relationType);


    /**
     * 批量插入关联关系
     * @param list 关联关系列表
     * @return 插入的行数
     */
    int insertBatch(@Param("list") List<FunctionRelation> list);


    /**
     * 根据功能id查询关联关系
     * @param functionId 功能id
     * @return 关联关系列表
     */
    List<FunctionRelation> selectByFunctionIdAndRelationType(@Param("functionId") Long functionId, @Param("relationType") Integer relationType);


    /**
     * 根据关联关系id查询
     * @param relationId 关联关系id
     * @param relationType 关联关系类型
     * @return 关联关系列表
     */
    List<FunctionRelation> selectByRelationIdAndRelationType(@Param("relationId") Long relationId, @Param("relationType") Integer relationType);

}