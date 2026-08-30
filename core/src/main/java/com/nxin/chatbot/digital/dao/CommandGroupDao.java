package com.nxin.chatbot.digital.dao;

import com.nxin.chatbot.digital.domain.CommandGroup;
import org.apache.ibatis.annotations.MapKey;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

public interface CommandGroupDao {
    int deleteByPrimaryKey(Long groupId);

    int insert(CommandGroup record);

    int insertSelective(CommandGroup record);

    CommandGroup selectByPrimaryKey(Long groupId);

    int updateByPrimaryKeySelective(CommandGroup record);

    int updateByPrimaryKey(CommandGroup record);


    /**
     * 通过名称查询分类
     *
     * @param name
     * @return
     */
    CommandGroup selectByName(@Param("name") String name);


    /**
     * 查询列表
     *
     * @param record
     * @return
     */
    List<CommandGroup> selectList(CommandGroup record);


    /**
     * 删除
     *
     * @param groupId
     * @return
     */
    int invalid(@Param("groupId") Long groupId);


    /**
     * 通过groupIdList查询
     * @param list
     * @return
     */
    @MapKey("groupId")
    Map<Long, CommandGroup> selectByGroupIdList(@Param("list") List<Long> list);
}