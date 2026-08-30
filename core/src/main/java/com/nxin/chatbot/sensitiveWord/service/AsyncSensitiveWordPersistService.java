package com.nxin.chatbot.sensitiveWord.service;

import com.nxin.chatbot.digital.domain.SensitiveWordCheckResult;

import java.util.List;

/**
 * 审核结果异步落库（高频写入与主链路解耦）。
 */
public interface AsyncSensitiveWordPersistService {

    /**
     * 异步批量写入；单条走 insertSelective，多条走 insertBatch。
     *
     * @param records 调用方传入副本，避免异步线程与主线程共享可变对象
     */
    void asyncBatchInsertCheckResults(List<SensitiveWordCheckResult> records);
}
