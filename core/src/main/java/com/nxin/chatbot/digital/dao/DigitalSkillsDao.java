package com.nxin.chatbot.digital.dao;


import com.nxin.chatbot.digital.domain.DigitalSkills;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface DigitalSkillsDao {
    int deleteByPrimaryKey(Long id);

    int insert(DigitalSkills record);

    int insertSelective(DigitalSkills record);

    DigitalSkills selectByPrimaryKey(Long id);

    int updateByPrimaryKeySelective(DigitalSkills record);

    int updateByPrimaryKey(DigitalSkills record);

    /**
     * 获取数字人绑定数据中台api
     * @param humanId 数字人id
     * @return 接口集合
     */
    List<DigitalSkills> getSkillsListByHumanId(@Param("humanId") Long humanId, @Param("skillTypeList") List<Integer> skillTypeList);


    /**
     * 通过humanId删除
     * @param id
     * @return
     */
    int deleteByHumanId(Long id);

    /**
     * 通过id批量删除
     * @param list
     * @return
     */
    int deleteByIdList(@Param("list") List<Long> list);


    /**
     * 批量插入
     * @param list
     * @return
     */
    int selectiveBatchInsert(@Param("list") List<DigitalSkills> list);

    /**
     * 通过human和strategy 查询
     * @param humanId
     * @param detailId
     * @return
     */
    DigitalSkills selectByHumanIdAndDetailId(@Param("humanId") Long humanId, @Param("detailId") Long detailId);

    /**
     * 根据detail 查询关联的技能
     * @param detailId
     * @return
     */
    List<DigitalSkills> selectByDetailId(@Param("detailId") Long detailId);


    /**
     *  根据查询所有
     * @return
     */
    List<DigitalSkills> selectMetabaseSkill();



    /**
     * 根据detailIdList 查询关联的技能
     * @param detailIdList
     * @return
     */
    List<DigitalSkills> selectByDetailIdList(@Param("detailIdList") List<Long> detailIdList);


}