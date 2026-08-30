package com.nxin.chatbot.system.dao;


import com.nxin.chatbot.system.domain.SysDictType;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface SysDictTypeDao {
    int deleteByPrimaryKey(Long dictId);

    int insert(SysDictType record);

    int insertSelective(SysDictType record);

    SysDictType selectByPrimaryKey(Long dictId);

    int updateByPrimaryKeySelective(SysDictType record);

    int updateByPrimaryKey(SysDictType record);

    /**
     * 查询字典type集合
     * @param record
     * @return
     */
    List<SysDictType> selectPageDictTypeList(SysDictType record);


    /**
     * 查询字典type 数量
     * @param record
     * @return
     */
    int selectDictTypeAmount(SysDictType record);


    /**
     * 查询所有类型
     * @return
     */
    List<SysDictType> selectDictTypeAll();

    /**
     * 单个查询
     * @param sysDictType
     * @return
     */
    SysDictType selectEntity(SysDictType sysDictType);

    /**
     * 多个查询
     * @param sysDictType
     * @return
     */
    List<SysDictType> selectList(SysDictType sysDictType);


    /**
     * 批量置为无效
     * @param ids
     * @return
     */
    int invalidate(@Param("ids") Long[] ids);




}