package com.nxin.chatbot.job;

import com.nxin.chatbot.llm.service.ChatStageDetailService;
import com.nxin.framework.job.client.IJob;
import com.nxin.framework.job.message.JobRequest;
import com.nxin.framework.job.message.JobResponse;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * @Classname RightPopStageDetailJob
 * @Description 定时从队列获取信息
 * @Date 2024/03/20 19:15:57
 * @Created by WenYongYuan
 */
@Component
@Slf4j
public class ConsumeStageDetailJob implements IJob {

    @Resource
    private ChatStageDetailService chatStageDetailService;

    @Override
    public JobResponse exec(JobRequest jobRequest)  {
        try {
            log.info("ConsumeStageDetailJob 开始执行");
            chatStageDetailService.leftPopFromQueueAndConsume();
            return new JobResponse(jobRequest.getId(), 1, "处理成功 ConsumeStageDetailJob success");
        } catch (RuntimeException e) {
            log.error("ConsumeStageDetailJob 异常", e);
            return new JobResponse(jobRequest.getId(), 2, "error");
        }
    }
}
