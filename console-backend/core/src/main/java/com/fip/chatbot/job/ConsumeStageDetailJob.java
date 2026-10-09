package com.fip.chatbot.job;

import com.fip.chatbot.llm.service.ChatStageDetailService;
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
public class ConsumeStageDetailJob {

    @Resource
    private ChatStageDetailService chatStageDetailService;

    public void execute()  {
        try {
            log.info("ConsumeStageDetailJob 开始执行");
            chatStageDetailService.leftPopFromQueueAndConsume();
        } catch (RuntimeException e) {
            log.error("ConsumeStageDetailJob 异常", e);
        }
    }
}
