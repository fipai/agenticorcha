package com.nxin.chatbot.sensitiveWord.service.impl;

import com.nxin.chatbot.digital.dao.SensitiveWordCheckResultDao;
import com.nxin.chatbot.digital.domain.SensitiveWordCheckResult;
import com.nxin.chatbot.sensitiveWord.service.AsyncSensitiveWordPersistService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.concurrent.Executor;

/**
 * 审核结果异步落库实现。
 */
@Slf4j
@Service
public class AsyncSensitiveWordPersistServiceImpl implements AsyncSensitiveWordPersistService {

    @Resource
    private SensitiveWordCheckResultDao sensitiveWordCheckResultDao;

    @Resource
    private Executor asyncServiceExecutor;

    @Override
    public void asyncBatchInsertCheckResults(List<SensitiveWordCheckResult> records) {
        if (records == null || records.isEmpty()) {
            return;
        }
        // 调用方已传入副本，投递到项目公共异步线程池，与主链路解耦
        asyncServiceExecutor.execute(() -> batchInsertCheckResults(records));
    }

    private void batchInsertCheckResults(List<SensitiveWordCheckResult> records) {
        try {
            if (records.size() == 1) {
                sensitiveWordCheckResultDao.insertSelective(records.getFirst());
                return;
            }
            int rows = sensitiveWordCheckResultDao.insertBatch(records);
            if (rows != records.size()) {
                log.warn("审核记录批量插入行数不一致 expected={} actual={} questionId={}",
                    records.size(), rows, records.getFirst().getQuestionId());
            }
        } catch (RuntimeException e) {
            log.error("异步批量落库审核记录失败 size={} questionId={}",
                records.size(), records.getFirst().getQuestionId(), e);
        }
    }
}
