package com.nxin.chatbot.llm.openclaw.listener;

import com.nxin.chatbot.common.redis.RedisService;
import com.nxin.chatbot.digital.dao.FunctionDetailDao;
import com.nxin.chatbot.digital.domain.function.FunctionDetail;
import com.nxin.chatbot.digital.enums.FunctionVersionTypeEnum;
import com.nxin.chatbot.digital.event.FunctionChangedEvent;
import com.nxin.chatbot.llm.openclaw.support.OpenClawSkillDeployRedisKeys;
import jakarta.annotation.Resource;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 标准技能变更时递增全局 catalog-rev，供下发旁路（突破会话间隔与用户 cooldown）。
 */
@Component
public class OpenClawSkillCatalogRevListener {

    /** 判断 version_type 是否为标准版 */
    @Resource
    private FunctionDetailDao functionDetailDao;

    /** 递增 openclaw:skill-deploy:catalog-rev */
    @Resource
    private RedisService redisService;

    /**
     * function 写库提交后：若为标准版技能则递增全局 catalog-rev。
     *
     * @param event 含 functionId；非删除场景 deletePayload 为 null
     */
    @Async("asyncServiceExecutor")
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onFunctionChanged(FunctionChangedEvent event) {
        if (event == null || event.getFunctionId() == null) {
            return;
        }
        FunctionDetail detail = functionDetailDao.selectByPrimaryKey(event.getFunctionId());
        if (detail == null || !FunctionVersionTypeEnum.isStandard(detail.getVersionType())) {
            return;
        }
        redisService.increment(OpenClawSkillDeployRedisKeys.CATALOG_REV);
    }
}
