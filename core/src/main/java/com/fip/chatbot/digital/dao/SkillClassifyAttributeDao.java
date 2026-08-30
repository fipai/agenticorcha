package com.nxin.chatbot.digital.dao;


import com.nxin.chatbot.digital.domain.SkillClassifyAttribute;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface SkillClassifyAttributeDao {
    int deleteByPrimaryKey(Long id);

    int insert(SkillClassifyAttribute record);

    int insertSelective(SkillClassifyAttribute record);

    SkillClassifyAttribute selectByPrimaryKey(Long id);

    int updateByPrimaryKeySelective(SkillClassifyAttribute record);

    int updateByPrimaryKey(SkillClassifyAttribute record);


    /**
     * 分类属性值
     * @param detailIdList
     * @return
     */
    List<SkillClassifyAttribute> batchSelect(@Param("list") List<Long> detailIdList);


    /**
     * 分类属性值
     * @param detailId
     * @return
     */
    List<SkillClassifyAttribute> selectByDetailId(@Param("detailId") Long detailId);


    /**
     * 通过detailId删除
     * @param detailId
     * @return
     */
    int deleteByDetailId(@Param("detailId")Long detailId);


    /**
     * 批量插入
     * @param list
     * @return
     */
    int insertOfBatch(@Param("list") List<SkillClassifyAttribute> list);


    /**
     * 通过id批量删除
     * @param detilIdList
     * @return
     */
    int deleteByDetailIdList(@Param("list") List<Long> detilIdList);


    /**
     * 更新detailId
     * @param oldDetailId
     * @param newDetailId
     * @return
     */
    int updateDetailId(@Param("oldDetailId") Long oldDetailId, @Param("newDetailId") Long newDetailId);

}