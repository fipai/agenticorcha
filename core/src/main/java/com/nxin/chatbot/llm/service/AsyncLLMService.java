package com.nxin.chatbot.llm.service;

import com.nxin.chatbot.llm.domain.LLMCallback;
import com.nxin.chatbot.llm.domain.ReplyData;

public interface AsyncLLMService {
    /**
     *  1、异步发送回调给智农通服务
     * @param llmCallback 回调参数
     */
    void sendCallBackToZnt(LLMCallback llmCallback);

    /**
     *  2、异步发送模板/Dify回调给智农通服务
     * @param replyData 回调参数
     */
    void sendModelReplyToZnt(ReplyData replyData);

    /**
     * 3、异步回调处理：报告通道
     * @param llmCallback 回调参数
     */
    void sendCallBackReportToZnt(LLMCallback llmCallback);

    /**
     * 4、异步回调处理：猪小慧2.0
     * @param llmCallback 回调参数
     */
    void handleZxh2CallBackMessage(LLMCallback llmCallback);

    /**
     * 5、异步回调 处理 reply - fins h->发送给智农通
     * @param llmCallback 回调参数
     */
    void handleCallBackReplyToZNT(LLMCallback llmCallback);


}
