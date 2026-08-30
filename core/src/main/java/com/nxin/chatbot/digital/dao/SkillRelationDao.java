package com.nxin.chatbot.digital.dao;

import com.nxin.chatbot.digital.domain.SkillRelation;
import org.apache.ibatis.annotations.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface SkillRelationDao {
    int deleteByPrimaryKey(Long id);

    int insert(SkillRelation record);

    int insertSelective(SkillRelation record);

    SkillRelation selectByPrimaryKey(Long id);

    int updateByPrimaryKeySelective(SkillRelation record);

    int updateByPrimaryKey(SkillRelation record);


    /**
     * 根据技能id和关联关系类型删除关联关系
     * @param skillId 技能id
     * @param relationType 关联关系类型
     * @return 删除的行数
     */
    int deleteBySkillIdAndRelationType(@Param("skillId") Long skillId, @Param("relationType") Integer relationType);


    /**
     * 批量插入关联关系
     * @param list 关联关系列表
     * @return 插入的行数
     */
    int insertBatch(@Param("list") List<SkillRelation> list);


    /**
     * 根据技能id查询关联关系
     * @param skillId 技能id
     * @param relationType 关联关系类型
     * @return 关联关系列表
     */
    List<SkillRelation> selectBySkillIdAndRelationType(@Param("skillId") Long skillId, @Param("relationType") Integer relationType);


    /**
     * 根据关联关系id查询
     * @param relationId 关联关系id
     * @param relationType 关联关系类型
     * @return 关联关系列表
     */
    List<SkillRelation> selectByRelationIdAndRelationType(@Param("relationId") Long relationId, @Param("relationType") Integer relationType);

}