package com.nxin.chatbot.llm.service;

import com.nxin.chatbot.llm.domain.ChatStageDetail;
import com.nxin.chatbot.llm.domain.LLMCallback;
import com.nxin.chatbot.rasa.vo.WebhookVo;

import java.util.List;

public interface ChatStageDetailService {


    /**
     * 批量插入
     * @param list
     */
    void batchInsertDetail(List<ChatStageDetail> list);


    /**
     * 推到队列
     * @param chatStageDetail
     */
    void rightPushToQueue(ChatStageDetail chatStageDetail);


    /**
     * 从右侧取
     */
    void leftPopFromQueueAndConsume();


    /**
     * 增加思考过程
     * @param llmCallback
     */
    void pushThoughtProcessToQueue(LLMCallback llmCallback, Integer channelIndex);


    /**
     * 将问题发送到队列
     * @param webhookVo
     */
    void asyncPushQuestionToQueue(WebhookVo webhookVo, Integer channelIndex);

    /**
     * 通过listId删除
     * @param listId
     */
    int deleteByListId(Long listId);
}
