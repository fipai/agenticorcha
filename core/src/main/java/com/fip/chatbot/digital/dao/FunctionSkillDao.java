package com.nxin.chatbot.digital.dao;

import com.nxin.chatbot.digital.domain.function.FunctionSkill;
import com.nxin.chatbot.digital.vo.FunctionSkillsVo;
import org.apache.ibatis.annotations.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface FunctionSkillDao {
    int deleteByPrimaryKey(Long id);

    int insert(FunctionSkill record);

    int insertSelective(FunctionSkill record);

    FunctionSkill selectByPrimaryKey(Long id);

    int updateByPrimaryKeySelective(FunctionSkill record);

    int updateByPrimaryKey(FunctionSkill record);


    /**
     * 获取最大排序
     * @param functionId 功能id
     * @return 最大排序
     */
    Integer getMaxSort(Long functionId);


     /**
      * 批量更新排序(需要先判断空)
      * @param list 列表
      * @return 影响行数
      */
    int batchUpdateSort(List<FunctionSkill> list);


    /**
     * 根据功能id删除
     * @param functionId 功能id
     * @return 影响行数
     */
    int deleteByFunctionId(Long functionId);


    /**
     * 批量插入
     * @param list 列表
     * @return 影响行数
     */
    int batchInsert(List<FunctionSkill> list);



    /**
     * 根据功能id查询技能id列表
     * @param functionId 功能id
     * @return 技能id列表
     */
    List<Long> selectFunctionSkillIdList(Long functionId);

    /**
     * 批量查询功能下已绑定的技能行，按 function_id、sort 排序（等价于多次 {@link #selectFunctionSkillIdList} 的顺序语义）。
     */
    List<FunctionSkill> selectByFunctionIdsOrderBySort(@Param("functionIds") List<Long> functionIds);


    /**
     * 根据技能id查询功能id列表
     * @param skillId 技能id
     * @return 功能id列表
     */
    List<Long> selectFunctionIdListBySkillId(Long skillId);


    /**
     * 根据functionId 查询关联的技能
     * @param functionId
     * @param skillTypeList
     * @return
     */
    List<FunctionSkillsVo> selectSkillsListByFunctionId(@Param("functionId") Long functionId, @Param("skillTypeList") List<Integer> skillTypeList);


    /**
     * 根据functionId和skillId查询
     * @param functionId
     * @param skillId
     * @return
     */
    FunctionSkill selectByFunctionIdAndSkillId(@Param("functionId")Long functionId, @Param("skillId") Long skillId);
}