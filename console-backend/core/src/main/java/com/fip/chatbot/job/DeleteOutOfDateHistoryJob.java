package com.fip.chatbot.job;

import com.fip.chatbot.llm.service.ChatStageListService;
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
public class DeleteOutOfDateHistoryJob {

    @Resource
    private ChatStageListService chatStageListService;

    public void execute()  {
        try {
            chatStageListService.deleteOutOfDateData();
        } catch (RuntimeException e) {
            log.error("DeleteOutOfDateHistoryJob 异常", e);
        }
    }
}
