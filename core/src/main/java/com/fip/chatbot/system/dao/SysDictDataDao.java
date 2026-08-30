package com.nxin.chatbot.system.dao;


import com.nxin.chatbot.system.domain.SysDictData;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface SysDictDataDao {
    int deleteByPrimaryKey(Long dictCode);

    int insert(SysDictData record);

    int insertSelective(SysDictData record);

    SysDictData selectByPrimaryKey(Long dictCode);

    int updateByPrimaryKeySelective(SysDictData record);

    int updateByPrimaryKey(SysDictData record);

    List<SysDictData> selectDictDataByType(String dictType);


    /**
     * 通过typeId查询
     *
     * @param dictId
     * @param status
     * @return
     */
    List<SysDictData> selectDictDataByTypeId(@Param("dictId") Long dictId, @Param("status") Boolean status);


    /**
     * 查询总数
     *
     * @param sysDictData
     * @return
     */
    int selectTotalAmount(SysDictData sysDictData);

    /**
     * 分页查询
     *
     * @param dictData
     * @return
     */
    List<SysDictData> selectPageDictDataList(SysDictData dictData);


    /**
     * 查询所有
     *
     * @param dictData
     * @return
     */
    List<SysDictData> selectDictDataList(SysDictData dictData);


    /**
     * 单个查询
     *
     * @param sysDictData
     * @return
     */
    SysDictData selectEntity(SysDictData sysDictData);


    /**
     * 批量置为无效
     *
     * @param ids
     * @return
     */
    int invalidate(@Param("ids") Long[] ids);


    /**
     * 技能广场的所有分类
     * @1：技能 选择了业务分类+绑定了数字人
     * @2：功能 选择了业务分类+绑定了数字人
     * @return
     */
    List<SysDictData> selectSquareBusinessTypeList();




}