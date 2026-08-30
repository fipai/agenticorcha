package com.nxin.chatbot.digital.service;

import com.nxin.chatbot.digital.domain.FdrnAlgorithm;
import com.nxin.chatbot.digital.domain.FdrnAlgorithmQuery;
import com.nxin.chatbot.digital.domain.FdrnAlgorithmResult;
import com.nxin.common.entity.SysResult;

/**
 * @author 86186
 */
public interface FdrnAlgorithmService {

    // 查询列表
    SysResult<?> queryList(FdrnAlgorithmQuery query);

    SysResult<?> queryDetail(Long id);

    SysResult<?> queryExecuteResult(Long id);

    SysResult<?> updateScript(FdrnAlgorithm fdrnAlgorithm);

    SysResult<?> execute(FdrnAlgorithm fdrnAlgorithm);

    void writeResult(FdrnAlgorithmResult fdrnAlgorithmResult);
}
