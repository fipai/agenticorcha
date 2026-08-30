package com.nxin.chatbot.digital.listener;

import com.nxin.chatbot.digital.event.FunctionChangedEvent;
import com.nxin.chatbot.digital.service.function.SkillSyncService;
import jakarta.annotation.Resource;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * function 变更后触发第三方技能增量同步。
 */
@Component
public class FunctionSkillSyncListener {

    @Resource
    private SkillSyncService skillSyncService;

    /**
     * 事务提交后异步执行整批增量同步；无事务时 fallbackExecution 仍会触发。
     */
    @Async("asyncServiceExecutor")
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onFunctionChanged(FunctionChangedEvent event) {
        skillSyncService.runIncrementalSync(event.getDeletePayload());
    }
}
