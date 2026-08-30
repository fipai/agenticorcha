package com.nxin.chatbot.digital.dao;


import com.nxin.chatbot.digital.domain.SkillDetailDTO;
import com.nxin.chatbot.digital.domain.SkillDetail;
import com.nxin.chatbot.digital.domain.SkillDetailParam;
import org.apache.ibatis.annotations.MapKey;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

public interface SkillDetailDao {
    int deleteByPrimaryKey(Long id);

    int insert(SkillDetail record);

    int insertSelective(SkillDetail record);

    SkillDetail selectByPrimaryKey(Long id);

    /**
     * 按工具唯一编码查询技能详情。
     *
     * @param code 工具编码
     * @return 技能详情
     */
    SkillDetail selectByCode(@Param("code") String code);

    int updateByPrimaryKeySelective(SkillDetail record);

    int updateByPrimaryKey(SkillDetail record);

    /**
     * 查询总数
     *
     * @param skillDetailParam
     * @return
     */
    int selectTotalAmount(SkillDetailParam skillDetailParam);

    /**
     * 分页查询
     *
     * @param skillDetailParam
     * @return
     */
    List<SkillDetailDTO> selectPageList(SkillDetailParam skillDetailParam);



    /**
     * 通过type删除
     * @param type
     * @return
     */
    int deleteByType(@Param("type") int type);


   /**
     * 查询metabase类型的skill
     * @return
     */
    List<SkillDetail> selectMetabaseSkillDetail();


    /**
     * 通过list查询
     * @param list
     * @return
     */
    List<SkillDetailDTO> selectBatchOfId(@Param("list") List<Long> list);


    /**
     * 查询最大排序
     * @return
     */
    Integer selectMaxSort(@Param("typeList") List<Integer> typeList);


    /**
     * 更改状态
     * @param id
     * @param status
     * @return
     */
    int updateStatus(@Param("id") Long id, @Param("status") boolean status);


    /**
     * 通过名称批量查询
     * @param list
     * @return
     */
    @MapKey("name")
    Map<String, SkillDetail> selectByNameList(@Param("list")List<String> list);


    /**
     * 通过名称查询
     * @param name
     * @return
     */
   SkillDetail selectByName(@Param("name")String name);



    /**
     * 通过metabaseId查询
     *
     * @param list
     * @return
     */
    List<SkillDetail> selectByMetabaseIdList(@Param("list") List<String> list, @Param("excludeType") Integer excludeType);



    /**
     * 通过strategyId删除
     * @param strategyId
     * @return
     */
    int deleteByStrategyId(String strategyId);





}