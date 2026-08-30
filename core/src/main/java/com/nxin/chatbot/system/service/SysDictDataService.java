package com.nxin.chatbot.system.service;

import com.nxin.chatbot.system.domain.SysDictData;
import com.nxin.common.entity.SysResult;

import java.util.List;

public interface SysDictDataService {


    /**
     * 查询分页数据
     *
     * @param dictData 查询条件
     * @return 字典数据
     */
    SysResult<?> selectPageDictDataList(SysDictData dictData);


    /**
     * 导出查询
     *
     * @param dictData 查询条件
     * @return 字典数据
     */
    List<SysDictData> selectExportDictDataList(SysDictData dictData);


    /**
     * 通过id查询详情
     *
     * @param code 字典编码
     * @return 字典数据
     */
    SysDictData selectDictDataByCode(Long code);

    /**
     * 更新
     *
     * @param sysDictData 字典数据
     * @return 更新结果
     */
    SysResult<?> updateDictData(SysDictData sysDictData);

    /**
     * 插入
     *
     * @param sysDictData 字典数据
     * @return 插入结果
     */
    SysResult<?> insertDictData(SysDictData sysDictData);


    /**
     * 删除
     *
     * @param codes 字典编码
     * @return 删除结果
     */
    SysResult<?> deleteDictDataByCodes(Long[] codes);
}
