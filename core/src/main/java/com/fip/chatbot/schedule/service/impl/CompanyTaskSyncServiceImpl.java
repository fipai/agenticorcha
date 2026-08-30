package com.nxin.chatbot.schedule.service.impl;

import com.nxin.chatbot.schedule.config.ScheduleConstants;
import com.nxin.chatbot.schedule.dao.ScheduleOutboxDao;
import com.nxin.chatbot.schedule.domain.ScheduleCompanySyncOutbox;
import com.nxin.chatbot.schedule.domain.ScheduleTaskInstance;
import com.nxin.chatbot.schedule.service.CompanyTaskSyncService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 公司工作任务状态同步的 <b>Outbox 入队</b>（方案 §2.1 E、§4.2.4、§12.7）。  
 * 执行热路径不直连对端 HTTP；对端重试/顺序控制与幂等见方案相关章节。  
 * 当前 {@code statusSeq} 在内存中递增，与实例表 {@code company_status_seq} 的强一致需后续用 DB 或单实例行 CAS 统一。
 */
@Slf4j
@Service
public class CompanyTaskSyncServiceImpl implements CompanyTaskSyncService {

    @Resource
    private ScheduleOutboxDao scheduleOutboxDao;

    @Override
    public void enqueueAfterInit(ScheduleTaskInstance instance) {
        insert(ScheduleConstants.OP_CREATE, "ti-" + instance.getId() + "-C", null, instance);
    }

    @Override
    public void enqueueInProgress(ScheduleTaskInstance instance) {
        long seq = instance.getCompanyStatusSeq() == null ? 1L : instance.getCompanyStatusSeq() + 1;
        insert(ScheduleConstants.OP_IN_PROGRESS, "ti-" + instance.getId() + "-P", seq, instance);
    }

    @Override
    public void enqueueTerminal(ScheduleTaskInstance instance, String terminalCode) {
        long seq = instance.getCompanyStatusSeq() == null ? 2L : instance.getCompanyStatusSeq() + 1;
        insert(ScheduleConstants.OP_TERMINAL, "ti-" + instance.getId() + "-T-" + terminalCode, seq, instance);
    }

    private void insert(String op, String idem, Long seq, ScheduleTaskInstance inst) {
        try {
            ScheduleCompanySyncOutbox o = new ScheduleCompanySyncOutbox();
            o.setTaskInstanceId(inst.getId());
            o.setOpType(op);
            o.setIdempotencyKey(idem);
            o.setStatusSeq(seq);
            o.setStatus(0);
            scheduleOutboxDao.insertSelective(o);
        } catch (RuntimeException e) {
            log.warn("company outbox insert failed taskInstanceId={} op={} : {}", inst.getId(), op, e.getMessage());
        }
    }
}
