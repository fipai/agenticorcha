package com.nxin.chatbot.job;

import com.nxin.chatbot.llm.service.ChatStageListService;
import com.nxin.framework.job.client.IJob;
import com.nxin.framework.job.message.JobRequest;
import com.nxin.framework.job.message.JobResponse;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * @Classname DeleteOutOfDateHistoryJob
 * @Description 删除过期 历史记录
 * @Date 2024/08/15 16:53:31
 * @Created by WenYongYuan
 */
@Component
@Slf4j
public class DeleteOutOfDateHistoryJob implements IJob {

    @Resource
    private ChatStageListService chatStageListService;

    @Override
    public JobResponse exec(JobRequest jobRequest)  {
        try {
            chatStageListService.deleteOutOfDateData();
            return new JobResponse(jobRequest.getId(), 1, "处理成功 DeleteOutOfDateHistoryJob success");
        } catch (RuntimeException e) {
            log.error("DeleteOutOfDateHistoryJob 异常", e);
            return new JobResponse(jobRequest.getId(), 2, "error");
        }
    }
}
