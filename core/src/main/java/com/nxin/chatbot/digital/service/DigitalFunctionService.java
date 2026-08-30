package com.nxin.chatbot.digital.service;

import com.alibaba.fastjson2.JSONArray;
import com.nxin.chatbot.digital.domain.function.DigitalFunction;
import com.nxin.chatbot.digital.domain.function.FunctionDetail;
import com.nxin.chatbot.digital.vo.DigitalFunctionVo;
import com.nxin.common.entity.SysResult;

import java.util.List;

/**
 * 管理：数字人 function
 */
public interface DigitalFunctionService {


    JSONArray getFunctionApiMetaDataCacheListByHumanId(Long humanId);

    List<DigitalFunctionVo> getFunctionCacheListByHumanId(Long humanId);

    List<DigitalFunctionVo> getFunctionListByHumanId(Long humanId);

    void deleteFunctionApiCache(Long humanId);


    /**
     * 管理：查询数字人已经选择的function
     *
     * @param humanId humanId
     * @return SysResult
     */
    SysResult<?> getHumanFunctionInfo(Long humanId);


    /**
     * 从 function detail 查询元数据信息
     *
     * @param idList idList
     * @return 元数据信息
     */
    List<FunctionDetail> selectDigitalFunctionDetail(List<Long> idList);


    /**
     * 删除数字人function list 和 meta 缓存
     */
    void deleteHumanFunctionCache();


    SysResult<?> addHumanFunction(DigitalFunction digitalFunction);


    SysResult<?> deleteHumanFunction(DigitalFunction digitalFunction);




}
