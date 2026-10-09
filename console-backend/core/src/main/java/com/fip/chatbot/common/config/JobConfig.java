package com.fip.chatbot.common.config;

import com.fip.chatbot.job.ConsumeStageDetailJob;
import com.fip.chatbot.job.DeleteOutOfDateHistoryJob;
import jakarta.annotation.Resource;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 应用内维护任务，不再依赖外部 Job Center/Zookeeper。 */
@Component
public class JobConfig {
    @Resource private ConsumeStageDetailJob consumeStageDetailJob;
    @Resource private DeleteOutOfDateHistoryJob deleteOutOfDateHistoryJob;

    @Scheduled(fixedDelayString = "${job.consume-stage-detail.delay-ms:5000}")
    public void consumeStageDetail() { consumeStageDetailJob.execute(); }

    @Scheduled(cron = "${job.delete-history.cron:0 0 3 * * ?}")
    public void deleteOutOfDateHistory() { deleteOutOfDateHistoryJob.execute(); }
}
