package com.nxin.chatbot.digital.service;

import com.nxin.chatbot.digital.domain.arithmetic.ScriptInfo;
import com.nxin.common.entity.SysResult;

/**
 * @author 86186
 */
public interface ScriptInfoService {

    // 查询列表

    SysResult<?> queryExecuteResult(Long scriptPrimaryKeyId);


    SysResult<?> updateScript(ScriptInfo scriptInfo, Long id);

    SysResult<?> insertScript(ScriptInfo scriptInfo);

    SysResult<?>  executeScript(Long scriptPrimaryKeyId);


    /**
     * 删除脚本
     * @param scriptPrimaryKeyId
     * @return
     */
    SysResult<?> deleteScript(Long scriptPrimaryKeyId);


    /**
     * 脚本执行的回调
     * @param scriptInfo
     */
    void executeScriptCallback(ScriptInfo scriptInfo);
}
