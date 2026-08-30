package com.nxin.chatbot.system.service;

import com.nxin.chatbot.system.domain.SysDictData;
import com.nxin.chatbot.system.domain.SysDictType;
import com.nxin.chatbot.system.vo.DictTypeParams;
import com.nxin.common.entity.SysResult;


import java.util.List;

public interface SysDictTypeService {


    List<SysDictData> selectDictDataByType(String dictType);

    SysResult<?> getDictDataByDictTypeList(DictTypeParams dictType);

    void clearCache();

    /**
     * 查询type集合
     *
     * @param dictType
     * @return
     */
    SysResult<?> selectPageDictTypeList(SysDictType dictType);


    /**
     * 通过id查询详情
     *
     * @param id
     * @return
     */
    SysDictType selectDictTypeById(Long id);


    /**
     * 查询所有类型
     *
     * @return
     */
    List<SysDictType> selectDictTypeAll();


    /**
     * 单个查询
     *
     * @param sysDictType
     * @return
     */
    SysDictType selectEntity(SysDictType sysDictType);

    /**
     * 插入
     *
     * @param sysDictType
     * @return
     */
    SysResult<?> insertDictType(SysDictType sysDictType);

    /**
     * 更新
     *
     * @param sysDictType
     * @return
     */
    SysResult<?> updateDictType(SysDictType sysDictType);


    /**
     * 批量查询
     *
     * @param ids
     * @return
     */
    SysResult<?> deleteDictTypeByIds(Long[] ids);


    /**
     * 导出
     *
     * @param sysDictType
     * @return
     */
    List<SysDictType> selectExportDictDataList(SysDictType sysDictType);


    /**
     * 根据类型清除类型信息
     * @param typeId
     */
    void clearCacheWithTypeChange(Long typeId);


    /**
     * 根据类型清除 字典数据 集合
     * @param dictType
     */
    void clearDataCacheWithTypeChange(String dictType);
}
