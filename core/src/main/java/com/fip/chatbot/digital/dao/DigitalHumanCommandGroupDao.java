package com.nxin.chatbot.digital.dao;

import com.nxin.chatbot.digital.domain.CommandGroup;
import com.nxin.chatbot.digital.domain.DigitalHumanCommandGroup;
import com.nxin.chatbot.digital.domain.DigitalHumanCommandGroupKey;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface DigitalHumanCommandGroupDao {
    int deleteByPrimaryKey(DigitalHumanCommandGroupKey key);

    int deleteById(@Param("id") Long id);

    int insert(DigitalHumanCommandGroup record);

    int insertSelective(DigitalHumanCommandGroup record);

    DigitalHumanCommandGroup selectByPrimaryKey(DigitalHumanCommandGroupKey key);

    int updateByPrimaryKeySelective(DigitalHumanCommandGroup record);

    int updateByPrimaryKey(DigitalHumanCommandGroup record);

    List<DigitalHumanCommandGroup> selectCommandGroupListByDigitalHumanId(@Param("id") Long id);


    List<DigitalHumanCommandGroup> selectCommandGroupListByHumanCode(@Param("humanCode") String humanCode, @Param("commandType")Integer commandType);

    /**
     * 批量插入常用指令
     * @param id
     * @param groupList
     * @param boId
     * @return
     */
    int insertCommonCommandOfBatch(@Param("id") Long id, @Param("groupList") List<CommandGroup> groupList, @Param("boId") Long boId);


    /**
     * 通过groupId查询
     * @param groupId
     * @return
     */
    int selectCommandGroupCountByGroupId(@Param("groupId") Long groupId);

    /**
     * 通过groupId查询
     * @param groupId
     * @return
     */
    List<Long> selectHumanIdListByGroupId(@Param("groupId") Long groupId);


    /**
     * 根据属性分类查询
     * @param humanCode
     * @param propertyType
     * @return
     */
    List<DigitalHumanCommandGroup> selectHumanCommandGroupByPropertyType(@Param("humanCode") String humanCode, @Param("propertyType") Integer propertyType);
}